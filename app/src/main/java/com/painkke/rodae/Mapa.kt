package com.painkke.rodae

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

enum class ModoMapa(val titulo: String) { PERTO("Perto"), PLANEJAR("Planejar"), GRAVAR("Gravar") }

@Composable
fun TelaMapa(
    modo: ModoMapa,
    mudarModo: (ModoMapa) -> Unit,
    moto: Moto,
    abastecimentos: List<Abastecimento>,
    abrirEmergencia: () -> Unit,
    abrirViagens: () -> Unit,
    somarKm: (Double) -> Unit,
    abrirChecklist: () -> Unit = {},
) {
    val context = LocalContext.current
    var permitido by remember { mutableStateOf(temLocalizacao(context)) }
    var minhaPos by remember { mutableStateOf<Ponto?>(null) }
    var centro by remember { mutableStateOf<Ponto?>(null) }
    var enquadrar by remember { mutableStateOf<Any?>(null) }
    var centroDoMapa by remember { mutableStateOf<Ponto?>(null) }
    var pedidoCentro by remember { mutableStateOf(0) }
    var localizando by remember { mutableStateOf(false) }

    // Perto
    var categorias by remember { mutableStateOf(Categoria.values().toSet()) }
    var raio by remember { mutableStateOf(5) }
    var lugares by remember { mutableStateOf<List<Lugar>>(emptyList()) }
    var tocado by remember { mutableStateOf<Lugar?>(null) }
    var statusPerto by remember { mutableStateOf<String?>(null) }
    var buscando by remember { mutableStateOf(false) }

    // Planejar (o estado fica em Planejador, para não sumir ao trocar de aba)
    var paradaTocada by remember { mutableStateOf<Parada?>(null) }

    val pedirLocal = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permitido = temLocalizacao(context)
    }
    fun permissoes() = buildList {
        add(Manifest.permission.ACCESS_FINE_LOCATION)
        add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    var pendente by remember { mutableStateOf<Ponto?>(null) }
    fun buscar(p: Ponto) {
        // Se já tem uma busca rodando, guarda o pedido e faz logo depois (ex.: trocou o raio no meio).
        if (buscando) { pendente = p; return }
        buscando = true
        val r = raio
        statusPerto = "Buscando pontos de apoio em $r km… (pode levar alguns segundos)"
        Rede.fundo(
            { buscarPerto(p, r) },
            ok = { l ->
                buscando = false
                lugares = l
                val onde = if (minhaPos != null && distanciaKm(p, minhaPos!!) > 1) "do centro do mapa" else "de você"
                statusPerto = if (l.isEmpty()) "Nada encontrado em $r km. Aumente o raio." else "${l.size} lugares em até $r km $onde."
                pendente?.let { prox -> pendente = null; buscar(prox) }
            },
            erro = { msg ->
                buscando = false
                // Se já tem lugares na tela, deixa claro que eles continuam valendo.
                statusPerto = if (lugares.isNotEmpty())
                    "Mostrando a busca anterior (${lugares.size} lugares). O serviço do mapa está ocupado para atualizar; tente de novo em 1 minuto."
                else msg
                pendente?.let { prox -> pendente = null; buscar(prox) }
            },
        )
    }

    fun atualizarPosicao(depois: (Ponto) -> Unit = {}) {
        localizando = true
        localizacaoAtual(context) { l ->
            localizando = false
            if (l != null) {
                minhaPos = l.ponto()
                centro = l.ponto()
                pedidoCentro++
                depois(l.ponto())
            } else {
                statusPerto = "Não consegui sua localização. Ligue o GPS."
            }
        }
    }

    LaunchedEffect(permitido) {
        if (permitido) atualizarPosicao { p -> if (lugares.isEmpty()) buscar(p) }
    }

    // O que aparece no mapa depende do modo
    val marcadores: List<Marcador>
    val linhas: List<Linha>
    when (modo) {
        ModoMapa.PERTO -> {
            marcadores = lugares.filter { it.categoria in categorias }.map {
                Marcador(it.ponto, it.nome, "${it.categoria.nome} · ${fmt(it.distanciaKm, 1)} km", it.categoria.cor)
            }
            linhas = emptyList()
        }
        ModoMapa.PLANEJAR -> {
            val d = Planejador.plano?.let { desenhoDoPlano(it) }
            marcadores = d?.first ?: emptyList()
            linhas = d?.second ?: emptyList()
        }
        ModoMapa.GRAVAR -> {
            marcadores = emptyList()
            linhas = if (TrajetoAtual.pontos.size >= 2) listOf(Linha(TrajetoAtual.pontos.toList(), 0xFFC9521A.toInt(), 6f)) else emptyList()
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().background(Navy).padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModoMapa.values().forEach { m ->
                val on = m == modo
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .background(if (on) Orange else Navy)
                        .border(2.dp, if (on) Orange else Color(0xFF4A5468))
                        .clickable(role = Role.Tab) { mudarModo(m) },
                    contentAlignment = Alignment.Center,
                ) { Text(m.titulo, style = pixel(15, if (on) Navy else Cream)) }
            }
            Box(
                Modifier.size(width = 56.dp, height = 44.dp).background(Vermelho).clickable(role = Role.Button, onClick = abrirEmergencia),
                contentAlignment = Alignment.Center,
            ) { Text("SOS", style = pixel(16, Color.White)) }
        }

        val alturaMapa = if (modo == ModoMapa.PLANEJAR) Modifier.height(if (Planejador.plano != null && !Planejador.editando) 230.dp else 150.dp) else Modifier.weight(1f)
        Box(alturaMapa.fillMaxWidth()) {
            MapaOsm(
                Modifier.fillMaxSize(), centro, marcadores, linhas, minhaPos, enquadrar,
                aoMover = { centroDoMapa = it }, pedidoCentro = pedidoCentro,
                aoTocar = when (modo) {
                    ModoMapa.PERTO -> { mk -> tocado = lugares.firstOrNull { it.ponto == mk.ponto } }
                    ModoMapa.PLANEJAR -> { mk -> paradaTocada = Planejador.plano?.roteiro?.paradas?.firstOrNull { it.ponto == mk.ponto } }
                    else -> null
                },
            )
            tocado?.let { l -> JanelaRota(l) { tocado = null } }
            paradaTocada?.let { x -> x.ponto?.let { pt -> JanelaRotaPonto(tituloDaParada(x), "${fmtHora(x.hora)} · ${detalheDaParada(x)}", pt) { paradaTocada = null } } }
            if (permitido) {
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(10.dp).size(48.dp).background(CartaoFundo).border(3.dp, Borda)
                        .clickable(role = Role.Button, onClickLabel = "Voltar para onde estou") { atualizarPosicao() }
                        .semantics { contentDescription = "Voltar para onde estou" },
                    contentAlignment = Alignment.Center,
                ) { PixelSprite(ICON_PIN, 3.dp, if (localizando) Orange else Navy) }
            }
        }

        Column(
            Modifier
                .fillMaxWidth()
                .then(if (modo == ModoMapa.PLANEJAR) Modifier.weight(1f) else Modifier.heightIn(max = 330.dp))
                .background(Fundo)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!permitido) {
                Text("Para mostrar o que tem perto e gravar o trajeto, o app precisa da sua localização.", style = body(14))
                PixelButton("Permitir localização", { pedirLocal.launch(permissoes()) }, icon = ICON_PIN)
            }
            when (modo) {
                ModoMapa.PERTO -> PainelPerto(
                    categorias, { c -> categorias = if (c in categorias) categorias - c else categorias + c },
                    raio, { raio = it },
                    lugares.filter { it.categoria in categorias }, statusPerto, buscando,
                    buscarDeNovo = { (centroDoMapa ?: minhaPos)?.let { buscar(it) } ?: atualizarPosicao { buscar(it) } },
                    focar = { centro = it.ponto },
                )
                ModoMapa.PLANEJAR -> PainelPlanejar(
                    moto, abastecimentos, minhaPos,
                    aoCalcular = {
                        if (Planejador.destino.isBlank()) {
                            Planejador.status = "Não dá ainda: escreva para onde vai."
                        } else {
                            Planejador.calculando = true
                            Planejador.status = "Buscando rota, postos, cidades, estrada de terra e clima… pode levar 1 a 2 minutos em viagens longas."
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
                            val pos = minhaPos
                            val o = Planejador.origem
                            val d = Planejador.destino
                            val meio = Planejador.paradas.toList()
                            val id = Planejador.idEditando ?: "p${System.currentTimeMillis()}"
                            val form = Planejador.form()
                            Rede.fundo(
                                { calcularPlanoCompleto(o, pos, d, meio, cfg, id) },
                                ok = { r ->
                                    try { salvarPlano(context, r, form) } catch (e: Exception) { }
                                    Planejador.idEditando = r.id
                                    Planejador.versaoLista++
                                    Planejador.calculando = false
                                    Planejador.plano = r
                                    Planejador.editando = false
                                    Planejador.aba = 0
                                    Planejador.status = null
                                    enquadrar = System.nanoTime()
                                },
                                erro = { Planejador.calculando = false; Planejador.status = "Não deu: $it" },
                            )
                        }
                    },
                    comecar = { p ->
                        Store(context).salvarPlanoAtivo(p, kmInicialDeHoje(p.roteiro))
                        if (!permitido) pedirLocal.launch(permissoes()) else if (!TrajetoAtual.gravando) TrajetoService.iniciar(context)
                        mudarModo(ModoMapa.GRAVAR)
                    },
                    abrirChecklist = abrirChecklist,
                )
                ModoMapa.GRAVAR -> PainelGravar(
                    permitido,
                    iniciar = {
                        if (!permitido) pedirLocal.launch(permissoes()) else TrajetoService.iniciar(context)
                    },
                    parar = { TrajetoService.parar(context) },
                    somarKm = somarKm,
                    abrirViagens = abrirViagens,
                    seguir = { p -> centro = p },
                    compartilharUltima = {
                        TrajetoAtual.ultimaSalva?.let { v ->
                            val st = Store(context)
                            val f = Card.viagem(context, v, lerPercurso(context, v.id), corMoto(st.loadCorMoto()), st.cidadesDaViagem(v.id))
                            Card.compartilhar(context, f, "Rodei ${fmt(v.km, 0)} km de moto! (Rodaê)")
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun PainelPerto(
    categorias: Set<Categoria>,
    alternar: (Categoria) -> Unit,
    raio: Int,
    mudarRaio: (Int) -> Unit,
    lugares: List<Lugar>,
    status: String?,
    buscando: Boolean,
    buscarDeNovo: () -> Unit,
    focar: (Lugar) -> Unit,
) {
    val context = LocalContext.current
    Categoria.values().toList().chunked(3).forEach { linha ->
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            linha.forEach { c ->
                val on = c in categorias
                Row(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 40.dp)
                        .border(2.dp, if (on) Navy else Color(0xFFC3CADB))
                        .background(if (on) CartaoFundo else Apagado)
                        .clickable(role = Role.Checkbox) { alternar(c) }
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(12.dp).background(if (on) Color(c.cor) else Color(0xFFC3CADB)).border(1.dp, Tinta))
                    Text(c.nome, style = body(12, if (on) Tinta else Slate), maxLines = 1)
                }
            }
            repeat(3 - linha.size) { Box(Modifier.weight(1f)) }
        }
    }
    // Raio: só escolhe. Quem busca é o botão grande (assim cada toque faz uma coisa só).
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Raio", style = body(13))
        listOf(5, 20, 50).forEach { r ->
            val on = r == raio
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp)
                    .background(if (on) Orange else CartaoFundo)
                    .border(2.dp, if (buscando) Color(0xFFC3CADB) else Navy)
                    .clickable(enabled = !buscando, role = Role.RadioButton) { mudarRaio(r) },
                contentAlignment = Alignment.Center,
            ) { Text("$r km", style = pixel(15, if (on) Navy else if (buscando) Slate else Tinta)) }
        }
    }
    var escolhido by remember { mutableStateOf<Lugar?>(null) }
    var segundos by remember { mutableStateOf(0) }
    LaunchedEffect(buscando) {
        segundos = 0
        while (buscando) { delay(1000); segundos++ }
    }
    PixelButton(
        if (buscando) "Buscando… ${segundos}s" else "Buscar em $raio km aqui",
        buscarDeNovo,
        bg = Yellow,
        icon = ICON_PIN,
        enabled = !buscando,
    )
    status?.let { Text(it, style = body(12, Slate)) }
    var mostrar by remember(lugares) { mutableStateOf(25) }
    lugares.take(mostrar).forEach { l ->
        Row(
            Modifier.fillMaxWidth().background(CartaoFundo).border(2.dp, Borda).clickable { focar(l) }.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(Modifier.size(12.dp).background(Color(l.categoria.cor)).border(1.dp, Tinta))
            Column(Modifier.weight(1f)) {
                Text(l.nome, style = body(14), maxLines = 1)
                Text("${l.categoria.nome} · ${fmt(l.distanciaKm, 1)} km", style = body(12, Slate))
            }
            TextButton(onClick = { escolhido = l }) { Text("Ir", style = pixel(15, DarkOrange)) }
        }
    }
    if (lugares.size > mostrar) {
        TextButton(onClick = { mostrar += 25 }) {
            Text("Mostrar mais (${lugares.size - mostrar} mais longe)", style = body(14, DarkOrange))
        }
    }
    Text("Dica: toque numa bolinha do mapa para traçar a rota até ela.", style = body(12, Slate))
    escolhido?.let { l -> JanelaRota(l) { escolhido = null } }
    Text("Dados do OpenStreetMap, um mapa colaborativo: pode faltar lugar.", style = body(11, Slate))
}

@Composable
private fun PainelGravar(
    permitido: Boolean,
    iniciar: () -> Unit,
    parar: () -> Unit,
    somarKm: (Double) -> Unit,
    abrirViagens: () -> Unit,
    seguir: (Ponto) -> Unit,
    compartilharUltima: () -> Unit,
) {
    var agora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val gravando = TrajetoAtual.gravando
    LaunchedEffect(gravando) {
        while (gravando) {
            agora = System.currentTimeMillis()
            TrajetoAtual.pontos.lastOrNull()?.let(seguir)
            delay(3000)
        }
    }
    if (gravando) {
        val horas = (agora - TrajetoAtual.inicio) / 3_600_000.0
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Column { Text("Distância", style = body(12, Slate)); Text("${fmt(TrajetoAtual.km, 1)} km", style = pixel(26)) }
            Column { Text("Tempo", style = body(12, Slate)); Text(duracaoTexto(horas), style = pixel(26)) }
            Column { Text("Vel. máx.", style = body(12, Slate)); Text("${fmt(TrajetoAtual.velMax, 0)}", style = pixel(26)) }
        }
        if (TrajetoAtual.semSinal) Text("Esperando sinal do GPS… fique em lugar aberto.", style = body(13, DarkOrange))
        val ctx = LocalContext.current
        val st = remember { Store(ctx) }
        ProximaParada(st, TrajetoAtual.km)
        Text("Pode desligar a tela e guardar o celular: a gravação continua (aparece uma notificação).", style = body(12, Slate))
        var anotadas by remember { mutableStateOf(0) }
        BotaoAnotar(st) { anotadas++ }
        if (anotadas > 0) Text("$anotadas nota(s) nesta viagem.", style = body(12, Green))
        PixelButton("Parar e salvar", parar, bg = Vermelho)
    } else {
        TrajetoAtual.ultimaSalva?.let { v ->
            PixelCard {
                Text("Viagem salva: ${fmt(v.km, 1)} km em ${duracaoTexto(v.horas)}", style = pixel(17))
                if (TrajetoAtual.carimbosNovos.isNotEmpty()) {
                    Text("Novos carimbos no passaporte: ${TrajetoAtual.carimbosNovos.joinToString(", ")}", style = body(14, Vermelho))
                }
                TextButton(onClick = compartilharUltima) { Text("Postar imagem da viagem", style = body(14, Green)) }
                val ctxV = LocalContext.current
                val stV = remember { Store(ctxV) }
                BotaoVideo(v, corMoto(stV.loadCorMoto()), stV)
                TextButton(onClick = { somarKm(v.km); TrajetoAtual.ultimaSalva = null }) {
                    Text("Somar ${fmt(v.km, 0)} km ao hodômetro do app", style = body(14, DarkOrange))
                }
                TextButton(onClick = abrirViagens) { Text("Ver minhas viagens", style = body(14, Slate)) }
            }
        }
        Text("Grave o percurso: o app soma os km, mostra o caminho no mapa e conta para as conquistas.", style = body(13))
        PixelButton("Começar a gravar", iniciar, bg = Green, icon = ICON_MOTO)
        if (!permitido) Text("Vai pedir a permissão de localização.", style = body(12, Slate))
        TextButton(onClick = abrirViagens) { Text("Minhas viagens gravadas", style = body(14, DarkOrange)) }
    }
}

/** Janela com o lugar escolhido e os botões de rota (Google Maps ou Waze). */
@Composable
fun JanelaRota(l: Lugar, fechar: () -> Unit) =
    JanelaRotaPonto(l.nome, "${l.categoria.nome} · ${fmt(l.distanciaKm, 1)} km", l.ponto, fechar)

/** Janela com um lugar e os botões de rota até ele (Google Maps ou Waze). */
@Composable
fun JanelaRotaPonto(nome: String, detalhe: String, ponto: Ponto, fechar: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(nome, style = pixel(20)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(detalhe, style = body(14, Slate))
                PixelButton("Rota no Google Maps", { rotaNoGoogleMaps(context, ponto); fechar() }, Modifier.fillMaxWidth(), bg = Yellow, icon = ICON_PIN)
                PixelButton("Rota no Waze", { rotaNoWaze(context, ponto); fechar() }, Modifier.fillMaxWidth(), bg = CartaoFundo, icon = ICON_PIN)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = fechar) { Text("Fechar") } },
    )
}

/** Durante a gravação de uma viagem planejada: qual é a próxima parada e quanto falta. */
@Composable
private fun ProximaParada(st: Store, kmGravado: Double) {
    var ativo by remember { mutableStateOf(st.lerPlanoAtivo()) }
    var rota by remember { mutableStateOf(false) }
    val (paradas, kmInicial) = ativo ?: return
    val kmViagem = kmInicial + kmGravado
    val prox = paradas.firstOrNull { it.km > kmViagem + 0.3 && it.tipo != "INICIO_DIA" } ?: return
    val nomes = mapOf(
        "ABASTECER" to "Abastecer", "GALAO" to "Completar com o galão", "PAUSA" to "Pausa", "TERRA" to "Começa a terra",
        "FIM_DIA" to "Fim do dia", "CHEGADA" to "Chegada",
    )
    Column(
        Modifier.fillMaxWidth().background(Navy).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("PRÓXIMA PARADA", style = body(12, Yellow, androidx.compose.ui.text.font.FontWeight.SemiBold))
        Text("${nomes[prox.tipo] ?: prox.tipo} · ${prox.nome}", style = pixel(22, Cream))
        Text("faltam ${fmt(prox.km - kmViagem, 0)} km · previsto ${fmtHora(prox.hora)}", style = body(15, Cream))
        Row {
            if (prox.lat != null && prox.lon != null) TextButton(onClick = { rota = true }) { Text("Traçar rota", style = body(14, Yellow)) }
            TextButton(onClick = { st.salvarTexto("planoAtivo", ""); ativo = null }) { Text("Encerrar o plano", style = body(14, Cream)) }
        }
    }
    if (rota && prox.lat != null && prox.lon != null) {
        JanelaRotaPonto(prox.nome, "faltam ${fmt(prox.km - kmViagem, 0)} km", Ponto(prox.lat, prox.lon)) { rota = false }
    }
}
