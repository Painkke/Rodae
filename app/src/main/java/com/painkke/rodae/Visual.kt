package com.painkke.rodae

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import kotlin.math.roundToInt

/*
 * As peças do visual do app: cantos em degrau, plaquinhas, folhas de papel, ícones e imagens em pixel.
 * Regra: um ponto do desenho ocupa um número inteiro de pixels da tela, para nada borrar nem entortar.
 */

/** Tamanho de um degrau (2 dp), em pixels inteiros da tela. */
private fun degrau(d: Density): Float = with(d) { 2.dp.toPx() }.roundToInt().coerceAtLeast(1).toFloat()

/** Cantos em degrau nos quatro lados. */
object FormaPixel : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = degrau(density)
        val w = size.width
        val h = size.height
        if (w < 4 * p || h < 4 * p) return Outline.Rectangle(androidx.compose.ui.geometry.Rect(0f, 0f, w, h))
        return Outline.Generic(
            Path().apply {
                moveTo(0f, 2 * p); lineTo(p, 2 * p); lineTo(p, p); lineTo(2 * p, p); lineTo(2 * p, 0f)
                lineTo(w - 2 * p, 0f); lineTo(w - 2 * p, p); lineTo(w - p, p); lineTo(w - p, 2 * p); lineTo(w, 2 * p)
                lineTo(w, h - 2 * p); lineTo(w - p, h - 2 * p); lineTo(w - p, h - p); lineTo(w - 2 * p, h - p); lineTo(w - 2 * p, h)
                lineTo(2 * p, h); lineTo(2 * p, h - p); lineTo(p, h - p); lineTo(p, h - 2 * p); lineTo(0f, h - 2 * p)
                close()
            },
        )
    }
}

/** A folha que sobe por cima do desenho: degraus maiores, só nos cantos de cima. */
object FormaFolha : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val p = degrau(density)
        val w = size.width
        return Outline.Generic(
            Path().apply {
                moveTo(0f, 4 * p); lineTo(p, 4 * p); lineTo(p, 2 * p); lineTo(2 * p, 2 * p); lineTo(2 * p, p); lineTo(4 * p, p); lineTo(4 * p, 0f)
                lineTo(w - 4 * p, 0f); lineTo(w - 4 * p, p); lineTo(w - 2 * p, p); lineTo(w - 2 * p, 2 * p); lineTo(w - p, 2 * p); lineTo(w - p, 4 * p); lineTo(w, 4 * p)
                lineTo(w, size.height); lineTo(0f, size.height)
                close()
            },
        )
    }
}

// ---------- Imagens em pixel ----------

/** Abre um PNG do app como vetor de cores, sem mudar de tamanho. */
fun pixelsDoRecurso(context: Context, res: Int): Triple<IntArray, Int, Int> {
    val b = BitmapFactory.decodeResource(context.resources, res, BitmapFactory.Options().apply { inScaled = false })
    val px = IntArray(b.width * b.height)
    b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
    return Triple(px, b.width, b.height)
}

fun pixelsDoBitmap(b: Bitmap): IntArray = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

fun imagemDePixels(px: IntArray, w: Int, h: Int): ImageBitmap = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()

/** Desenha a imagem com cada ponto ocupando [escala] pixels da tela, a partir de ([x], [y]). */
fun DrawScope.imagemPixel(img: ImageBitmap, escala: Int, x: Int = 0, y: Int = 0) = drawImage(
    img, dstOffset = IntOffset(x, y), dstSize = IntSize(img.width * escala, img.height * escala), filterQuality = FilterQuality.None,
)

/** Ícone de 16 pontos de uma cor só, em [lado]. Sem [descricao], é enfeite (o leitor de tela pula). */
@Composable
fun Icone(linhas: List<String>, cor: Color, lado: Dp = 32.dp, modifier: Modifier = Modifier, descricao: String? = null) {
    val m = if (descricao != null) modifier.semantics { contentDescription = descricao } else modifier
    Canvas(m.size(lado)) {
        val n = linhas.maxOf { it.length }
        val p = (size.minDimension / n).toInt().coerceAtLeast(1)
        val ox = ((size.width - p * n) / 2).toInt()
        val oy = ((size.height - p * linhas.size) / 2).toInt()
        linhas.forEachIndexed { y, l ->
            var x = 0
            while (x < l.length) {
                if (l[x] == '.') { x++; continue }
                var f = x
                while (f < l.length && l[f] != '.') f++
                drawRect(cor, Offset((ox + x * p).toFloat(), (oy + y * p).toFloat()), Size(((f - x) * p).toFloat(), p.toFloat()))
                x = f
            }
        }
    }
}

private val SETA_ROTA = listOf("....kk....", ".....kk...", "......kk..", "kkkkkkkkkk", "kkkkkkkkkk", "......kk..", ".....kk...", "....kk....")
val SETA_VOLTAR = listOf(".....kk.", "....kk..", "...kk...", "..kk....", ".kk.....", ".kk.....", "..kk....", "...kk...", "....kk..", ".....kk.")
val SETA_IR = SETA_VOLTAR.map { it.reversed() }
val SETA_ABRIR = listOf("..........", "kk......kk", "kkk....kkk", ".kkk..kkk.", "..kkkkkk..", "...kkkk...", "....kk....", "..........")
val SETA_FECHAR = SETA_ABRIR.reversed()
val FECHAR = listOf("kk......kk", "kkk....kkk", ".kkk..kkk.", "..kkkkkk..", "...kkkk...", "...kkkk...", "..kkkkkk..", ".kkk..kkk.", "kkk....kkk", "kk......kk")

/** "Macapá → Oiapoque", com a seta em pixel. Quebra de linha sozinho se os nomes forem compridos. Sem nome de origem, só o destino. */
@Composable
fun TextoRota(origem: String, destino: String, estilo: TextStyle, corSeta: Color = Orange, modifier: Modifier = Modifier, linhas: Int = 2) {
    val texto = remember(origem, destino) {
        buildAnnotatedString {
            if (origem != AQUI) {
                append("$origem ")
                appendInlineContent("seta", "→")
                append(" ")
            }
            append(destino)
        }
    }
    val seta = InlineTextContent(Placeholder(0.95.em, 0.8.em, PlaceholderVerticalAlign.TextCenter)) {
        Canvas(Modifier.fillMaxSize()) {
            val p = minOf(size.width / 10, size.height / 8).toInt().coerceAtLeast(1)
            val ox = ((size.width - 10 * p) / 2).toInt()
            val oy = ((size.height - 8 * p) / 2).toInt()
            SETA_ROTA.forEachIndexed { y, l -> l.forEachIndexed { x, ch -> if (ch != '.') drawRect(corSeta, Offset((ox + x * p).toFloat(), (oy + y * p).toFloat()), Size(p.toFloat(), p.toFloat())) } }
        }
    }
    Text(texto, style = estilo, inlineContent = mapOf("seta" to seta), maxLines = linhas, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

// ---------- Peças ----------

/** Plaquinha creme com o nome de um objeto da garagem. */
@Composable
fun Placa(texto: String, modifier: Modifier = Modifier) {
    Text(
        texto, style = body(12, Navy, FontWeight.Bold), maxLines = 1, softWrap = false,
        modifier = modifier.background(PapelClaro, FormaPixel).padding(start = 6.dp, end = 6.dp, top = 1.dp, bottom = 2.dp),
    )
}

/** Etiqueta escura em cima do mapa: nome e, se tiver, uma linha menor embaixo. */
@Composable
fun EtiquetaMapa(nome: String, detalhe: String? = null, modifier: Modifier = Modifier, fundo: Color = Navy) {
    Column(modifier.background(fundo, FormaPixel).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(nome, style = estiloEtiqueta(), maxLines = 1, softWrap = false)
        if (detalhe != null) Text(detalhe, style = estiloEtiquetaMenor(), maxLines = 1, softWrap = false)
    }
}

fun estiloEtiqueta() = body(14, Cream, FontWeight.Bold)
fun estiloEtiquetaMenor() = body(12, Cream)

/** Botão vermelho de emergência, sempre no mesmo canto. */
@Composable
fun BotaoSos(abrir: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.clip(FormaPixel).background(Vermelho).clickable(role = Role.Button, onClickLabel = "Abrir emergência", onClick = abrir)
            .heightIn(min = 44.dp).padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) { Text("SOS", style = body(16, Color.White, FontWeight.Bold)) }
}

/** Seta de voltar (área de toque de 48 dp). */
@Composable
fun BotaoVoltar(voltar: () -> Unit, cor: Color = Tinta, modifier: Modifier = Modifier) {
    Box(
        modifier.size(48.dp).clickable(role = Role.Button, onClick = voltar).semantics { contentDescription = "Voltar" },
        contentAlignment = Alignment.Center,
    ) { Icone(SETA_VOLTAR, cor, 24.dp) }
}

/** Botão pequeno, só de texto, com fundo. */
@Composable
fun BotaoCurto(texto: String, tocar: () -> Unit, modifier: Modifier = Modifier, fundo: Color = Navy, tinta: Color = textoSobre(fundo)) {
    Box(
        modifier.clip(FormaPixel).background(fundo).clickable(role = Role.Button, onClick = tocar).heightIn(min = 46.dp).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(texto, style = body(15, tinta, FontWeight.SemiBold), maxLines = 1) }
}

/** Um "x" para tirar um cartão da tela (área de toque de 48 dp). */
@Composable
fun BotaoFechar(fechar: () -> Unit, cor: Color = Slate, modifier: Modifier = Modifier) {
    Box(
        modifier.size(48.dp).clickable(role = Role.Button, onClick = fechar).semantics { contentDescription = "Fechar" },
        contentAlignment = Alignment.Center,
    ) { Icone(FECHAR, cor, 20.dp) }
}

/** Texto de uma linha só, que diminui se não couber. */
@Composable
fun TextoJusto(texto: String, estilo: TextStyle, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val largura = rememberTextMeasurer().measure(texto, estilo, maxLines = 1, softWrap = false).size.width
        val cabe = if (largura > constraints.maxWidth) constraints.maxWidth / largura.toFloat() * 0.98f else 1f
        Text(texto, style = estilo.copy(fontSize = estilo.fontSize * cabe), maxLines = 1, softWrap = false)
    }
}

/** Botão com ícone em cima e nome embaixo. */
@Composable
fun BotaoIcone(icone: List<String>, texto: String, tocar: () -> Unit, modifier: Modifier = Modifier, fundo: Color = Areia) {
    Column(
        modifier.clip(FormaPixel).background(fundo).clickable(role = Role.Button, onClick = tocar).heightIn(min = 72.dp).padding(horizontal = 3.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Icone(icone, textoSobre(fundo))
        TextoJusto(texto, body(13, textoSobre(fundo), FontWeight.SemiBold))
    }
}

/** Uma opção de uma fileira de escolhas. A escolhida fica laranja. */
@Composable
fun Opcao(nome: String, marcada: Boolean, modifier: Modifier = Modifier, detalhe: String? = null, papel: Role = Role.RadioButton, ativa: Boolean = true, tocar: () -> Unit) {
    Column(
        modifier.clip(FormaPixel).background(if (marcada) Orange else Areia)
            .clickable(enabled = ativa, role = papel, onClick = tocar).semantics { selected = marcada }
            .heightIn(min = 46.dp).padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        Text(nome, style = body(14, if (marcada) Navy else if (ativa) Tinta else Slate, FontWeight.SemiBold), textAlign = TextAlign.Center)
        if (detalhe != null) Text(detalhe, style = body(13, if (marcada) Navy else Slate), textAlign = TextAlign.Center)
    }
}

/** Recado importante, com o ícone de alerta. */
@Composable
fun Recado(texto: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().background(AvisoFundo, FormaPixel).padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icone(IC_ALERTA, DarkOrange, 28.dp)
        Text(texto, style = body(15), modifier = Modifier.weight(1f))
    }
}

/** Cabeçalho escuro das telas de dentro do mapa: voltar, nome e SOS. */
@Composable
fun CabecalhoEscuro(titulo: String, voltar: () -> Unit, sos: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Color(0xFF121A29)).padding(end = 16.dp, top = 5.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BotaoVoltar(voltar, Cream)
        Text(titulo, style = pixel(25, Cream), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        BotaoSos(sos)
    }
}

/** Número grande com a legenda embaixo ("168 km / com tanque cheio"). */
@Composable
fun Dado(valor: String, legenda: String, modifier: Modifier = Modifier, cor: Color = Tinta, tamanho: Int = 23, corLegenda: Color = Slate) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(valor, style = pixel(tamanho, cor), maxLines = 1)
        Text(legenda, style = body(13, corLegenda), maxLines = 2)
    }
}

/** Os quadradinhos do passaporte: um por município, dourado quando já foi. */
@Composable
fun Quadradinhos(feitos: Int, total: Int, porLinha: Int = 8, lado: Dp = 6.dp, vazio: Color = Color(0xFF3A5570)) {
    Canvas(Modifier.size((lado + 2.dp) * porLinha - 2.dp, (lado + 2.dp) * ((total + porLinha - 1) / porLinha) - 2.dp)) {
        val l = lado.toPx().roundToInt().toFloat()
        val passo = (lado + 2.dp).toPx()
        for (i in 0 until total) drawRect(if (i < feitos) Color(0xFFFFD15C) else vazio, Offset(((i % porLinha) * passo).roundToInt().toFloat(), ((i / porLinha) * passo).roundToInt().toFloat()), Size(l, l))
    }
}

/** Risco pontilhado embaixo das linhas da prancheta. */
fun Modifier.pontilhado(cor: Color): Modifier = drawBehind {
    val p = 2.dp.toPx().roundToInt().toFloat()
    var x = 0f
    while (x < size.width) { drawRect(cor, Offset(x, size.height - p), Size(p, p)); x += 2 * p }
}

private val PRENDEDOR = listOf(
    "............kkkkkkkk............", "...........kSSSSSSSSk...........", "..........kSSkkkkkkSsk..........", "..........kSk......ksk..........",
    "..........kSk......ksk..........", ".kkkkkkkkkkSSkkkkkkSskkkkkkkkkk.", "kSSSSSSSSSSSSSSSSSSSSSSSSSSSSSSk", "kSwwwwwwwwwwwwwwwwwwwwwwwwwwwwsk",
    "kSssssssssssssssssssssssssssssmk", "kSssssssssssssssssssssssssssssmk", "kSssssssssssssssssssssssssssssmk", "kmmmmmmmmmmmmmmmmmmmmmmmmmmmmmmk",
    ".kkkkkkkkkkkkkkkkkkkkkkkkkkkkkk.",
)
private val CORES_PRENDEDOR = mapOf('k' to Color(0xFF141A28), 'S' to Color(0xFFE3E8EE), 'w' to Color.White, 's' to Color(0xFFA9B4C2), 'm' to Color(0xFF6F7A8C))

/** O prendedor de metal da prancheta. */
@Composable
fun Prendedor(modifier: Modifier = Modifier) = Box(modifier) { PixelSprite(PRENDEDOR, 2.dp, extra = CORES_PRENDEDOR) }

/** Põe o conteúdo com o meio em [x] e o topo em [y] (pixels), sem deixar sair da largura [largura]. */
fun Modifier.centroEm(x: Int, y: Int, largura: Int, margem: Int = 4): Modifier = layout { m, c ->
    val p = m.measure(c.copy(minWidth = 0, minHeight = 0))
    layout(p.width, p.height) { p.place((x - p.width / 2).coerceIn(margem, (largura - p.width - margem).coerceAtLeast(margem)), y) }
}

/** Largura de uma coluna de texto: cresce junto com a letra do app e com a letra do próprio celular. */
@Composable
fun larguraDeTexto(dp: Int): Dp = (dp * Tema.escala * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp

/** Sobe a peça por cima da que está acima dela, sem deixar buraco embaixo. */
fun Modifier.subir(quanto: Dp): Modifier = layout { m, c ->
    val s = quanto.roundToPx()
    val p = m.measure(c)
    layout(p.width, (p.height - s).coerceAtLeast(0)) { p.place(0, -s) }
}

/** Quantos pixels da tela cada ponto do desenho ocupa, para caberem pelo menos [pontos] na largura. */
fun escalaDaCena(larguraPx: Int, pontos: Int = Cena.MIOLO): Int = (larguraPx / pontos).coerceAtLeast(1)
