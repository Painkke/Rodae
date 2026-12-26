package com.painkke.rodae

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ---------- Estado do planejador (fica guardado enquanto o app está aberto) ----------

data class PlanoCompleto(
    val id: String,
    val origemNome: String,
    val destinoNome: String,
    val origem: Ponto,
    val destino: Ponto,
    val meio: List<Ponto>,
    val dados: DadosRota,
    val cfg: ConfigViagem,
    val roteiro: Roteiro,
    val clima: List<SerieClima?>,
    val sugestao: Pair<Int, Int>?,
    val avisos: List<String>,
)

object Planejador {
    var origem by mutableStateOf("")
    var destino by mutableStateOf("")
    val paradas = mutableStateListOf<String>()
    var saida by mutableLongStateOf(saidaPadrao())
    var ritmo by mutableIntStateOf(70)
    var pausaCada by mutableIntStateOf(90)
    var maxHoras by mutableIntStateOf(8)
    var calculando by mutableStateOf(false)
    var status by mutableStateOf<String?>(null)
    /** Por que o plano não saiu. Aparece no alto do formulário. */
    var falha by mutableStateOf<String?>(null)
    var plano by mutableStateOf<PlanoCompleto?>(null)
    var editando by mutableStateOf(true)
    var aba by mutableIntStateOf(0)
    /** Id do plano que está sendo editado (para salvar por cima). Nulo = viagem nova. */
    var idEditando by mutableStateOf<String?>(null)
    /** Muda quando a lista de planos salvos muda, para a tela recarregar. */
    var versaoLista by mutableIntStateOf(0)

    fun form() = FormPlano(origem, destino, paradas.toList(), ritmo, pausaCada, maxHoras)

    fun preencher(f: FormPlano, saida: Long) {
        origem = f.origem; destino = f.destino
        paradas.clear(); paradas.addAll(f.paradas)
        ritmo = f.ritmo; pausaCada = f.pausaCada; maxHoras = f.maxHoras
        this.saida = saida
    }

    /** Desiste do plano que está sendo montado. O que chegar depois é ignorado. */
    fun cancelarMontagem() {
        if (!calculando) return
        Montagem.cancelar()
        calculando = false
    }

    fun novaViagem() {
        cancelarMontagem()
        falha = null
        plano = null; idEditando = null; editando = true; status = null
        preencher(FormPlano("", "", emptyList(), 70, 90, 8), saidaPadrao())
    }

    /** Abre um plano salvo e busca a previsão do tempo de novo. */
    fun abrir(context: Context, id: String): Boolean {
        val (p, f) = carregarPlano(context, id) ?: return false
        cancelarMontagem()
        falha = null
        preencher(f, p.cfg.saida)
        plano = p; idEditando = p.id; editando = false; aba = 0; status = null
        atualizarClima(p)
        return true
    }

    /** Busca a chuva hora a hora das paradas (ela muda todo dia, por isso não fica salva). */
    fun atualizarClima(p: PlanoCompleto) {
        Rede.fundo(
            { buscarClimaHorario(p.roteiro.paradas.map { it.ponto ?: p.dados.trajeto.ponto(it.km) }) },
            ok = { c -> if (plano?.id == p.id) plano = plano!!.copy(clima = c, sugestao = sugerirSaida(plano!!.roteiro, c)) },
            erro = { },
        )
    }

    /** Apaga a viagem salva. Se for a que está aberta, limpa a tela dela também. */
    fun apagar(context: Context, id: String) {
        apagarPlano(context, id)
        if (plano?.id == id || idEditando == id) novaViagem()
        versaoLista++
    }

    /** Troca o dia/hora da saída sem refazer a rota, e salva. */
    fun mudarSaida(context: Context, nova: Long) {
        val p = plano ?: return
        val r = p.roteiro.comSaida(nova)
        val np = p.copy(cfg = p.cfg.copy(saida = nova), roteiro = r, sugestao = sugerirSaida(r, p.clima))
        plano = np
        saida = nova
        salvarPlano(context, np, form())
        versaoLista++
    }
}

/** Amanhã às 06:00. */
fun saidaPadrao(): Long = Calendar.getInstance().apply {
    add(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 6); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private val PT = Locale("pt", "BR")
fun fmtHora(ms: Long): String = SimpleDateFormat("HH:mm", PT).format(Date(ms))
fun fmtDia(ms: Long): String = SimpleDateFormat("EEE dd/MM", PT).format(Date(ms)).replace(".", "").replaceFirstChar { it.uppercase() }

/** Origem de um plano feito sem escrever de onde sai e sem achar o nome da cidade. */
const val AQUI = "Onde você está"

private fun curto(nome: String) = nome.split(",").first().trim()

/**
 * Faz tudo: acha os lugares, a rota, os dados do caminho, monta o roteiro e a previsão.
 * Roda fora da tela (Rede.fundo). Pode levar 1 ou 2 minutos: [avisar] conta cada parte que acabou.
 */
fun calcularPlanoCompleto(
    origemTexto: String,
    minhaPosicao: Ponto?,
    destinoTexto: String,
    paradasTexto: List<String>,
    cfgBase: ConfigViagem,
    id: String,
    avisar: (Etapa, Achado) -> Unit = { _, _ -> },
): PlanoCompleto {
    val (origem, origemNome) = if (origemTexto.isBlank()) {
        val aqui = minhaPosicao ?: throw IllegalStateException("ative a localização ou escreva de onde sai")
        // O nome da cidade deixa o plano (e a mensagem para a família) mais claro do que "onde você está"
        aqui to (try { Rede.nomeDaCidade(aqui)?.substringBefore("/") } catch (e: Exception) { null } ?: AQUI)
    } else {
        Rede.buscarLugar(origemTexto)?.let { it.first to curto(it.second) }
            ?: throw IllegalStateException("não encontrei \"$origemTexto\"")
    }
    val meio = paradasTexto.filter { it.isNotBlank() }.map { txt ->
        Thread.sleep(1100) // o serviço de endereços pede no máximo 1 pedido por segundo
        Rede.buscarLugar(txt)?.first ?: throw IllegalStateException("não encontrei a parada \"$txt\"")
    }
    Thread.sleep(1100)
    val (destino, destinoNome) = Rede.buscarLugar(destinoTexto)?.let { it.first to curto(it.second) }
        ?: throw IllegalStateException("não encontrei \"$destinoTexto\"")
    avisar(Etapa.LUGARES, Achado(emLista(listOf(origemNome) + paradasTexto.filter { it.isNotBlank() }.map { curto(it) } + destinoNome)))
    val rota = Rede.rota(origem, destino, meio) ?: throw IllegalStateException("não achei rota de estrada entre esses lugares")
    avisar(Etapa.ROTA, Achado("${fmtInt(rota.km.toInt())} km de estrada"))
    val dados = buscarDadosDaRota(rota, avisar)
    val roteiro = montarRoteiroDe(dados, cfgBase, origemNome, destinoNome)
    val avisos = dados.avisos.toMutableList()
    val clima = try {
        buscarClimaHorario(roteiro.paradas.map { it.ponto ?: dados.trajeto.ponto(it.km) })
    } catch (e: Exception) {
        avisos += "Previsão do tempo indisponível agora."
        roteiro.paradas.map { null }
    }
    avisar(
        Etapa.CLIMA,
        when {
            clima.all { it == null } -> Achado("o serviço do tempo não respondeu", ok = false)
            roteiro.paradas.indices.none { clima.getOrNull(it)?.em(roteiro.paradas[it].hora) != null } -> Achado("só dá para prever até 16 dias antes")
            else -> Achado("de hora em hora, em cada parada")
        },
    )
    return PlanoCompleto(id, origemNome, destinoNome, origem, destino, meio, dados, cfgBase, roteiro, clima, sugerirSaida(roteiro, clima), avisos)
}

/** Rota inteira no Google Maps, com as paradas que a pessoa pôs no caminho. */
fun abrirRotaNoMaps(context: Context, de: Ponto, ate: Ponto, meio: List<Ponto> = emptyList()) {
    var url = "https://www.google.com/maps/dir/?api=1&origin=${de.lat},${de.lon}&destination=${ate.lat},${ate.lon}&travelmode=driving"
    if (meio.isNotEmpty()) url += "&waypoints=" + Uri.encode(meio.joinToString("|") { "${it.lat},${it.lon}" })
    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { }
}

// ---------- Plano ativo (para a gravação mostrar a próxima parada) ----------

data class ParadaAtiva(
    val tipo: String, val km: Double, val hora: Long, val nome: String, val lat: Double?, val lon: Double?, val dia: Int,
    /** Quanto sobra no tanque ao chegar (0 a 1), quando dá para saber. */
    val tanque: Double? = null,
)

/** A viagem planejada que a pessoa começou. [id] é o plano salvo (nulo nas versões antigas do app). */
data class PlanoAtivo(val id: String?, val titulo: String, val kmInicial: Double, val paradas: List<ParadaAtiva>)

fun Store.salvarPlanoAtivo(p: PlanoCompleto, kmInicial: Double) {
    val arr = JSONArray()
    p.roteiro.paradas.forEach { x ->
        val o = JSONObject().put("tipo", x.tipo.name).put("km", x.km).put("hora", x.hora).put("nome", x.nome).put("dia", x.dia)
        x.ponto?.let { o.put("lat", it.lat).put("lon", it.lon) }
        x.tanqueAoChegar?.let { o.put("tanque", it) }
        arr.put(o)
    }
    salvarTexto("planoAtivo", JSONObject().put("id", p.id).put("paradas", arr).put("kmInicial", kmInicial).put("titulo", "${p.origemNome} → ${p.destinoNome}").toString())
}

fun Store.lerPlanoAtivo(): PlanoAtivo? = try {
    prefsTexto("planoAtivo")?.takeIf { it.isNotBlank() }?.let { raw ->
        val o = JSONObject(raw)
        val a = o.getJSONArray("paradas")
        val paradas = (0 until a.length()).map { i ->
            val x = a.getJSONObject(i)
            ParadaAtiva(
                x.getString("tipo"), x.getDouble("km"), x.getLong("hora"), x.getString("nome"),
                if (x.has("lat")) x.getDouble("lat") else null, if (x.has("lon")) x.getDouble("lon") else null, x.getInt("dia"),
                if (x.has("tanque")) x.getDouble("tanque") else null,
            )
        }
        PlanoAtivo(o.optString("id").ifBlank { null }, o.optString("titulo"), o.optDouble("kmInicial", 0.0), paradas)
    }
} catch (e: Exception) {
    null
}

/** Em que km da viagem começa o dia de hoje (para a gravação de cada dia continuar a contagem). */
fun kmInicialDeHoje(r: Roteiro, agora: Long = System.currentTimeMillis()): Double {
    val hoje = fmtData(agora)
    return r.paradas.firstOrNull { (it.tipo == TipoParada.INICIO_DIA || it.tipo == TipoParada.SAIDA) && fmtData(it.hora) == hoje }?.km ?: 0.0
}

private fun fmtData(ms: Long) = SimpleDateFormat("yyyyMMdd", PT).format(Date(ms))

// ---------- Cores e nomes das paradas ----------

fun corDaParada(t: TipoParada): Int = when (t) {
    TipoParada.SAIDA -> 0xFF2E9E6A.toInt()
    TipoParada.ABASTECER -> 0xFFF2722B.toInt()
    TipoParada.GALAO -> 0xFFFFC94A.toInt()
    TipoParada.PAUSA -> 0xFFFFFFFF.toInt()
    TipoParada.TERRA -> 0xFFC9521A.toInt()
    TipoParada.FIM_DIA, TipoParada.INICIO_DIA -> 0xFF1B2238.toInt()
    TipoParada.CHEGADA -> 0xFFC0392B.toInt()
}

fun tituloDaParada(p: Parada): String = when (p.tipo) {
    TipoParada.SAIDA -> "Saída · ${p.nome}"
    TipoParada.ABASTECER -> "Abastecer · ${p.nome}"
    TipoParada.GALAO -> "Completar com o galão · ${p.nome}"
    TipoParada.PAUSA -> "Pausa · ${p.nome}"
    TipoParada.TERRA -> p.nome
    TipoParada.FIM_DIA -> "Fim do dia · ${p.nome}"
    TipoParada.INICIO_DIA -> "Saída · ${p.nome}"
    TipoParada.CHEGADA -> "Chegada · ${p.nome}"
}

fun detalheDaParada(p: Parada): String = buildString {
    append("km ${p.km.toInt()}")
    if (p.litros > 0) append(" · uns ${fmt(p.litros, 1)} L")
    p.custo?.let { if (p.litros > 0) append(" · ${reais(it)}") }
    if (p.detalhe.isNotBlank()) append(" · ${p.detalhe.replace("\n", " · ")}")
}

// ---------- Tela ----------

@Composable
private fun Subtitulo(t: String) = Text(t, style = pixel(21))

@Composable
private fun Cartao(conteudo: @Composable () -> Unit) = PixelCard { conteudo() }

@Composable
private fun Opcoes(opcoes: List<Pair<Int, String>>, valor: Int, rotulo: (Int) -> String, mudar: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        opcoes.forEach { (v, nome) -> Opcao(nome, v == valor, Modifier.weight(1f), rotulo(v)) { mudar(v) } }
    }
}

/** Monta o plano com o que está no formulário e salva no celular. */
private fun calcular(context: Context, moto: Moto, abastecimentos: List<Abastecimento>) {
    if (Planejador.destino.isBlank()) {
        Planejador.status = "Não dá ainda: escreva para onde vai."
        return
    }
    Planejador.calculando = true
    Planejador.status = null
    Planejador.falha = null
    val consumo = consumoMedio(moto, abastecimentos)
    val cfg = ConfigViagem(
        saida = Planejador.saida,
        velAsfalto = Planejador.ritmo.toDouble(),
        pausaCadaMin = Planejador.pausaCada,
        maxHorasDia = Planejador.maxHoras.toDouble(),
        autonomiaKm = consumo * moto.tanque,
        consumoKmL = consumo,
        precoLitro = abastecimentos.lastOrNull { it.preco > 0 }?.preco,
    )
    val pos = Perto.minhaPos
    val origem = Planejador.origem
    val destino = Planejador.destino
    val meio = Planejador.paradas.toList()
    val id = Planejador.idEditando ?: "p${System.currentTimeMillis()}"
    val form = Planejador.form()
    val pedido = Montagem.comecar(origem, destino, System.currentTimeMillis())
    fun avisar(e: Etapa, a: Achado) {
        if (!Montagem.vale(pedido)) throw MontagemCancelada()
        Rede.naTela { if (Montagem.vale(pedido)) Montagem.acabou(e, a, System.currentTimeMillis()) }
    }
    Rede.fundo(
        { calcularPlanoCompleto(origem, pos, destino, meio, cfg, id, ::avisar) },
        ok = { r ->
            if (Montagem.vale(pedido)) {
                try { salvarPlano(context, r, form) } catch (e: Exception) { }
                Planejador.versaoLista++
                Montagem.terminar()
                // Um instante para ver a motinho chegar na bandeira
                Rede.naTela(900) {
                    if (Montagem.vale(pedido)) {
                        Planejador.idEditando = r.id
                        Planejador.calculando = false
                        Planejador.plano = r
                        Planejador.editando = false
                        Planejador.aba = 0
                    }
                }
            }
        },
        erro = { if (Montagem.vale(pedido)) { Planejador.calculando = false; Planejador.falha = "Não deu para montar o plano: ${it.removePrefix("Algo deu errado: ").replaceFirstChar(Char::lowercase)}" } },
    )
}

/** O formulário da viagem, com os planos já salvos em cima. */
@Composable
fun TelaFormViagem(moto: Moto, abastecimentos: List<Abastecimento>, permitido: Boolean, permitir: () -> Unit, voltar: () -> Unit, sos: () -> Unit) {
    if (Planejador.calculando) {
        TelaMontando(Planejador::cancelarMontagem)
        return
    }
    val context = LocalContext.current
    val consumo = consumoMedio(moto, abastecimentos)
    val autonomia = consumo * moto.tanque
    val preco = abastecimentos.lastOrNull { it.preco > 0 }?.preco

    Column(Modifier.fillMaxSize().background(Fundo)) {
        CabecalhoEscuro(if (Planejador.idEditando != null) "Editar a viagem" else "Planejar viagem", voltar, sos)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Planejador.falha?.let { Recado(it) }
            ListaPlanos()
            Cartao {
                Subtitulo(if (Planejador.idEditando != null) "Para onde?" else "Viagem nova: para onde?")
                Campo("Saindo de (vazio = onde estou)", Planejador.origem, { Planejador.origem = it }, KeyboardType.Text)
                Planejador.paradas.forEachIndexed { i, p ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Campo("Parada ${i + 1} no caminho", p, { Planejador.paradas[i] = it }, KeyboardType.Text, modifier = Modifier.weight(1f))
                        TextButton(onClick = { Planejador.paradas.removeAt(i) }) { Text("Tirar", style = body(15, Slate)) }
                    }
                }
                Campo("Indo para (cidade, estado)", Planejador.destino, { Planejador.destino = it }, KeyboardType.Text)
                if (Planejador.paradas.size < 5) {
                    TextButton(onClick = { Planejador.paradas.add("") }) { Text("Adicionar parada no caminho", style = body(15, DarkOrange, FontWeight.SemiBold)) }
                }
                if (!permitido && Planejador.origem.isBlank()) {
                    Text("Para sair de onde você está, o app precisa da sua localização. Se preferir, escreva a cidade.", style = body(14, Slate))
                    PixelButton("Permitir localização", permitir, bg = Areia, icon = IC_MAPA)
                }
            }
            Cartao {
                Subtitulo("Quando?")
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    CaixaToque("Dia da saída", fmtDia(Planejador.saida), Modifier.weight(1f)) {
                        val c = Calendar.getInstance().apply { timeInMillis = Planejador.saida }
                        DatePickerDialog(context, { _, a, m, d ->
                            c.set(a, m, d); Planejador.saida = c.timeInMillis
                        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                    }
                    CaixaToque("Hora", fmtHora(Planejador.saida), Modifier.width(110.dp)) {
                        val c = Calendar.getInstance().apply { timeInMillis = Planejador.saida }
                        TimePickerDialog(context, { _, h, m ->
                            c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, m); Planejador.saida = c.timeInMillis
                        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
                    }
                }
            }
            Cartao {
                Subtitulo("Seu ritmo")
                Opcoes(listOf(60 to "Tranquilo", 70 to "Normal", 80 to "Estradeiro"), Planejador.ritmo, { "$it km/h" }) { Planejador.ritmo = it }
                Text("Em estrada de terra o app calcula 35 km/h, em qualquer ritmo.", style = body(14, Slate))
                Text("Pausa a cada", style = body(15, Tinta, FontWeight.SemiBold))
                Opcoes(listOf(60 to "1h", 90 to "1h30", 120 to "2h"), Planejador.pausaCada, { "pilotando" }) { Planejador.pausaCada = it }
                Text("Máximo por dia", style = body(15, Tinta, FontWeight.SemiBold))
                Opcoes(listOf(6 to "6 h", 8 to "8 h", 10 to "10 h"), Planejador.maxHoras, { "pilotando" }) { Planejador.maxHoras = it }
            }
            Cartao {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    MotoSprite(corMoto(remember { Store(context).loadCorMoto() }), 84.dp)
                    Column(Modifier.weight(1f)) {
                        Text(moto.modelo, style = body(17, Tinta, FontWeight.Bold))
                        Text(
                            "Tanque de ${fmt(moto.tanque, 1)} L, ${fmt(consumo, 1)} km/L: roda ${autonomia.toInt()} km. O plano conta só ${(autonomia * 0.8).toInt()} km, por segurança." +
                                (preco?.let { " Gasolina a ${reais(it)}." } ?: ""),
                            style = body(14, Slate),
                        )
                    }
                }
            }
            PixelButton("Montar o plano", { calcular(context, moto, abastecimentos) }, Modifier.fillMaxWidth())
            Planejador.status?.let { Text(it, style = body(15, if (it.startsWith("Não")) DarkOrange else Slate)) }
            if (Planejador.idEditando != null) TextButton(onClick = { Planejador.novaViagem() }) { Text("Começar uma viagem nova (em branco)", style = body(15, Slate)) }
        }
    }
}

/** As viagens planejadas e salvas no celular. */
@Composable
private fun ListaPlanos() {
    val context = LocalContext.current
    val planos = remember(Planejador.versaoLista) { listarPlanos(context) }
    var apagar by remember { mutableStateOf<ResumoPlano?>(null) }
    if (planos.isEmpty()) return
    val agora = System.currentTimeMillis()
    Cartao {
        Subtitulo("Suas viagens planejadas")
        planos.forEach { r ->
            val passou = r.saida < agora - 86_400_000L
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Abrir") {
                        if (!Planejador.abrir(context, r.id)) Planejador.falha = "Não consegui abrir esse plano."
                    }.padding(vertical = 6.dp),
                ) {
                    Text(r.titulo, style = body(16, if (passou) Slate else Tinta, FontWeight.Bold), maxLines = 1)
                    Text(
                        "${fmtDia(r.saida)} às ${fmtHora(r.saida)} · ${fmtInt(r.km.toInt())} km · ${plural(r.dias.toLong(), "dia", "dias")}" + if (passou) " · já passou" else "",
                        style = body(13, Slate),
                    )
                }
                TextButton(onClick = { if (!Planejador.abrir(context, r.id)) Planejador.falha = "Não consegui abrir esse plano." }) {
                    Text("Abrir", style = body(14, DarkOrange, FontWeight.SemiBold))
                }
                TextButton(onClick = { apagar = r }) { Text("Apagar", style = body(13, Slate)) }
            }
        }
    }
    apagar?.let { r ->
        ConfirmarApagarViagem(r.titulo, r.saida, sim = { Planejador.apagar(context, r.id); apagar = null }, nao = { apagar = null })
    }
}

@Composable
fun ConfirmarApagarViagem(titulo: String, saida: Long, sim: () -> Unit, nao: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = nao,
        title = { Text("Apagar esta viagem?", style = pixel(20)) },
        text = { Text("$titulo, ${fmtDia(saida).lowercase()}. Só o plano sai do celular. Não dá para desfazer.") },
        confirmButton = { TextButton(onClick = sim) { Text("Apagar") } },
        dismissButton = { TextButton(onClick = nao) { Text("Cancelar") } },
    )
}

/** Abre o calendário e depois o relógio para escolher a nova saída. */
fun escolherSaida(context: Context, atual: Long, pronto: (Long) -> Unit) {
    val c = Calendar.getInstance().apply { timeInMillis = atual }
    DatePickerDialog(context, { _, a, m, d ->
        c.set(a, m, d)
        TimePickerDialog(context, { _, h, min ->
            c.set(Calendar.HOUR_OF_DAY, h); c.set(Calendar.MINUTE, min); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            pronto(c.timeInMillis)
        }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
    }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
}

@Composable
private fun CaixaToque(rotulo: String, valor: String, modifier: Modifier, tocar: () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(rotulo, style = body(14, Slate, FontWeight.SemiBold))
        Box(
            Modifier.fillMaxWidth().clip(FormaPixel).background(Areia)
                .clickable(role = Role.Button, onClickLabel = "Mudar $rotulo", onClick = tocar).heightIn(min = 50.dp).padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) { Text(valor, style = body(17, Tinta, FontWeight.SemiBold)) }
    }
}

/** Parte do papel da prancheta, com título. */
@Composable
private fun Parte(titulo: String, conteudo: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().pontilhado(Borda).padding(bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(titulo, style = pixel(21))
        conteudo()
    }
}

private val vermelhoTexto: Color get() = if (Tema.escuro) Color(0xFFFF8A7A) else Color(0xFFB3261E)

/** Segunda aba da prancheta: chuva, tanque, apoio e o que conferir antes de sair. */
@Composable
fun DetalhesDoPlano(p: PlanoCompleto, moto: Moto, abrirChecklist: () -> Unit, conferirMoto: () -> Unit) {
    val context = LocalContext.current
    val r = p.roteiro

    Parte("Chuva na hora em que você passa") {
        Text("Não é a previsão do dia inteiro: é a da hora em que você vai estar em cada lugar.", style = body(14, Slate))
        var algum = false
        r.paradas.forEachIndexed { i, x ->
            if (x.tipo == TipoParada.TERRA || x.tipo == TipoParada.INICIO_DIA) return@forEachIndexed
            val c = p.clima.getOrNull(i)?.em(x.hora) ?: return@forEachIndexed
            algum = true
            val cor = if (c.first >= 50) DarkOrange else Slate
            Row(Modifier.fillMaxWidth().heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(fmtHora(x.hora), style = pixel(18), modifier = Modifier.width(larguraDeTexto(46)), maxLines = 1)
                Text(x.nome, style = body(15), modifier = Modifier.weight(1f), maxLines = 1)
                Text("${c.second}°", style = body(15, Slate))
                Icone(if (c.first >= 50) IC_CHUVA else IC_SOL, cor, 22.dp)
                Text("${c.first}%", style = pixel(18, if (c.first >= 50) DarkOrange else Tinta), modifier = Modifier.width(larguraDeTexto(44)), maxLines = 1)
            }
        }
        if (!algum) Text("Sem previsão para essas datas (o serviço prevê até 16 dias à frente).", style = body(14, Slate))
        p.sugestao?.let { (delta, nova) ->
            val novaSaida = r.paradas.first().hora + delta * 60_000L
            Row(Modifier.fillMaxWidth().background(CartaoEscuro, FormaPixel).padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Saindo às ${fmtHora(novaSaida)}, a maior chance de chuva no caminho cai para $nova%.", style = body(15, Cream), modifier = Modifier.weight(1f))
                TextButton(onClick = { Planejador.mudarSaida(context, novaSaida) }) { Text("Usar ${fmtHora(novaSaida)}", style = body(16, Yellow, FontWeight.Bold)) }
            }
        }
    }

    Parte("Seu tanque pelo caminho") {
        Text("Quanto sobra ao chegar em cada lugar, com o consumo dos seus abastecimentos.", style = body(14, Slate))
        r.paradas.filter { it.tanqueAoChegar != null }.forEach { x ->
            val f = x.tanqueAoChegar!!.toFloat()
            val baixo = f <= 0.25f
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    (if (x.tipo == TipoParada.GALAO) "Galão, " else if (x.tipo == TipoParada.CHEGADA) "Chegada, " else "") + x.nome,
                    style = body(15), modifier = Modifier.weight(1f), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                PixelBar(f, if (baixo) vermelhoTexto else Green, Modifier.width(98.dp))
                Text("${(f * 100).toInt()}%", style = body(15, if (baixo) vermelhoTexto else Tinta, FontWeight.Bold), modifier = Modifier.width(larguraDeTexto(42)), maxLines = 1)
            }
        }
        Text("Em vermelho: chega com um quarto do tanque ou menos.", style = body(13, Slate))
    }

    Parte("Apoio perto da rota") {
        Text("Até 3 km da estrada. Toque para ver a lista e traçar a rota.", style = body(14, Slate))
        var aberta by remember { mutableStateOf<Categoria?>(null) }
        var escolhido by remember { mutableStateOf<Pair<Lugar, Double>?>(null) }
        val porTipo = p.dados.apoio.groupBy { it.first.categoria }
        listOf(Categoria.POSTO, Categoria.BORRACHARIA, Categoria.OFICINA, Categoria.SAUDE, Categoria.POUSADA, Categoria.POLICIA).chunked(3).forEach { linha ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                linha.forEach { c -> Opcao("${porTipo[c]?.size ?: 0}", aberta == c, Modifier.weight(1f), c.nome.lowercase().replace("polícia/prf", "polícia, PRF"), Role.Button) { aberta = if (aberta == c) null else c } }
            }
        }
        aberta?.let { c ->
            val l = porTipo[c] ?: emptyList()
            if (l.isEmpty()) Text("O mapa não mostra nenhum perto dessa rota.", style = body(14, Slate))
            l.forEach { (lugar, km) ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Traçar rota") { escolhido = lugar to km }.heightIn(min = 46.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("km ${km.toInt()}", style = pixel(18, DarkOrange), modifier = Modifier.width(larguraDeTexto(62)), maxLines = 1)
                    Text(lugar.nome, style = body(15), modifier = Modifier.weight(1f), maxLines = 1)
                    Icone(SETA_IR, DarkOrange, 20.dp)
                }
            }
        }
        val semBorr = maiorTrechoSem(r.kmTotal, (porTipo[Categoria.BORRACHARIA] ?: emptyList()).map { NaRota(it.second, "", it.first.ponto) })
        if (semBorr.km >= 80) Text("Maior trecho sem borracharia: ${semBorr.km.toInt()} km (do km ${semBorr.de.toInt()} ao ${semBorr.ate.toInt()}).", style = body(14, Slate))
        escolhido?.let { (l, km) -> JanelaRotaPonto(l.nome, "${l.categoria.nome} · km ${km.toInt()} da viagem", l.ponto) { escolhido = null } }
    }

    val store = remember { Store(context) }
    val itens = remember { store.loadItens(moto) }
    val docs = remember { store.loadDocumentos() }
    Parte("Antes de sair") {
        val hoje = java.time.LocalDate.now().toEpochDay()
        val ag = remember(p.id, r.kmTotal) {
            Agenda(moto.kmAtual, store.ritmoAtual(hoje), hoje, viagemMarcada(p.id, "${p.origemNome} → ${p.destinoNome}", r.paradas.first().hora, r.kmTotal))
        }
        val cuidar = itens.filter { it.id != "calibragem" }.mapNotNull { item ->
            when {
                item.estado(ag.km, hoje) == Estado.AGORA -> "${item.servico.fazer}: já passou da hora. Faça antes de viajar."
                item.venceNaViagem(ag) -> "${item.servico.fazer}: vence no meio da viagem${if (item.mandaOTempo(ag.km, hoje)) "" else ", no km ${item.ultima + item.intervalo - ag.kmNaSaida}"}. Faça antes de sair."
                else -> null
            }
        }
        cuidar.forEach { Conferir(IC_ALERTA, DarkOrange, it) }
        itens.firstOrNull { it.temNivel }?.let { o ->
            val olhada = o.proximaOlhada()
            when {
                o.estado(ag.km, hoje) == Estado.OLHAR -> Conferir(IC_ALERTA, DarkOrange, "Olhe o nível do óleo antes de sair.")
                olhada != null && olhada in ag.kmNaSaida + 1..ag.kmNaVolta -> Conferir(IC_CHAVE, Slate, "Olhe o nível do óleo no caminho, no km ${fmtInt(olhada - ag.kmNaSaida)} da viagem.")
            }
        }
        if (cuidar.isEmpty()) Conferir(IC_CHAVE, Green, "Os cuidados da moto aguentam ${if (ag.viagem?.idaEVolta == true) "a ida e a volta" else "essa distância"}.")
        val ultimoDia = java.time.Instant.ofEpochMilli(r.chegada).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val vencidos = listOf("IPVA" to docs.ipva, "Licenciamento" to docs.licenciamento, "CNH" to docs.cnh).filter { (_, d) -> d != null && d < ultimoDia }
        when {
            docs.ipva == null && docs.licenciamento == null && docs.cnh == null -> Conferir(IC_DOC, Slate, "Cadastre as datas da CNH, IPVA e licenciamento no Checklist para o app conferir.")
            vencidos.isNotEmpty() -> Conferir(IC_ALERTA, DarkOrange, "${vencidos.joinToString(", ") { it.first }} ${if (vencidos.size == 1) "vence" else "vencem"} antes do fim da viagem.")
            else -> Conferir(IC_DOC, Green, "Documentos em dia até o fim da viagem.")
        }
        val tipos = tiposDeBagagem(p)
        val n = BAGAGEM.filter { it.first in tipos }.flatMap { it.second }.distinct().size
        Conferir(IC_LISTA, Slate, "Bagagem para esta viagem: ${tipos.joinToString(", ").lowercase()} ($n itens).")
        PixelButton("Conferir a moto, passo a passo", conferirMoto, Modifier.fillMaxWidth(), bg = Areia, icon = IC_CHAVE)
        PixelButton("Montar a bagagem e o checklist", { prepararBagagem(context, p); abrirChecklist() }, Modifier.fillMaxWidth(), bg = Areia)
    }
}

/** Uma linha da conferência: ícone colorido e o que ele quer dizer. */
@Composable
private fun Conferir(icone: List<String>, cor: Color, texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icone(icone, cor, 26.dp)
        Text(texto, style = body(15), modifier = Modifier.weight(1f))
    }
}

/** Os tipos de bagagem que combinam com a viagem (dias, chuva e terra). */
fun tiposDeBagagem(p: PlanoCompleto): List<String> {
    val r = p.roteiro
    val chove = r.paradas.indices.any { i -> (p.clima.getOrNull(i)?.em(r.paradas[i].hora)?.first ?: 0) >= 50 }
    return buildList {
        add(if (r.dias.size > 1) "Vários dias" else "Bate-volta")
        if (chove) add("Com chuva")
        if (r.kmTerra >= TERRA_QUE_CONTA) add("Estrada de terra")
    }
}

/** Deixa o checklist com a bagagem certa para esta viagem, tudo desmarcado. */
fun prepararBagagem(context: Context, p: PlanoCompleto) {
    val store = Store(context)
    store.salvarTexto("bagagemTipos", tiposDeBagagem(p).joinToString("|"))
    store.salvarTexto("bagagemFeitos", "")
}

/** Marcadores e linhas do plano para o mapa (terra em amarelo). */
fun desenhoDoPlano(p: PlanoCompleto): Pair<List<Marcador>, List<Linha>> {
    val r = p.roteiro
    val marcadores = r.paradas.filter { it.ponto != null && it.tipo != TipoParada.INICIO_DIA }.map {
        val grande = it.tipo in setOf(TipoParada.SAIDA, TipoParada.CHEGADA, TipoParada.FIM_DIA)
        Marcador(it.ponto!!, tituloDaParada(it), "${fmtHora(it.hora)} · km ${it.km.toInt()}", corDaParada(it.tipo), if (grande) 20 else 15)
    }
    val t = p.dados.trajeto
    val fator = t.kmTotal / t.acumulado.last().coerceAtLeast(0.001)
    val linhas = mutableListOf(Linha(t.pontos, 0xFFF2722B.toInt(), 5f))
    p.dados.terra.forEach { tr ->
        val pts = t.pontos.filterIndexed { i, _ -> t.acumulado[i] * fator in tr.de..tr.ate }
        if (pts.size >= 2) linhas += Linha(pts, 0xFFFFC94A.toInt(), 6f)
    }
    return marcadores to linhas
}
