package com.painkke.rodae

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * O plano de viagem pronto: o mapa emoldurado na parede, com as paradas em alfinetes numerados, e embaixo
 * a prancheta com os mesmos números, hora por hora.
 */

/** Cor da parede atrás do quadro (o desenho dela é o mesmo da garagem). */
val Parede: Color get() = if (Tema.escuro) Color(0xFF141C2E) else Color(0xFF1A2434)

private val CORES_FIG = CORES_MAPA.mapValues { Color(it.value) }

/** Alfinete numerado, igual ao do mapa. Com [alerta], amarelo. */
@Composable
fun Alfinete(numero: Int, alerta: Boolean = false) {
    Box(Modifier.size(24.dp, 26.dp), contentAlignment = Alignment.TopCenter) {
        PixelSprite(FIG_PINO, 2.dp, extra = if (alerta) CORES_FIG + mapOf('o' to Color(0xFFFFC94A), 'O' to Color(0xFFC9891F)) else CORES_FIG)
        Text("$numero", style = pixel(13, Navy), textAlign = TextAlign.Center, modifier = Modifier.padding(top = 1.dp))
    }
}

/** Os números das abastecidas, na ordem da viagem: os mesmos no mapa e na lista. */
fun numerosDasParadas(r: Roteiro): Map<Parada, Int> {
    var n = 0
    return r.paradas.filter { it.tipo == TipoParada.ABASTECER }.associateWith { ++n }
}

private class QuadroPronto(val imagem: ImageBitmap, val mapaX: Int, val mapaY: Int, val vista: Vista, val rota: List<Pair<Int, Int>>, val figuras: List<Caixa>)

private data class ChaveQuadro(val id: String, val saida: Long, val w: Int, val topo: Int, val nota: Int, val faixa: Int, val noite: Boolean)

private const val LADO = 5
private const val ALT_MAPA = 160
private const val BASE = 34

private fun prepararQuadro(context: Context, p: PlanoCompleto, k: ChaveQuadro): QuadroPronto {
    val dados = MapaAp.dados(context)
    val w = k.w - 2 * (LADO + 4)
    val t = p.dados.trajeto
    val v = if (k.faixa > 0) Vista.enquadrar(t.pontos, w, ALT_MAPA, 16, 20 + k.faixa, 16, BASE) else Vista.enquadrar(t.pontos, w, ALT_MAPA, 16, 18, k.nota + 10, BASE)
    val m = desenharMapa(dados, v, nevoa = 0f)
    riscarVias(m)
    val (_, rota, figuras) = desenharMapaDoPlano(m, p)
    val (px, qw, qh) = montarQuadro(m, k.topo, LADO, 4, k.noite)
    return QuadroPronto(imagemDePixels(px, qw, qh), LADO + 4, k.topo + 4, v, rota, figuras)
}

/** O mapa do plano com tudo desenhado: a linha da rota e as figuras, para os nomes desviarem delas. */
data class MapaDoPlano(val desenho: DesenhoMapa, val rota: List<Pair<Int, Int>>, val figuras: List<Caixa>)

/**
 * Põe no mapa [m] a rota, as sedes dos municípios, os alfinetes numerados, onde dorme, a chegada e a garagem.
 * Fora do estado desenhado ([noEstado] falso), as cidades são as do próprio caminho. Sem [alfinetes], as
 * abastecidas não aparecem.
 */
fun desenharMapaDoPlano(m: DesenhoMapa, p: PlanoCompleto, noEstado: Boolean = true, alfinetes: Boolean = true): MapaDoPlano {
    val v = m.vista
    val t = p.dados.trajeto
    riscarRota(m, t.pontos, t.kms(), p.dados.terra)
    val figuras = mutableListOf<Caixa>()
    if (!noEstado) p.dados.cidades.filter { it.tipo != "village" && it.km > 12 && it.km < t.kmTotal - 12 }.forEach { m.figura(FIG_VILA, v.x(it.ponto), v.y(it.ponto), 2, 2) }
    else m.dados.municipios.forEach { if (distanciaKm(it.sede, t.pontos.first()) > 12) m.figura(FIG_VILA, v.x(it.sede), v.y(it.sede), 2, 2) }
    fun em(x: Parada) = (x.ponto ?: t.ponto(x.km)).let { v.x(it) to v.y(it) }
    val numeros = numerosDasParadas(p.roteiro)
    // Posto colado na chegada ou em onde dorme: fica só a bandeira ou a cama, sem um alfinete sobrando atrás
    val marcos = p.roteiro.paradas.filter { it.tipo == TipoParada.FIM_DIA || it.tipo == TipoParada.CHEGADA }.map { em(it) }
    p.roteiro.paradas.forEach { x ->
        val (a, b) = em(x)
        when (x.tipo) {
            TipoParada.ABASTECER -> if (alfinetes && marcos.none { (c, d) -> kotlin.math.abs(c - a) <= 5 && kotlin.math.abs(d - b) <= 6 }) { m.alfinete(numeros.getValue(x), a, b); figuras += Caixa(a - 5, b - 11, 11, 12) }
            TipoParada.FIM_DIA -> { m.figura(FIG_CAMA, a, b, 5, 11); figuras += Caixa(a - 5, b - 11, 11, 12) }
            TipoParada.CHEGADA -> { m.figura(FIG_CHEGADA, a, b, 1, 13); figuras += Caixa(a - 2, b - 14, 15, 16) }
            else -> {}
        }
    }
    val casa = v.x(t.pontos.first()) to v.y(t.pontos.first())
    m.figuraDestacada(FIG_GARAGEM, casa.first, casa.second, 12, 15)
    figuras += Caixa(casa.first - 13, casa.second - 16, 26, 18)
    return MapaDoPlano(m, pixelsDaRota(v, t.pontos), figuras)
}

@Composable
fun TelaPlano(p: PlanoCompleto, moto: Moto, comecar: (PlanoCompleto) -> Unit, abrirChecklist: () -> Unit, conferirMoto: () -> Unit, voltar: () -> Unit) {
    val context = LocalContext.current
    var apagando by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Parede)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            QuadroDoPlano(p, voltar)
            Prancheta(Modifier.offset(y = (-26).dp)) {
                AbasDoPlano()
                if (Planejador.aba == 0) Paradas(p) else DetalhesDoPlano(p, moto, abrirChecklist, conferirMoto)
                PixelButton("Apagar viagem", { apagando = true }, bg = Areia)
                p.avisos.forEach { Text(it, style = body(13, DarkOrange)) }
                Text("Plano salvo no celular. Dados do OpenStreetMap e Open-Meteo: o mapa é colaborativo, pode faltar posto ou trecho de terra, principalmente no interior.", style = body(12, Slate))
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Parede).padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PixelButton("Começar a viagem", { comecar(p) }, Modifier.weight(1f))
            Box(
                Modifier.size(60.dp, if (Tema.grande) 64.dp else 54.dp).clip(FormaPixel).background(Color(0xFF2B3B53))
                    .clickable(role = Role.Button) { prepararBagagem(context, p); abrirChecklist() }
                    .semantics { contentDescription = "Montar a bagagem e o checklist" },
                contentAlignment = Alignment.Center,
            ) { Icone(IC_LISTA, Cream) }
        }
    }
    if (apagando) {
        ConfirmarApagarViagem(
            "${p.origemNome} a ${p.destinoNome}", p.roteiro.paradas.first().hora,
            sim = { apagando = false; Planejador.apagar(context, p.id); voltar() }, nao = { apagando = false },
        )
    }
}

@Composable
private fun QuadroDoPlano(p: PlanoCompleto, voltar: () -> Unit) {
    val context = LocalContext.current
    val r = p.roteiro
    val saida = r.paradas.first().hora
    val dados = remember { MapaAp.dados(context) }
    val emPixel = remember(p.id) { dados.cobre(p.dados.trajeto.pontos) }
    val dens = LocalDensity.current

    Box {
        if (emPixel) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val larg = constraints.maxWidth
                val esc = escalaDaCena(larg)
                fun arte(d: androidx.compose.ui.unit.Dp) = with(dens) { d.roundToPx() } / esc + 1
                val pts = p.dados.trajeto.pontos
                // Rota mais larga que alta: a nota vira uma faixa em cima; senão, fica pendurada ao lado
                val deitada = (pts.maxOf { it.lon } - pts.minOf { it.lon }) > (pts.maxOf { it.lat } - pts.minOf { it.lat }) * 1.15
                val letra = (Tema.escala * dens.fontScale).coerceIn(1f, 1.3f)
                val chave = ChaveQuadro(p.id, saida, (larg + esc - 1) / esc, arte((56 + 6 * letra).dp), arte((92 * letra).dp), if (deitada) arte((54 * letra).dp) else 0, Tema.escuro)
                val q by produceState<QuadroPronto?>(null, chave) { value = withContext(Dispatchers.Default) { prepararQuadro(context, p, chave) } }
                val altPx = (chave.topo + 8 + ALT_MAPA + 4) * esc
                Canvas(Modifier.fillMaxWidth().height(with(dens) { altPx.toDp() }).semantics { contentDescription = "Mapa da viagem com as paradas marcadas" }) { q?.let { imagemPixel(it.imagem, esc) } }

                q?.let { quadro ->
                    val medidor = rememberTextMeasurer()
                    val w = quadro.vista.w
                    val nota = if (deitada) Caixa(6, 6, w - 12, chave.faixa) else Caixa(w - chave.nota - 5, 6, chave.nota, arte((156 * letra).dp))
                    val nomes = remember(quadro) { nomesNoMapa(p) }
                    val postas = remember(quadro, esc, Tema.escala) {
                        val (fx, fy) = with(dens) { 16.dp.roundToPx() to 6.dp.roundToPx() }
                        val pedidos = nomes.map { n ->
                            val a = medidor.measure(n.nome, estiloEtiqueta(), maxLines = 1).size
                            val b = n.detalhe?.let { medidor.measure(it, estiloEtiquetaMenor(), maxLines = 1).size }
                            PedidoEtiqueta(n.nome + n.detalhe, quadro.vista.x(n.ponto), quadro.vista.y(n.ponto) - 5, (maxOf(a.width, b?.width ?: 0) + fx) / esc + 1, (a.height + (b?.height ?: 0) + fy) / esc + 1, n.longe)
                        }
                        colocarEtiquetas(pedidos, w, ALT_MAPA - 24, quadro.figuras, quadro.rota, proibido = listOf(nota))
                    }
                    nomes.forEach { n ->
                        postas[n.nome + n.detalhe]?.let { c ->
                            EtiquetaMapa(
                                n.nome, n.detalhe, Modifier.offset { IntOffset((c.x + quadro.mapaX) * esc, (c.y + quadro.mapaY) * esc) },
                                if (n.terra) Color(0xFF6B3D1E) else Navy,
                            )
                        }
                    }
                    Nota(r, deitada, Modifier.offset { IntOffset((nota.x + quadro.mapaX) * esc, (nota.y + quadro.mapaY) * esc) }.width(with(dens) { (nota.w * esc).toDp() }))
                }
            }
        } else {
            // Fora do estado desenhado: o mapa de ruas entra na mesma moldura
            Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, top = 62.dp, bottom = 4.dp)) {
                Box(Modifier.fillMaxWidth().height(280.dp).background(Madeira).padding(6.dp)) {
                    val (marcadores, linhas) = remember(p.id, saida) { desenhoDoPlano(p) }
                    var tocada by remember { mutableStateOf<Parada?>(null) }
                    MapaOsm(Modifier.fillMaxSize(), null, marcadores, linhas, enquadrar = p.id, aoTocar = { mk -> tocada = r.paradas.firstOrNull { it.ponto == mk.ponto } })
                    tocada?.let { x -> x.ponto?.let { pt -> JanelaRotaPonto(tituloDaParada(x), "${fmtHora(x.hora)} · ${detalheDaParada(x)}", pt) { tocada = null } } }
                }
                Nota(r, true, Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 30.dp))
            }
        }

        Row(Modifier.fillMaxWidth().padding(end = 16.dp, top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            BotaoVoltar(voltar, Cream)
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Mudar o dia e a hora") { escolherSaida(context, saida) { Planejador.mudarSaida(context, it) } }) {
                // Nomes compridos: o destino em cima, inteiro, e a origem na linha de baixo
                val comprido = p.origemNome != AQUI && p.origemNome.length + p.destinoNome.length > 19 / (Tema.escala * dens.fontScale).coerceAtLeast(1f)
                TextoRota(if (comprido) AQUI else p.origemNome, p.destinoNome, pixel(23, Cream), linhas = 1)
                Text(
                    if (comprido) "de ${p.origemNome}, ${fmtDia(saida).lowercase()} às ${fmtHora(saida)}" else "${fmtDia(saida).lowercase()}, saída às ${fmtHora(saida)}",
                    style = body(13, Color(0xFFE3EAF2)), maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
            }
            BotaoCurto("Editar", { Planejador.editando = true }, Modifier.padding(start = 8.dp), fundo = Color(0xFF0F1826), tinta = Cream)
        }
    }
}

class NomeNoMapa(val nome: String, val detalhe: String?, val ponto: Ponto, val longe: Int, val terra: Boolean = false)

/** O que merece nome no mapa: a chegada, onde dorme e o maior trecho de terra. */
fun nomesNoMapa(p: PlanoCompleto): List<NomeNoMapa> = buildList {
    val t = p.dados.trajeto
    add(NomeNoMapa(p.destinoNome, null, t.pontos.last(), 7))
    p.roteiro.paradas.filter { it.tipo == TipoParada.FIM_DIA }.forEach { add(NomeNoMapa(it.nome, "dorme aqui", it.ponto ?: t.ponto(it.km), 8)) }
    p.dados.terra.maxByOrNull { it.km }?.takeIf { it.km >= 10 }?.let { add(NomeNoMapa("${it.km.toInt()} km", "de terra", t.ponto((it.de + it.ate) / 2), 6, terra = true)) }
}

/** A notinha com os números da viagem, presa no mapa. */
@Composable
private fun Nota(r: Roteiro, deitada: Boolean, modifier: Modifier) {
    val gasto = r.custo?.let { "R$ ${fmt(it, 0)}" } ?: "${fmt(r.litros, 1)} L"
    val dias = if (r.dias.size == 1) "1 dia" else "${r.dias.size} dias"
    val escuro = Color(0xFF4C5A6B)
    if (deitada) Row(modifier.background(PapelClaro, FormaPixel).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Dado("${fmtInt(r.kmTotal.toInt())} km", dias, cor = Navy, tamanho = 20, corLegenda = escuro)
        Dado(duracaoTexto(r.horasPilotando), "pilotando", cor = Navy, tamanho = 20, corLegenda = escuro)
        Dado(gasto, "gasolina", cor = Navy, tamanho = 20, corLegenda = escuro)
    } else Column(modifier.background(PapelClaro, FormaPixel).padding(start = 11.dp, end = 6.dp, top = 11.dp, bottom = 9.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Dado("${fmtInt(r.kmTotal.toInt())} km", dias, cor = Navy, tamanho = 21, corLegenda = escuro)
        Dado(duracaoTexto(r.horasPilotando), "pilotando", cor = Navy, tamanho = 21, corLegenda = escuro)
        Dado(gasto, "gasolina", cor = Navy, tamanho = 21, corLegenda = escuro)
    }
}

/** A prancheta de madeira com o papel preso. */
@Composable
fun Prancheta(modifier: Modifier = Modifier, conteudo: @Composable ColumnScope.() -> Unit) {
    Box(modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        Box(Modifier.fillMaxWidth().padding(top = 9.dp).background(Madeira, FormaPixel).padding(8.dp)) {
            Column(
                Modifier.fillMaxWidth().background(Papel, FormaPixel).padding(start = 12.dp, end = 12.dp, top = 20.dp, bottom = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = conteudo,
            )
        }
        Prendedor(Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun AbasDoPlano() {
    Row(Modifier.fillMaxWidth().background(Areia, FormaPixel).padding(3.dp)) {
        listOf("Paradas", "Clima, gasolina e apoio").forEachIndexed { i, nome ->
            val on = Planejador.aba == i
            Box(
                Modifier.weight(if (i == 0) 0.7f else 1.3f).clip(FormaPixel).background(if (on) (if (Tema.escuro) Orange else Navy) else Color.Transparent)
                    .clickable(role = Role.Tab) { Planejador.aba = i }.heightIn(min = 44.dp).padding(horizontal = 6.dp),
                contentAlignment = Alignment.Center,
            ) { Text(nome, style = body(14, if (on) (if (Tema.escuro) Navy else Cream) else Tinta, FontWeight.SemiBold), textAlign = TextAlign.Center) }
        }
    }
}

@Composable
private fun Paradas(p: PlanoCompleto) {
    val context = LocalContext.current
    val r = p.roteiro
    val numeros = remember(r) { numerosDasParadas(r) }
    var mandando by remember { mutableStateOf(false) }
    if (mandando) JanelaFamilia(p) { mandando = false }
    if (r.alertas.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        r.alertas.sortedByDescending { it.grave }.forEach { AlertaDaViagem(it) }
    }
    r.dias.forEach { d ->
        val ps = r.paradas.filter { it.dia == d.dia }
        Column {
            if (r.dias.size > 1) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Dia ${d.dia}, ${fmtDia(ps.first().hora).lowercase()}", style = pixel(20))
                    Text("${(d.kmAte - d.kmDe).toInt()} km, ${duracaoTexto(d.horasPilotando)} pilotando", style = body(13, Slate), modifier = Modifier.padding(bottom = 2.dp))
                }
            }
            ps.forEach { LinhaDaParada(it, numeros[it]) }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PixelButton("Enviar à família", { mandando = true }, Modifier.weight(1f), bg = Areia)
        PixelButton("Rota no Maps", { abrirRotaNoMaps(context, p.origem, p.destino, p.meio) }, Modifier.weight(1f), bg = Areia)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PixelButton("Mudar dia e hora", { escolherSaida(context, r.paradas.first().hora) { Planejador.mudarSaida(context, it) } }, Modifier.weight(1f), bg = Areia)
        PixelButton("Outras viagens", { Planejador.editando = true; Planejador.versaoLista++ }, Modifier.weight(1f), bg = Areia)
    }
}

/** Um cuidado da viagem: o resumo numa linha; tocando, abre a explicação. */
@Composable
private fun AlertaDaViagem(a: Alerta) {
    var aberto by remember(a) { mutableStateOf(false) }
    val cor = if (a.grave) DarkOrange else Tinta
    Row(
        Modifier.fillMaxWidth().clip(FormaPixel).background(if (a.grave) AvisoFundo else Areia)
            .clickable(role = Role.Button, onClickLabel = if (aberto) "Fechar" else "Explicar") { aberto = !aberto }.heightIn(min = 46.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = if (aberto) Alignment.Top else Alignment.CenterVertically,
    ) {
        Icone(IC_ALERTA, if (a.grave) DarkOrange else Slate, 26.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(a.titulo, style = body(16, cor, FontWeight.Bold))
            if (aberto) Text(a.texto, style = body(15))
        }
        Icone(if (aberto) SETA_FECHAR else SETA_ABRIR, cor, 20.dp)
    }
}

/** Uma linha da prancheta. Tocar nela traça a rota até o lugar. */
@Composable
private fun LinhaDaParada(x: Parada, numero: Int?) {
    var rota by remember { mutableStateOf(false) }
    val temRota = x.ponto != null && x.tipo !in setOf(TipoParada.SAIDA, TipoParada.TERRA, TipoParada.INICIO_DIA)
    Row(
        Modifier.fillMaxWidth().pontilhado(Borda)
            .then(if (temRota) Modifier.clickable(role = Role.Button, onClickLabel = "Traçar rota até aqui") { rota = true } else Modifier)
            .heightIn(min = 50.dp).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.width(32.dp), contentAlignment = Alignment.Center) {
            when (x.tipo) {
                TipoParada.SAIDA, TipoParada.INICIO_DIA -> Icone(IC_CASA, DarkOrange, 28.dp)
                TipoParada.ABASTECER -> Alfinete(numero ?: 0)
                TipoParada.GALAO -> Icone(IC_GALAO, if (Tema.escuro) Color(0xFFFF7A66) else Vermelho, 28.dp)
                TipoParada.PAUSA -> Icone(IC_CAFE, Slate, 28.dp)
                TipoParada.TERRA -> Icone(IC_TERRA, if (Tema.escuro) Color(0xFFD9A066) else Color(0xFF8A5228), 28.dp)
                TipoParada.FIM_DIA -> PixelSprite(FIG_CAMA, 2.dp, extra = CORES_FIG)
                TipoParada.CHEGADA -> Icone(IC_CHEGADA, Tinta, 28.dp)
            }
        }
        Text(fmtHora(x.hora), style = pixel(19), modifier = Modifier.width(larguraDeTexto(46)), maxLines = 1)
        Column(Modifier.weight(1f)) {
            Text(tituloNaPrancheta(x), style = body(16, Tinta, FontWeight.Bold))
            val chega = x.tanqueAoChegar?.let { "chega com ${(it * 100).toInt()}%" }
            val poe = if (x.litros > 0) "pôr ${fmt(x.litros, 1)} L" + (x.custo?.let { ", R$ ${fmt(it, 0)}" } ?: "") else null
            if (chega != null || poe != null) {
                val baixo = (x.tanqueAoChegar ?: 1.0) <= 0.25
                Text(
                    buildAnnotatedString {
                        if (chega != null) withStyle(if (baixo) SpanStyle(color = if (Tema.escuro) Color(0xFFFF8A7A) else Color(0xFFB3261E), fontWeight = FontWeight.Bold) else SpanStyle()) { append(chega) }
                        if (poe != null) append(if (chega != null) ", $poe" else poe)
                    },
                    style = body(14, Slate),
                )
            }
            x.detalhe.split("\n").filter { it.isNotBlank() }.forEachIndexed { i, l -> Text(l, style = if (i == 0) body(14, Slate) else body(14, DarkOrange, FontWeight.SemiBold)) }
        }
    }
    if (rota && x.ponto != null) JanelaRotaPonto(tituloDaParada(x), detalheDaParada(x), x.ponto) { rota = false }
}

private fun tituloNaPrancheta(x: Parada): String = when (x.tipo) {
    TipoParada.SAIDA, TipoParada.ABASTECER, TipoParada.FIM_DIA, TipoParada.CHEGADA, TipoParada.TERRA -> x.nome
    TipoParada.INICIO_DIA -> "Saída de ${x.nome}"
    TipoParada.PAUSA -> if (x.nome.startsWith("km ")) "Pausa no ${x.nome}" else "Pausa em ${x.nome}"
    TipoParada.GALAO -> if (x.nome.startsWith("km ")) "Galão no tanque, ${x.nome}" else "Galão no tanque, perto de ${x.nome}"
}
