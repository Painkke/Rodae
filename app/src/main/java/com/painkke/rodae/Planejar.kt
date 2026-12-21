package com.painkke.rodae

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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

    fun novaViagem() {
        plano = null; idEditando = null; editando = true; status = null
        preencher(FormPlano("", "", emptyList(), 70, 90, 8), saidaPadrao())
    }

    /** Abre um plano salvo e busca a previsão do tempo de novo. */
    fun abrir(context: Context, id: String): Boolean {
        val (p, f) = carregarPlano(context, id) ?: return false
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

private fun curto(nome: String) = nome.split(",").first().trim()

/**
 * Faz tudo: acha os lugares, a rota, os dados do caminho, monta o roteiro e a previsão.
 * Roda fora da tela (Rede.fundo). Pode levar até 1 minuto.
 */
fun calcularPlanoCompleto(
    origemTexto: String,
    minhaPosicao: Ponto?,
    destinoTexto: String,
    paradasTexto: List<String>,
    cfgBase: ConfigViagem,
    id: String,
): PlanoCompleto {
    val (origem, origemNome) = if (origemTexto.isBlank()) {
        (minhaPosicao ?: throw IllegalStateException("ative a localização ou escreva de onde sai")) to "Onde você está"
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
    val rota = Rede.rota(origem, destino, meio) ?: throw IllegalStateException("não achei rota de estrada entre esses lugares")
    val dados = buscarDadosDaRota(rota)
    val roteiro = montarRoteiroDe(dados, cfgBase, origemNome, destinoNome)
    val avisos = dados.avisos.toMutableList()
    val clima = try {
        buscarClimaHorario(roteiro.paradas.map { it.ponto ?: dados.trajeto.ponto(it.km) })
    } catch (e: Exception) {
        avisos += "Previsão do tempo indisponível agora."
        roteiro.paradas.map { null }
    }
    return PlanoCompleto(id, origemNome, destinoNome, origem, destino, meio, dados, cfgBase, roteiro, clima, sugerirSaida(roteiro, clima), avisos)
}

/** Rota inteira no Google Maps, com as paradas que a pessoa pôs no caminho. */
fun abrirRotaNoMaps(context: Context, de: Ponto, ate: Ponto, meio: List<Ponto> = emptyList()) {
    var url = "https://www.google.com/maps/dir/?api=1&origin=${de.lat},${de.lon}&destination=${ate.lat},${ate.lon}&travelmode=driving"
    if (meio.isNotEmpty()) url += "&waypoints=" + Uri.encode(meio.joinToString("|") { "${it.lat},${it.lon}" })
    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { }
}

// ---------- Plano ativo (para a gravação mostrar a próxima parada) ----------

data class ParadaAtiva(val tipo: String, val km: Double, val hora: Long, val nome: String, val lat: Double?, val lon: Double?, val dia: Int)

fun Store.salvarPlanoAtivo(p: PlanoCompleto, kmInicial: Double) {
    val arr = JSONArray()
    p.roteiro.paradas.forEach { x ->
        val o = JSONObject().put("tipo", x.tipo.name).put("km", x.km).put("hora", x.hora).put("nome", x.nome).put("dia", x.dia)
        x.ponto?.let { o.put("lat", it.lat).put("lon", it.lon) }
        arr.put(o)
    }
    salvarTexto("planoAtivo", JSONObject().put("paradas", arr).put("kmInicial", kmInicial).put("titulo", "${p.origemNome} → ${p.destinoNome}").toString())
}

fun Store.lerPlanoAtivo(): Pair<List<ParadaAtiva>, Double>? = try {
    prefsTexto("planoAtivo")?.takeIf { it.isNotBlank() }?.let { raw ->
        val o = JSONObject(raw)
        val a = o.getJSONArray("paradas")
        (0 until a.length()).map { i ->
            val x = a.getJSONObject(i)
            ParadaAtiva(
                x.getString("tipo"), x.getDouble("km"), x.getLong("hora"), x.getString("nome"),
                if (x.has("lat")) x.getDouble("lat") else null, if (x.has("lon")) x.getDouble("lon") else null, x.getInt("dia"),
            )
        } to o.optDouble("kmInicial", 0.0)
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
    if (p.detalhe.isNotBlank()) append(" · ${p.detalhe}")
}

// ---------- Tela ----------

/** Painel do modo Planejar (embaixo do mapa). */
@Composable
fun PainelPlanejar(
    moto: Moto,
    abastecimentos: List<Abastecimento>,
    minhaPos: Ponto?,
    aoCalcular: () -> Unit,
    comecar: (PlanoCompleto) -> Unit,
    abrirChecklist: () -> Unit,
) {
    val plano = Planejador.plano
    if (plano == null || Planejador.editando) {
        FormViagem(moto, abastecimentos, minhaPos, aoCalcular)
    } else {
        ResultadoViagem(plano, moto, comecar, abrirChecklist)
    }
}

@Composable
private fun Titulo2(t: String) = Text(t.uppercase(), style = pixel(19))

@Composable
private fun Cartao(conteudo: @Composable () -> Unit) = PixelCard { conteudo() }

@Composable
private fun Opcoes(opcoes: List<Pair<Int, String>>, valor: Int, rotulo: (Int) -> String, mudar: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        opcoes.forEach { (v, nome) ->
            val on = v == valor
            Column(
                Modifier
                    .weight(1f)
                    .heightIn(min = 52.dp)
                    .background(if (on) Orange else CartaoFundo)
                    .border(2.dp, Borda)
                    .clickable(role = Role.RadioButton) { mudar(v) }
                    .padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(nome, style = body(15, if (on) Navy else Tinta, FontWeight.SemiBold))
                Text(rotulo(v), style = body(12, if (on) Navy else Slate))
            }
        }
    }
}

@Composable
private fun FormViagem(moto: Moto, abastecimentos: List<Abastecimento>, minhaPos: Ponto?, aoCalcular: () -> Unit) {
    val context = LocalContext.current
    val consumo = consumoMedio(moto, abastecimentos)
    val autonomia = consumo * moto.tanque
    val preco = abastecimentos.lastOrNull { it.preco > 0 }?.preco

    ListaPlanos()
    Cartao {
        Titulo2(if (Planejador.idEditando != null) "Editando a viagem" else "Nova viagem: para onde?")
        Campo("Saindo de (vazio = onde estou)", Planejador.origem, { Planejador.origem = it }, KeyboardType.Text)
        Planejador.paradas.forEachIndexed { i, p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Campo("Parada ${i + 1} no caminho", p, { Planejador.paradas[i] = it }, KeyboardType.Text, modifier = Modifier.weight(1f))
                TextButton(onClick = { Planejador.paradas.removeAt(i) }) { Text("Tirar", style = body(13, Slate)) }
            }
        }
        Campo("Indo para (cidade, estado)", Planejador.destino, { Planejador.destino = it }, KeyboardType.Text)
        if (Planejador.paradas.size < 5) {
            TextButton(onClick = { Planejador.paradas.add("") }) { Text("+ Adicionar parada no caminho", style = body(15, DarkOrange, FontWeight.SemiBold)) }
        }
    }
    Cartao {
        Titulo2("Quando?")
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
        Titulo2("Seu ritmo")
        Opcoes(listOf(60 to "Tranquilo", 70 to "Normal", 80 to "Estradeiro"), Planejador.ritmo, { "$it km/h" }) { Planejador.ritmo = it }
        Text("Em estrada de terra o app calcula 35 km/h, em qualquer ritmo.", style = body(13, Slate))
        Text("Pausa a cada", style = body(13, Slate, FontWeight.SemiBold))
        Opcoes(listOf(60 to "1h", 90 to "1h30", 120 to "2h"), Planejador.pausaCada, { "pilotando" }) { Planejador.pausaCada = it }
        Text("Máximo por dia", style = body(13, Slate, FontWeight.SemiBold))
        Opcoes(listOf(6 to "6 h", 8 to "8 h", 10 to "10 h"), Planejador.maxHoras, { "pilotando" }) { Planejador.maxHoras = it }
    }
    Cartao {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.background(Cream).border(2.dp, Borda).padding(4.dp)) { MotoSprite(corMoto(Store(context).loadCorMoto()), 64.dp) }
            Column(Modifier.weight(1f)) {
                Text("${EstiloMoto.tipo.nome} · ${moto.modelo}", style = body(16, Tinta, FontWeight.Bold))
                Text(
                    "Tanque ${fmt(moto.tanque, 1)} L · ${fmt(consumo, 1)} km/L · autonomia ${autonomia.toInt()} km (segura: ${(autonomia * 0.8).toInt()} km)" +
                        (preco?.let { " · gasolina a ${reais(it)}" } ?: ""),
                    style = body(13, Slate),
                )
            }
        }
    }
    PixelButton(if (Planejador.calculando) "Montando o plano…" else "Montar o plano", { if (!Planejador.calculando) aoCalcular() }, Modifier.fillMaxWidth(), bg = Orange, icon = ICON_PIN, enabled = !Planejador.calculando)
    Planejador.status?.let { Text(it, style = body(14, if (it.startsWith("Não")) DarkOrange else Slate)) }
    if (Planejador.plano != null) TextButton(onClick = { Planejador.editando = false }) { Text("Voltar ao plano aberto", style = body(14, DarkOrange)) }
    if (Planejador.idEditando != null) TextButton(onClick = { Planejador.novaViagem() }) { Text("Começar uma viagem nova (em branco)", style = body(14, Slate)) }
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
        Titulo2("Suas viagens planejadas")
        planos.forEach { r ->
            val passou = r.saida < agora - 86_400_000L
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Abrir") {
                        if (!Planejador.abrir(context, r.id)) Planejador.status = "Não consegui abrir esse plano."
                    }.padding(vertical = 6.dp),
                ) {
                    Text(r.titulo, style = body(16, if (passou) Slate else Tinta, FontWeight.Bold), maxLines = 1)
                    Text(
                        "${fmtDia(r.saida)} às ${fmtHora(r.saida)} · ${r.km.toInt()} km · ${r.dias} dia(s)" + if (passou) " · já passou" else "",
                        style = body(13, Slate),
                    )
                }
                TextButton(onClick = { if (!Planejador.abrir(context, r.id)) Planejador.status = "Não consegui abrir esse plano." }) {
                    Text("Abrir", style = body(14, DarkOrange, FontWeight.SemiBold))
                }
                TextButton(onClick = { apagar = r }) { Text("Apagar", style = body(13, Slate)) }
            }
        }
    }
    apagar?.let { r ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { apagar = null },
            title = { Text("Apagar o plano?", style = pixel(20)) },
            text = { Text("${r.titulo} (${fmtDia(r.saida)}). Não dá para desfazer.") },
            confirmButton = {
                TextButton(onClick = {
                    apagarPlano(context, r.id)
                    if (Planejador.plano?.id == r.id) Planejador.novaViagem()
                    Planejador.versaoLista++
                    apagar = null
                }) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { apagar = null }) { Text("Cancelar") } },
        )
    }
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
        Text(rotulo, style = body(13, Slate, FontWeight.SemiBold))
        Box(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).border(2.dp, Borda).background(CartaoFundo)
                .clickable(role = Role.Button, onClickLabel = "Mudar $rotulo", onClick = tocar).padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart,
        ) { Text(valor, style = body(16, Tinta, FontWeight.Medium)) }
    }
}

@Composable
private fun ResultadoViagem(p: PlanoCompleto, moto: Moto, comecar: (PlanoCompleto) -> Unit, abrirChecklist: () -> Unit) {
    val r = p.roteiro
    Column(Modifier.fillMaxWidth().background(Navy).padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("${p.origemNome} → ${p.destinoNome}", style = pixel(24, Cream))
        Text(
            "${fmtDia(r.paradas.first().hora)}, saída ${fmtHora(r.paradas.first().hora)} · ${r.dias.size} dia(s)",
            style = body(14, Yellow),
        )
        val ctx = LocalContext.current
        Row {
            TextButton(onClick = { escolherSaida(ctx, r.paradas.first().hora) { Planejador.mudarSaida(ctx, it) } }) {
                Text("Mudar dia/hora", style = body(14, Yellow, FontWeight.SemiBold))
            }
            TextButton(onClick = { Planejador.editando = true }) { Text("Editar", style = body(14, Yellow, FontWeight.SemiBold)) }
            TextButton(onClick = { Planejador.editando = true; Planejador.versaoLista++ }) { Text("Outras viagens", style = body(14, Cream)) }
        }
        Text("Plano salvo no celular.", style = body(12, Cream))
    }
    Row(Modifier.fillMaxWidth()) {
        listOf("Plano", "Clima, gasolina e apoio").forEachIndexed { i, nome ->
            val on = Planejador.aba == i
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).background(if (on) Orange else CartaoFundo).border(2.dp, Borda)
                    .clickable(role = Role.Tab) { Planejador.aba = i },
                contentAlignment = Alignment.Center,
            ) { Text(nome, style = body(14, if (on) Navy else Tinta, FontWeight.SemiBold)) }
        }
    }
    if (Planejador.aba == 0) AbaPlano(p, comecar) else AbaDetalhes(p, moto, abrirChecklist)
    p.avisos.forEach { Text(it, style = body(12, DarkOrange)) }
    Text("Dados do OpenStreetMap e Open-Meteo. O mapa é colaborativo: pode faltar posto ou trecho de terra, principalmente no interior.", style = body(11, Slate))
}

@Composable
private fun Bloco(n: String, rotulo: String, modifier: Modifier, destaque: Boolean = false) {
    Column(
        modifier.background(if (destaque) AvisoFundo else CartaoFundo).border(2.dp, Borda).padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Text(n, style = pixel(24, if (destaque) DarkOrange else Tinta), maxLines = 1)
        Text(rotulo.uppercase(), style = body(11, Slate, FontWeight.SemiBold), maxLines = 2)
    }
}

@Composable
private fun AbaPlano(p: PlanoCompleto, comecar: (PlanoCompleto) -> Unit) {
    val context = LocalContext.current
    val r = p.roteiro
    val blocos = listOf(
        Triple("${r.kmTotal.toInt()} km", "distância", false),
        Triple(duracaoTexto(r.horasPilotando), "pilotando", false),
        Triple(r.custo?.let { "R$ ${it.toInt()}" } ?: "${fmt(r.litros, 1)} L", "gasolina", false),
        Triple("${r.dias.size} dia${if (r.dias.size > 1) "s" else ""}", if (r.dias.size > 1) "dorme em ${r.dias.first().termina}" else "chegada ${fmtHora(r.chegada)}", false),
        Triple("${r.abastecidas}", "abastecidas", false),
        Triple("${r.kmTerra.toInt()} km", "de terra", r.kmTerra > 0),
    )
    blocos.chunked(3).forEach { linha ->
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            linha.forEach { (n, l, d) -> Bloco(n, l, Modifier.weight(1f).fillMaxHeight(), d) }
        }
    }
    r.alertas.sortedByDescending { it.grave }.forEach { a ->
        Column(
            Modifier.fillMaxWidth().background(if (a.grave) AvisoFundo else CartaoFundo).border(2.dp, if (a.grave) DarkOrange else Borda).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text((if (a.grave) "⚠ " else "") + a.titulo, style = body(16, if (a.grave) DarkOrange else Tinta, FontWeight.Bold))
            Text(a.texto, style = body(14, Tinta))
        }
    }
    r.dias.forEach { d ->
        val ps = r.paradas.filter { it.dia == d.dia }
        Text(
            "Dia ${d.dia} · ${fmtDia(ps.first().hora)} · ${(d.kmAte - d.kmDe).toInt()} km · ${duracaoTexto(d.horasPilotando)} pilotando".uppercase(),
            style = pixel(17, Yellow),
            modifier = Modifier.fillMaxWidth().background(Navy).padding(horizontal = 12.dp, vertical = 8.dp),
        )
        ps.forEachIndexed { i, x -> LinhaDoTempo(x, ultima = i == ps.lastIndex) }
    }
    PixelButton("Começar a viagem", { comecar(p) }, Modifier.fillMaxWidth(), bg = Orange, icon = ICON_PIN)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PixelButton("Enviar à família", { enviarPlano(context, p) }, Modifier.weight(1f), bg = CartaoFundo)
        PixelButton("Rota no Maps", { abrirRotaNoMaps(context, p.origem, p.destino, p.meio) }, Modifier.weight(1f), bg = CartaoFundo)
    }
}

@Composable
private fun LinhaDoTempo(x: Parada, ultima: Boolean) {
    var rota by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        Text(fmtHora(x.hora), style = pixel(17), modifier = Modifier.width(50.dp).padding(top = 1.dp))
        Column(Modifier.width(22.dp).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.padding(top = 4.dp).size(14.dp).background(Color(corDaParada(x.tipo))).border(3.dp, Borda))
            if (!ultima) Box(Modifier.width(3.dp).weight(1f).background(if (x.tipo == TipoParada.TERRA) DarkOrange else Borda))
        }
        Column(Modifier.weight(1f).padding(start = 8.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(tituloDaParada(x), style = body(16, if (x.tipo == TipoParada.TERRA) DarkOrange else Tinta, FontWeight.Bold))
            Text(detalheDaParada(x), style = body(13, Slate))
            if (x.ponto != null && x.tipo !in setOf(TipoParada.SAIDA, TipoParada.TERRA, TipoParada.INICIO_DIA)) {
                TextButton(onClick = { rota = true }, modifier = Modifier.heightIn(min = 40.dp)) { Text("Traçar rota até aqui", style = body(14, DarkOrange, FontWeight.SemiBold)) }
            }
        }
    }
    if (rota && x.ponto != null) JanelaRotaPonto(tituloDaParada(x), detalheDaParada(x), x.ponto) { rota = false }
}

@Composable
private fun AbaDetalhes(p: PlanoCompleto, moto: Moto, abrirChecklist: () -> Unit) {
    val context = LocalContext.current
    val r = p.roteiro

    // Chuva na hora em que passa
    Cartao {
        Titulo2("Chuva na hora em que você passa")
        Text("Não é a previsão do dia inteiro: é a da hora em que você vai estar em cada lugar.", style = body(13, Slate))
        var algum = false
        r.paradas.forEachIndexed { i, x ->
            if (x.tipo == TipoParada.TERRA || x.tipo == TipoParada.INICIO_DIA) return@forEachIndexed
            val c = p.clima.getOrNull(i)?.em(x.hora) ?: return@forEachIndexed
            algum = true
            val cor = when { c.first >= 70 -> DarkOrange; c.first >= 50 -> Orange; else -> Tinta }
            Row(Modifier.fillMaxWidth().background(if (c.first >= 70) AvisoFundo else Color.Transparent).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(fmtHora(x.hora), style = pixel(16), modifier = Modifier.width(50.dp))
                Text(x.nome, style = body(14), modifier = Modifier.weight(1f), maxLines = 1)
                Text("${c.second}°", style = body(14, Slate), modifier = Modifier.width(40.dp))
                Text("${c.first}%", style = pixel(16, cor), modifier = Modifier.width(48.dp))
            }
        }
        if (!algum) Text("Sem previsão para essas datas (o serviço prevê até 16 dias à frente).", style = body(13, Slate))
        p.sugestao?.let { (delta, nova) ->
            val novaSaida = r.paradas.first().hora + delta * 60_000L
            Column(Modifier.fillMaxWidth().background(Navy).padding(10.dp)) {
                Text(
                    "Dica: saindo às ${fmtHora(novaSaida)} a maior chance de chuva no caminho cai para $nova%.",
                    style = body(14, Cream),
                )
                TextButton(onClick = { Planejador.mudarSaida(context, novaSaida) }) { Text("Usar ${fmtHora(novaSaida)}", style = body(15, Yellow, FontWeight.Bold)) }
            }
        }
    }

    // Tanque
    Cartao {
        Titulo2("Seu tanque pelo caminho")
        Text("Quanto sobra no tanque ao chegar em cada posto, com o consumo dos seus abastecimentos.", style = body(13, Slate))
        r.paradas.filter { it.tanqueAoChegar != null }.forEach { x ->
            val f = x.tanqueAoChegar!!.toFloat()
            val cor = when { f < 0.15f -> Vermelho; f < 0.25f -> DarkOrange; else -> Green }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    (if (x.tipo == TipoParada.GALAO) "Galão · " else if (x.tipo == TipoParada.CHEGADA) "Chegada · " else "") + x.nome,
                    style = body(14), modifier = Modifier.width(130.dp), maxLines = 1,
                )
                Box(Modifier.weight(1f).height(14.dp).border(2.dp, Borda).background(Cream)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(f.coerceIn(0.02f, 1f)).background(cor))
                }
                Text("${(f * 100).toInt()}%", style = body(14, Tinta, FontWeight.Bold), modifier = Modifier.width(40.dp))
            }
        }
        Text("Laranja e vermelho: chega perto da reserva.", style = body(12, Slate))
    }

    // Apoio
    Cartao {
        Titulo2("Apoio perto da rota")
        Text("Até 3 km da estrada. Toque para ver a lista e traçar a rota.", style = body(13, Slate))
        var aberta by remember { mutableStateOf<Categoria?>(null) }
        var escolhido by remember { mutableStateOf<Pair<Lugar, Double>?>(null) }
        val porTipo = p.dados.apoio.groupBy { it.first.categoria }
        listOf(Categoria.POSTO, Categoria.BORRACHARIA, Categoria.OFICINA, Categoria.SAUDE, Categoria.POUSADA, Categoria.POLICIA).chunked(2).forEach { linha ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                linha.forEach { c ->
                    val n = porTipo[c]?.size ?: 0
                    Column(
                        Modifier.weight(1f).heightIn(min = 56.dp).background(if (aberta == c) Yellow else Cream).border(2.dp, Borda)
                            .clickable(role = Role.Button) { aberta = if (aberta == c) null else c }.padding(8.dp),
                    ) {
                        Text("$n", style = pixel(22, Navy))
                        Text(c.nome.lowercase(), style = body(13, Navy))
                    }
                }
            }
        }
        aberta?.let { c ->
            (porTipo[c] ?: emptyList()).forEach { (l, km) ->
                Row(
                    Modifier.fillMaxWidth().clickable { escolhido = l to km }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("km ${km.toInt()}", style = pixel(15, DarkOrange), modifier = Modifier.width(64.dp))
                    Text(l.nome, style = body(14), modifier = Modifier.weight(1f), maxLines = 1)
                    Text("Ir", style = pixel(16, DarkOrange))
                }
            }
        }
        val semBorr = maiorTrechoSem(r.kmTotal, (porTipo[Categoria.BORRACHARIA] ?: emptyList()).map { NaRota(it.second, "", it.first.ponto) })
        if (semBorr.km >= 80) Text("Maior trecho sem borracharia: ${semBorr.km.toInt()} km (do km ${semBorr.de.toInt()} ao ${semBorr.ate.toInt()}).", style = body(13, Slate))
        escolhido?.let { (l, km) -> JanelaRotaPonto(l.nome, "${l.categoria.nome} · km ${km.toInt()} da viagem", l.ponto) { escolhido = null } }
    }

    // Antes de sair
    val store = remember { Store(context) }
    val itens = remember { store.loadItens(moto) }
    val docs = remember { store.loadDocumentos() }
    Cartao {
        Titulo2("Antes de sair")
        itens.forEach { item ->
            val resta = item.restante(moto.kmAtual)
            if (resta <= 0) Aviso("!", DarkOrange, "${item.nome} já está vencido. Faça antes de viajar.")
            else if (resta < r.kmTotal) Aviso("!", DarkOrange, "${item.nome} vence no km $resta da viagem. Faça antes de sair.")
        }
        if (itens.none { it.restante(moto.kmAtual) < r.kmTotal }) Aviso("✓", Green, "Revisões em dia para essa distância.")
        val ultimoDia = java.time.Instant.ofEpochMilli(r.chegada).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val vencidos = listOf("IPVA" to docs.ipva, "Licenciamento" to docs.licenciamento, "CNH" to docs.cnh).filter { (_, d) -> d != null && d < ultimoDia }
        when {
            docs.ipva == null && docs.licenciamento == null && docs.cnh == null -> Aviso("?", Slate, "Cadastre as datas da CNH, IPVA e licenciamento no Checklist para o app conferir.")
            vencidos.isNotEmpty() -> Aviso("!", DarkOrange, "${vencidos.joinToString(", ") { it.first }} vence(m) antes do fim da viagem.")
            else -> Aviso("✓", Green, "Documentos em dia até o fim da viagem.")
        }
        val choveMuito = r.paradas.indices.any { i -> (p.clima.getOrNull(i)?.em(r.paradas[i].hora)?.first ?: 0) >= 50 }
        val tipos = buildList {
            add(if (r.dias.size > 1) "Vários dias" else "Bate-volta")
            if (choveMuito) add("Com chuva")
            if (r.kmTerra > 0) add("Estrada de terra")
        }
        val n = BAGAGEM.filter { it.first in tipos }.flatMap { it.second }.distinct().size
        Aviso("□", Tinta, "Bagagem para esta viagem: ${tipos.joinToString(" + ").lowercase()} ($n itens).")
        PixelButton("Montar a bagagem e o checklist", {
            store.salvarTexto("bagagemTipos", tipos.joinToString("|"))
            store.salvarTexto("bagagemFeitos", "")
            abrirChecklist()
        }, Modifier.fillMaxWidth(), bg = Yellow, icon = ICON_CHECK)
    }
}

@Composable
private fun Aviso(simbolo: String, cor: Color, texto: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(24.dp).background(cor), contentAlignment = Alignment.Center) { Text(simbolo, style = body(14, Color.White, FontWeight.Bold)) }
        Text(texto, style = body(15), modifier = Modifier.weight(1f))
    }
}

/** Texto do plano para mandar à família. */
fun textoDoPlano(p: PlanoCompleto): String = buildString {
    val r = p.roteiro
    appendLine("Vou viajar de moto: ${p.origemNome} → ${p.destinoNome} (${r.kmTotal.toInt()} km).")
    appendLine("Saída: ${fmtDia(r.paradas.first().hora)} às ${fmtHora(r.paradas.first().hora)}.")
    r.dias.dropLast(1).forEach { appendLine("Dia ${it.dia}: durmo em ${it.termina}.") }
    appendLine("Chegada prevista: ${fmtDia(r.chegada)} por volta das ${fmtHora(r.chegada)}.")
    val ps = r.paradas.filter { it.tipo == TipoParada.ABASTECER || it.tipo == TipoParada.FIM_DIA }
    if (ps.isNotEmpty()) appendLine("Paradas: " + ps.joinToString(", ") { "${it.nome} (${fmtHora(it.hora)})" } + ".")
    append("Plano feito no Rodaê.")
}

private fun enviarPlano(context: Context, p: PlanoCompleto) {
    val st = Store(context)
    val fone = st.prefsTexto("contatoFone")
    val txt = textoDoPlano(p)
    if (!fone.isNullOrBlank()) mandarWhatsApp(context, fone, txt) else compartilharTexto(context, txt)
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
