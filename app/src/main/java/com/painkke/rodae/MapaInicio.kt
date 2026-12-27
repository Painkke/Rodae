package com.painkke.rodae

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * A entrada da aba Mapa: o estado inteiro em pixel, com a sua garagem, a próxima viagem e os municípios
 * que você já visitou acesos. Daqui se procura um destino ou o que tem por perto.
 */

private data class ChaveMapa(val w: Int, val h: Int, val visitados: Set<String>, val plano: String?, val versao: Int, val noite: Boolean)

private class MapaPronto(val imagem: ImageBitmap, val desenho: DesenhoMapa, val casa: Pair<Int, Int>, val destino: Pair<Int, Int>?, val rota: List<Pair<Int, Int>>, val lugarDaCasa: String)

private var mapaGuardado: Pair<ChaveMapa, MapaPronto>? = null

private fun prepararMapa(context: Context, k: ChaveMapa): MapaPronto {
    val dados = MapaAp.dados(context)
    val rota = k.plano?.let { rotaDoPlano(context, it) }?.takeIf { dados.cobre(it.pontos) }
    val v = Vista.enquadrar(dados.cantos, k.w, k.h, 7, 16, 7, 16, escMax = 90.0)
    val m = desenharMapa(dados, v, k.visitados, 0.62f)
    riscarVias(m)
    if (rota != null) riscarRota(m, rota.pontos, rota.kms, rota.terra)
    val casa = casaDaGaragem(context, dados, rota)
    val fim = rota?.pontos?.last()
    val vistos = k.visitados.map { semAcento(it) }.toSet()
    dados.municipios.forEach { mu ->
        val longeDaCasa = distanciaKm(mu.sede, casa) > 12
        if (longeDaCasa && (fim == null || distanciaKm(mu.sede, fim) > 12)) m.figura(if (semAcento(mu.nome) in vistos) FIG_CIDADE else FIG_VILA, v.x(mu.sede), v.y(mu.sede), 2, 2)
    }
    if (fim != null) m.figura(FIG_CHEGADA, v.x(fim), v.y(fim), 1, 13)
    m.figuraDestacada(FIG_GARAGEM, v.x(casa), v.y(casa), 12, 15)
    if (k.noite) escurecer(m.px, 0.8f)
    return MapaPronto(
        imagemDePixels(m.px, k.w, k.h), m, v.x(casa) to v.y(casa), fim?.let { v.x(it) to v.y(it) },
        rota?.let { pixelsDaRota(v, it.pontos) } ?: emptyList(), m.municipioEm(v.x(casa), v.y(casa))?.nome ?: dados.capital,
    )
}

@Composable
fun MapaInicio(
    visitados: Set<String>,
    carimbos: Map<String, Long>,
    proxima: ResumoPlano?,
    irGaragem: () -> Unit,
    planejar: (String) -> Unit,
    perto: (Categoria) -> Unit,
    abrirPlano: (String) -> Unit,
    verPlanos: () -> Unit,
    gravar: () -> Unit,
    sos: () -> Unit,
) {
    val context = LocalContext.current
    var destino by rememberSaveable { mutableStateOf("") }
    var escolhido by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().background(Fundo)) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).background(Color(0xFF24363F)).clipToBounds()) {
            val larg = constraints.maxWidth
            val esc = escalaDaCena(larg)
            // Quando o teclado abre, a tela encolhe: o desenho fica do tamanho que era, só coberto embaixo.
            val altura = remember { IntArray(1) }
            altura[0] = maxOf(altura[0], constraints.maxHeight)
            val chave = ChaveMapa((larg + esc - 1) / esc, (altura[0] + esc - 1) / esc, visitados, proxima?.id, Planejador.versaoLista, Tema.escuro)
            val pronto by produceState(mapaGuardado?.second, chave) {
                value = mapaGuardado?.takeIf { it.first == chave }?.second
                    ?: withContext(Dispatchers.Default) { prepararMapa(context, chave) }.also { mapaGuardado = chave to it }
            }
            Canvas(
                Modifier.fillMaxSize()
                    .semantics { contentDescription = "Mapa do Amapá. ${visitados.size} de 16 municípios visitados" }
                    .pointerInput(pronto, esc) {
                        detectTapGestures { p -> escolhido = pronto?.desenho?.municipioTocado((p.x / esc).toInt(), (p.y / esc).toInt())?.nome }
                    },
            ) { pronto?.let { imagemPixel(it.imagem, esc) } }

            Column(Modifier.padding(start = 16.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Amapá", style = pixel(32, Cream))
                Text("${visitados.size} de 16 municípios", style = body(14, Cream, FontWeight.SemiBold))
                Quadradinhos(visitados.size, 16, lado = 8.dp, vazio = Color(0xFF4A6479))
            }
            BotaoSos(sos, Modifier.align(Alignment.TopEnd).padding(end = 16.dp, top = 12.dp))

            val medidor = rememberTextMeasurer()
            val dens = LocalDensity.current
            val nomeDestino = proxima?.titulo?.substringAfter(" → ") ?: ""
            val kmDestino = proxima?.let { "${fmtInt(it.km.toInt())} km" } ?: ""
            val lugares = remember(pronto, esc, nomeDestino, Tema.escala) {
                val m = pronto ?: return@remember emptyMap()
                val (fx, fy) = with(dens) { 16.dp.roundToPx() to 6.dp.roundToPx() }
                fun pedido(id: String, nome: String, det: String, x: Int, y: Int, longe: Int): PedidoEtiqueta {
                    val a = medidor.measure(nome, estiloEtiqueta(), maxLines = 1).size
                    val b = medidor.measure(det, estiloEtiquetaMenor(), maxLines = 1).size
                    return PedidoEtiqueta(id, x, y, (maxOf(a.width, b.width) + fx) / esc + 1, (a.height + b.height + fy) / esc + 1, longe)
                }
                val topo = with(dens) { listOf(Caixa(0, 0, 170.dp.roundToPx() / esc, 96.dp.roundToPx() / esc), Caixa(chave.w - 90.dp.roundToPx() / esc, 0, 90.dp.roundToPx() / esc, 64.dp.roundToPx() / esc)) }
                val casa = Caixa(m.casa.first - 13, m.casa.second - 16, 26, 18)
                val fim = m.destino
                colocarEtiquetas(
                    listOfNotNull(
                        pedido("casa", "Sua garagem", m.lugarDaCasa, m.casa.first, m.casa.second - 8, 16),
                        fim?.let { pedido("destino", nomeDestino, kmDestino, it.first, it.second - 6, 5) },
                    ),
                    chave.w, chave.h, listOf(casa) + listOfNotNull(fim?.let { Caixa(it.first - 2, it.second - 14, 15, 16) }), m.rota, proibido = topo,
                )
            }
            lugares["casa"]?.let {
                EtiquetaMapa(
                    "Sua garagem", pronto?.lugarDaCasa,
                    Modifier.offset { IntOffset(it.x * esc, it.y * esc) }.clip(FormaPixel).clickable(role = Role.Button, onClickLabel = "Ir para a garagem", onClick = irGaragem),
                )
            }
            lugares["destino"]?.let { EtiquetaMapa(nomeDestino, kmDestino, Modifier.offset { IntOffset(it.x * esc, it.y * esc) }) }
            Text(
                "Mapa: IBGE e Natural Earth", style = body(10, Cream),
                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 9.dp).background(Color(0xB3121A29)).padding(horizontal = 8.dp, vertical = 1.dp),
            )
        }

        Column(
            Modifier.fillMaxWidth().offset(y = (-8).dp).background(Fundo, FormaFolha).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (TrajetoAtual.gravando) PixelButton(if (TrajetoAtual.pausada) "Viagem pausada: ${fmt(TrajetoAtual.km, 1)} km" else "Gravando: ${fmt(TrajetoAtual.km, 1)} km", gravar)
            fun buscar() { if (destino.isNotBlank()) planejar(destino.trim()) }
            Row(
                Modifier.fillMaxWidth().background(CartaoFundo, FormaPixel).heightIn(min = 54.dp).padding(start = 12.dp, end = 5.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icone(IC_MAPA, Orange, 28.dp)
                BasicTextField(
                    destino, { destino = it }, Modifier.weight(1f).semantics { contentDescription = "Para onde vamos?" },
                    textStyle = body(18), singleLine = true, cursorBrush = SolidColor(Orange),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { buscar() }),
                    decorationBox = { campo ->
                        Box(contentAlignment = Alignment.CenterStart) {
                            if (destino.isEmpty()) Text("Para onde vamos?", style = body(18, Slate))
                            campo()
                        }
                    },
                )
                if (destino.isNotBlank()) BotaoCurto("Planejar", ::buscar, fundo = Orange)
            }
            val nome = escolhido
            if (nome != null) {
                val quando = carimbos.entries.firstOrNull { it.key.endsWith("/AP") && semAcento(it.key.substringBefore("/")) == semAcento(nome) }?.value
                Row(
                    Modifier.fillMaxWidth().background(Areia, FormaPixel).heightIn(min = 72.dp).padding(start = 14.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(nome, style = pixel(21), maxLines = 2)
                        Text(
                            quando?.let { "visitado em " + SimpleDateFormat("dd/MM/yy", Locale("pt", "BR")).format(Date(it)) } ?: "ainda não visitado",
                            style = body(14, if (quando != null) Green else Slate, FontWeight.SemiBold),
                        )
                    }
                    BotaoCurto("Ir até lá", { planejar("$nome, AP") }, fundo = Orange)
                    BotaoFechar({ escolhido = null })
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BotaoIcone(IC_BOMBA, "Postos", { perto(Categoria.POSTO) }, Modifier.weight(1f))
                    BotaoIcone(IC_CHAVE, "Oficinas", { perto(Categoria.OFICINA) }, Modifier.weight(1f))
                    BotaoIcone(IC_PNEU, "Borracharia", { perto(Categoria.BORRACHARIA) }, Modifier.weight(1f))
                    BotaoIcone(IC_CAMA, "Pousadas", { perto(Categoria.POUSADA) }, Modifier.weight(1f))
                }
            }
            if (proxima != null) {
                Row(
                    Modifier.fillMaxWidth().clip(FormaPixel).background(CartaoEscuro).clickable(role = Role.Button, onClickLabel = "Abrir o plano") { abrirPlano(proxima.id) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Próxima viagem, ${faltaParaSair(proxima.saida)}", style = body(14, Yellow, FontWeight.SemiBold))
                        val (de, ate) = proxima.titulo.split(" → ").let { it.first() to it.last() }
                        TextoRota(de, ate, pixel(22, Cream))
                    }
                    Icone(SETA_IR, Yellow, 24.dp)
                }
            } else {
                PixelButton("Minhas viagens planejadas", verPlanos, bg = Areia)
            }
        }
    }
}
