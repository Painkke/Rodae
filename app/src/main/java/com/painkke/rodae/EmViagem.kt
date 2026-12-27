package com.painkke.rodae

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/*
 * Gravar a viagem. Com um plano começado, o mapa em pixel mostra a moto andando na rota e a prancheta diz
 * qual é a próxima parada. Sem plano (ou fora do estado desenhado), aparece o mapa de ruas com o caminho feito.
 */

@Composable
fun TelaGravar(
    permitido: Boolean,
    permitir: () -> Unit,
    cor: CorMoto,
    visitados: Set<String>,
    pedidoCentro: Int,
    somarKm: (Double) -> Unit,
    abrirViagens: () -> Unit,
    voltar: () -> Unit,
    sos: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    // Um plano esquecido aberto não pode atrapalhar outra gravação: dois dias depois da chegada ele sai sozinho
    var ativo by remember { mutableStateOf(store.lerPlanoAtivo()?.takeIf { it.paradas.isNotEmpty() && it.paradas.last().hora > System.currentTimeMillis() - 2 * 86_400_000L }) }
    fun encerrarPlano() { store.salvarTexto("planoAtivo", ""); ativo = null }

    if (TrajetoAtual.gravando) Gravando(store, ativo, ::encerrarPlano, cor, visitados, voltar, sos)
    else Column(Modifier.fillMaxSize().background(Fundo)) {
        CabecalhoEscuro("Gravar viagem", voltar, sos)
        MapaOsm(Modifier.weight(1f).fillMaxWidth(), Perto.minhaPos, emptyList(), emptyList(), Perto.minhaPos, pedidoCentro = pedidoCentro)
        Column(
            Modifier.fillMaxWidth().offset(y = (-8).dp).heightIn(max = 440.dp).background(Fundo, FormaFolha)
                .verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TrajetoAtual.ultimaSalva?.let { v -> ViagemSalva(v, store, somarKm, abrirViagens) }
            ativo?.let {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Plano pronto para seguir", style = body(14, DarkOrange, FontWeight.SemiBold))
                        val (de, ate) = it.titulo.split(" → ").let { t -> t.first() to t.last() }
                        TextoRota(de, ate, pixel(22))
                    }
                    TextButton(onClick = ::encerrarPlano) { Text("Encerrar", style = body(15, Slate)) }
                }
            }
            Text("Grave o percurso: o app soma os km, mostra o caminho no mapa e conta para as conquistas.", style = body(15))
            if (permitido) PixelButton("Começar a gravar", { TrajetoService.iniciar(context) }, icon = IC_GRAVAR)
            else PedirLocalizacao("Para gravar, o app precisa da sua localização.", permitir)
            TextButton(onClick = abrirViagens) { Text("Minhas viagens gravadas", style = body(15, DarkOrange, FontWeight.SemiBold)) }
        }
    }
}

/** O que dá para fazer com a viagem que acabou de ser salva. */
@Composable
private fun ViagemSalva(v: Viagem, store: Store, somarKm: (Double) -> Unit, abrirViagens: () -> Unit) {
    val context = LocalContext.current
    PixelCard {
        Text("Viagem salva", style = body(15, DarkOrange, FontWeight.SemiBold))
        Text("${fmt(v.km, 1)} km em ${duracaoTexto(v.horas)}", style = pixel(26))
        val novos = TrajetoAtual.carimbosNovos.map { it.substringBefore("/") }
        if (novos.isNotEmpty()) Text((if (novos.size == 1) "Carimbo novo no passaporte: " else "Carimbos novos no passaporte: ") + novos.joinToString(", "), style = body(15))
        val cor = corMoto(store.loadCorMoto())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BotaoCurto("Postar imagem", {
                val f = Card.viagem(context, v, lerPercurso(context, v.id), cor, store.cidadesDaViagem(v.id))
                Card.compartilhar(context, f, "Rodei ${fmt(v.km, 0)} km de moto! (Rodaê)")
            }, Modifier.weight(1f), fundo = Areia)
            BotaoVideo(v, cor, store, Modifier.weight(1f))
        }
        BotaoCurto("Somar ${fmt(v.km, 0)} km ao hodômetro do app", { somarKm(v.km); TrajetoAtual.ultimaSalva = null }, Modifier.fillMaxWidth(), fundo = Areia)
        TextButton(onClick = abrirViagens) { Text("Ver minhas viagens", style = body(15, DarkOrange, FontWeight.SemiBold)) }
    }
}

@Composable
private fun Gravando(store: Store, ativo: PlanoAtivo?, encerrarPlano: () -> Unit, cor: CorMoto, visitados: Set<String>, voltar: () -> Unit, sos: () -> Unit) {
    val context = LocalContext.current
    var agora by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { agora = System.currentTimeMillis(); delay(3000) } }
    val pos = TrajetoAtual.pontos.lastOrNull()
    val pausada = TrajetoAtual.pausada
    var terminando by remember { mutableStateOf(false) }
    if (terminando) JanelaTerminar(agora) { terminando = false }

    // Onde a pessoa está na viagem planejada: pela posição na estrada; sem ela, pelos km gravados
    val rota by produceState<RotaPlano?>(null, ativo?.id) { value = ativo?.id?.let { id -> withContext(Dispatchers.IO) { rotaDoPlano(context, id) } } }
    val esperado = (ativo?.kmInicial ?: 0.0) + TrajetoAtual.km
    val r = rota
    val naRota = remember(r, pos) { if (r != null && pos != null) kmNaViagem(pos, r.pontos, r.kms, esperado) else null }
    val kmAgora = naRota ?: esperado
    val prox = ativo?.paradas?.firstOrNull { it.km > kmAgora + 0.3 && it.tipo != TipoParada.INICIO_DIA.name }
    val partida = pos ?: r?.pontos?.first()
    val cabe = remember(r, partida) { r != null && partida != null && MapaAp.dados(context).let { d -> d.cobre(r.pontos) && d.cobre(listOf(partida)) } }
    var ruas by remember { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize().background(Fundo)) {
        // Metade da tela fica para o mapa; o que não couber na prancheta rola
        val maxPainel = maxHeight * 0.54f
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (cabe && !ruas) MapaDaViagem(r!!, ativo!!.paradas, kmAgora, partida!!, cor, visitados)
                else MapaOsm(
                    Modifier.fillMaxSize(), pos ?: Perto.minhaPos, emptyList(),
                    listOfNotNull(r?.let { Linha(it.pontos, 0xFF15202E.toInt(), 4f) }) +
                        trechosDoPercurso(TrajetoAtual.pontos.toList(), TrajetoAtual.quebras.toList()).map { Linha(it, 0xFFF2722B.toInt(), 6f) },
                    pos ?: Perto.minhaPos,
                )
                // Pausada, o mapa escurece
                if (pausada) Box(Modifier.fillMaxSize().background(Color(0x8015202E)))
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.background(Navy, FormaPixel).padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                        BotaoVoltar(voltar, Cream)
                        // O quadradinho vermelho pisca enquanto grava
                        Box(Modifier.size(12.dp).background(if (pausada) Yellow else if ((agora / 3000) % 2 == 0L) Color(0xFFFF5A47) else Color(0xFF7A2E28)))
                        Text(if (pausada) "Pausada" else "Gravando", style = body(16, Cream, FontWeight.SemiBold), modifier = Modifier.padding(start = 10.dp))
                    }
                    Box(Modifier.weight(1f))
                    BotaoSos(sos)
                }
                if (cabe) BotaoCurto(
                    if (ruas) "Ver a viagem" else "Ver as ruas", { ruas = !ruas },
                    Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 34.dp),
                )
            }
            Box(Modifier.subir(22.dp).heightIn(max = maxPainel)) {
                Prancheta {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (pausada) Pausada(agora) else if (prox != null) ProximaParada(prox, prox.km - kmAgora)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Dado("${fmt(TrajetoAtual.km, 1)} km", "rodados", tamanho = 28)
                            Dado(duracaoTexto(tempoRodando(TrajetoAtual.inicio, agora, TrajetoAtual.parado, TrajetoAtual.desde) / 3_600_000.0), "rodando", tamanho = 28)
                            if (pausada) Dado(duracaoTexto(tempoParado(agora, TrajetoAtual.parado, TrajetoAtual.desde) / 3_600_000.0), "parado", tamanho = 28)
                            else Dado("${fmt(TrajetoAtual.velMax, 0)} km/h", "vel. máx.", tamanho = 28)
                        }
                        if (TrajetoAtual.gpsFalso) Text(AVISO_GPS_FALSO, style = body(15, DarkOrange, FontWeight.SemiBold))
                        else if (TrajetoAtual.semSinal && !pausada) Text("Esperando sinal do GPS. Fique em lugar aberto.", style = body(15, DarkOrange, FontWeight.SemiBold))
                        var anotadas by remember { mutableIntStateOf(0) }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (!pausada) PixelButton("Pausar", { TrajetoService.pausar(context) }, Modifier.weight(1f))
                            Box(Modifier.weight(1f)) { BotaoAnotar(store, "Anotar") { anotadas++ } }
                            if (pausada) PixelButton("Terminar", { terminando = true }, Modifier.weight(1f), bg = if (Tema.escuro) Areia else Navy)
                        }
                        if (!pausada) PixelButton("Parar e salvar", { terminando = true }, bg = if (Tema.escuro) Areia else Navy)
                        if (anotadas > 0) Text(plural(anotadas.toLong(), "nota", "notas") + " no diário desta viagem.", style = body(14, Green, FontWeight.SemiBold))
                        // Recado só do começo: depois do primeiro km a pessoa já sabe
                        if (pausada) Text("Pode fechar o app ou dormir no caminho. A viagem fica guardada e continua de onde parou.", style = body(14, Slate))
                        else if (TrajetoAtual.km < 1) Text("Pode desligar a tela e guardar o celular: a gravação continua.", style = body(14, Slate))
                        if (ativo != null) Text(
                            "Encerrar o plano", style = body(15, Slate, FontWeight.SemiBold),
                            modifier = Modifier.clickable(role = Role.Button, onClick = encerrarPlano).padding(vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

/** O alto da prancheta com a viagem parada. */
@Composable
private fun Pausada(agora: Long) {
    val context = LocalContext.current
    var negada by remember { mutableStateOf(false) }
    val comLocal = lembrarComLocalizacao { negada = true }
    val ha = (agora - TrajetoAtual.desde).coerceAtLeast(0) / 3_600_000.0
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (TrajetoAtual.caiu) "A gravação parou" else "Viagem pausada", style = pixel(28), modifier = Modifier.weight(1f))
            Etiqueta(if (ha < 1 / 60.0) "agora" else "há ${duracaoTexto(ha)}", Yellow, Navy)
        }
        Text(
            if (TrajetoAtual.caiu) "O celular fechou o app. O que você rodou até ali está guardado, e dá para continuar."
            else "O GPS está desligado para poupar bateria. O que você rodar agora não entra na viagem.",
            style = body(15, Slate),
        )
        PixelButton("Continuar viagem", { comLocal { TrajetoService.iniciar(context) } }, Modifier.fillMaxWidth())
        if (negada) Text("Para continuar, o app precisa da sua localização. Libere nos ajustes do celular.", style = body(15, DarkOrange, FontWeight.SemiBold))
    }
}

@Composable
private fun JanelaTerminar(agora: Long, fechar: () -> Unit) {
    val context = LocalContext.current
    val t = TrajetoAtual
    val da = t.km >= Gravacao.KM_MINIMO
    var descartar by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(if (descartar) "Descartar a viagem?" else "Terminar a viagem?", style = pixel(24)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val parado = tempoParado(agora, t.parado, t.desde)
                Text(
                    when {
                        descartar -> "${fmt(t.km, 1)} km gravados vão ser apagados. Não dá para desfazer."
                        !da -> "Você rodou menos de 200 metros, então não tem viagem para salvar."
                        else -> "${fmt(t.km, 1)} km em ${duracaoTexto(tempoRodando(t.inicio, agora, t.parado, t.desde) / 3_600_000.0)}" + (if (parado >= 60_000) ", com ${duracaoTexto(parado / 3_600_000.0)} parado." else ".")
                    },
                    style = body(16, Slate),
                )
                if (descartar) PixelButton("Descartar", { TrajetoService.descartar(context); fechar() }, Modifier.fillMaxWidth(), bg = Areia)
                else PixelButton(if (da) "Salvar viagem" else "Terminar", { TrajetoService.parar(context); fechar() }, Modifier.fillMaxWidth())
                PixelButton("Voltar", { if (descartar) descartar = false else fechar() }, Modifier.fillMaxWidth(), bg = if (descartar) Orange else Areia)
                if (da && !descartar) TextButton(onClick = { descartar = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Descartar sem salvar", style = body(16, DarkOrange, FontWeight.SemiBold)) }
            }
        },
        confirmButton = {},
    )
}

private fun iconeDaParada(tipo: String): List<String> = when (tipo) {
    "ABASTECER" -> IC_BOMBA
    "GALAO" -> IC_GALAO
    "PAUSA" -> IC_CAFE
    "TERRA" -> IC_TERRA
    "FIM_DIA" -> IC_CAMA
    else -> IC_CHEGADA
}

@Composable
private fun ProximaParada(x: ParadaAtiva, faltam: Double) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Próxima parada, faltam ${fmt(faltam, 0)} km", style = body(16, DarkOrange, FontWeight.SemiBold))
            Text(x.nome, style = pixel(32), maxLines = 2)
            Text(
                buildAnnotatedString {
                    append("previsto ${fmtHora(x.hora)}")
                    x.tanque?.let {
                        append(", ")
                        val baixo = it <= 0.25
                        withStyle(if (baixo) SpanStyle(color = if (Tema.escuro) Color(0xFFFF8A7A) else Color(0xFFB3261E), fontWeight = FontWeight.Bold) else SpanStyle()) { append("chega com ${(it * 100).toInt()}%") }
                    }
                },
                style = body(16, Slate),
            )
        }
        Box(Modifier.size(56.dp).background(Orange, FormaPixel), contentAlignment = Alignment.Center) { Icone(iconeDaParada(x.tipo), Navy, 48.dp) }
    }
    if (x.lat != null && x.lon != null) {
        val p = Ponto(x.lat, x.lon)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PixelButton("Rota no Waze", { rotaNoWaze(context, p) }, Modifier.weight(1f), bg = Areia)
            PixelButton("Rota no Maps", { rotaNoGoogleMaps(context, p) }, Modifier.weight(1f), bg = Areia)
        }
    }
}

// ---------- O mapa em pixel com a moto andando ----------

private data class ChaveViagem(val vista: Vista, val rota: RotaPlano, val cor: String, val visitados: Set<String>, val noite: Boolean)

private class ViagemDesenhada(val chave: ChaveViagem, val imagem: ImageBitmap, val rota: List<Pair<Int, Int>>, val casa: Pair<Int, Int>?)

/** Quantos pixels do desenho valem 1 grau: cada pixel dá uns 1,3 km de estrada. */
private const val ESCALA_VIAGEM = 88.0

private fun prepararViagem(context: Context, k: ChaveViagem, paradas: List<ParadaAtiva>, kmAgora: Double, pos: Ponto, cor: CorMoto): ViagemDesenhada {
    val dados = MapaAp.dados(context)
    val v = k.vista
    val m = desenharMapa(dados, v, k.visitados, 0.4f)
    riscarVias(m)
    riscarRota(m, k.rota.pontos, k.rota.kms, k.rota.terra, MAPA_CREME)
    val feitos = k.rota.kms.indexOfLast { it <= kmAgora }.coerceAtLeast(0) + 1
    riscarRota(m, k.rota.pontos.take(feitos) + pos, k.rota.kms.copyOf(feitos + 1).also { it[feitos] = kmAgora })
    dados.municipios.forEach { mu -> if (v.dentro(mu.sede) && distanciaKm(mu.sede, k.rota.pontos.first()) > 12) m.figura(FIG_VILA, v.x(mu.sede), v.y(mu.sede), 2, 2) }
    var n = 0
    paradas.forEach { x ->
        val p = if (x.lat != null && x.lon != null) Ponto(x.lat, x.lon) else pontoInterpolado(k.rota.pontos, k.rota.kms, x.km)
        when (x.tipo) {
            "ABASTECER" -> m.alfinete(++n, v.x(p), v.y(p))
            "FIM_DIA" -> m.figura(FIG_CAMA, v.x(p), v.y(p), 5, 11)
            "CHEGADA" -> m.figura(FIG_CHEGADA, v.x(p), v.y(p), 1, 13)
        }
    }
    val casa = k.rota.pontos.first()
    m.figuraDestacada(FIG_GARAGEM, v.x(casa), v.y(casa), 12, 15)
    m.motinho(pos, cor.principal.toInt(), cor.sombra.toInt())
    if (k.noite) escurecer(m.px, 0.8f)
    return ViagemDesenhada(k, imagemDePixels(m.px, v.w, v.h), pixelsDaRota(v, k.rota.pontos), (v.x(casa) to v.y(casa)).takeIf { v.dentro(casa) })
}

@Composable
private fun MapaDaViagem(rota: RotaPlano, paradas: List<ParadaAtiva>, kmAgora: Double, pos: Ponto, cor: CorMoto, visitados: Set<String>) {
    val context = LocalContext.current
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds().background(Color(0xFF24363F))) {
        val esc = escalaDaCena(constraints.maxWidth)
        val w = (constraints.maxWidth + esc - 1) / esc
        val h = (constraints.maxHeight + esc - 1) / esc
        // A janela só muda quando a moto anda um pixel inteiro: aí (e só aí) o mapa é redesenhado
        val vista = Vista.centrada(pos, (w * 0.45).toInt(), (h * 0.6).toInt(), ESCALA_VIAGEM, w, h)
        val chave = ChaveViagem(vista, rota, cor.id, visitados, Tema.escuro)
        val pronto by produceState<ViagemDesenhada?>(null, chave) { value = withContext(Dispatchers.Default) { prepararViagem(context, chave, paradas, kmAgora, pos, cor) } }
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "Mapa da viagem com a sua moto na estrada" }) { pronto?.let { imagemPixel(it.imagem, esc) } }

        val m = pronto ?: return@BoxWithConstraints
        val medidor = rememberTextMeasurer()
        val dens = LocalDensity.current
        val nomes = remember(m) {
            val v = m.chave.vista
            buildList {
                paradas.filter { it.km > kmAgora && it.tipo in setOf("ABASTECER", "FIM_DIA", "CHEGADA") }.forEach { x ->
                    val p = if (x.lat != null && x.lon != null) Ponto(x.lat, x.lon) else pontoInterpolado(rota.pontos, rota.kms, x.km)
                    if (v.dentro(p, -4)) add(Triple(x.nome, v.x(p), v.y(p) - 5))
                }
                m.casa?.let { add(Triple("Sua garagem", it.first, it.second - 7)) }
            }.distinctBy { it.first }.take(4)
        }
        val postas = remember(m, Tema.escala) {
            val v = m.chave.vista
            val (fx, fy) = with(dens) { 16.dp.roundToPx() to 6.dp.roundToPx() }
            val topo = Caixa(0, 0, w, with(dens) { 62.dp.roundToPx() } / esc)
            val ruas = with(dens) { Caixa(w - 122.dp.roundToPx() / esc, h - 84.dp.roundToPx() / esc, 122.dp.roundToPx() / esc, 84.dp.roundToPx() / esc) }
            val moto = Caixa(v.x(pos) - 12, v.y(pos) - 15, 25, 17)
            colocarEtiquetas(
                nomes.map { (nome, x, y) ->
                    val t = medidor.measure(nome, estiloEtiqueta(), maxLines = 1).size
                    PedidoEtiqueta(nome, x, y, (t.width + fx) / esc + 1, (t.height + fy) / esc + 1, if (nome == "Sua garagem") 15 else 8)
                },
                w, h - 14, listOf(moto), m.rota, proibido = listOf(topo, ruas),
            )
        }
        nomes.forEach { (nome, _, _) -> postas[nome]?.let { c -> EtiquetaMapa(nome, null, Modifier.offset { IntOffset(c.x * esc, c.y * esc) }) } }
    }
}
