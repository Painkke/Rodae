package com.painkke.rodae

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import kotlin.math.abs

/** Tipos de moto com desenho próprio (artes feitas no SpriteCook, todas laranja de origem). */
enum class TipoMoto(val id: String, val nome: String, val exemplos: String, val res: Int) {
    STREET("street", "Street", "Pop, CG, Factor, Fazer", R.drawable.moto_street),
    SCOOTER("scooter", "Scooter", "Biz, PCX, NMax, Burgman", R.drawable.moto_scooter),
    TRAIL("trail", "Trail", "Bros, XRE, Lander, Crosser", R.drawable.moto_trail),
    BIGTRAIL("bigtrail", "Big trail", "GS, Tiger, Africa Twin", R.drawable.moto_bigtrail),
    ESPORTIVA("esportiva", "Carenada", "CBR, R3, Ninja, Hornet", R.drawable.moto_esportiva),
    CUSTOM("custom", "Custom", "Shadow, Harley, Boulevard", R.drawable.moto_custom),
}

fun tipoMoto(id: String?): TipoMoto = TipoMoto.values().firstOrNull { it.id == id } ?: TipoMoto.STREET

/** Onde fica cada peça da revisão no desenho de cada moto (pixels da arte de 128 x 96). */
fun pontosDaRevisao(t: TipoMoto): Map<String, Pair<Int, Int>> {
    fun p(oleo: Pair<Int, Int>, corrente: Pair<Int, Int>, relacao: Pair<Int, Int>, freio: Pair<Int, Int>, pneus: Pair<Int, Int>, vela: Pair<Int, Int>, filtro: Pair<Int, Int>) =
        mapOf("oleo" to oleo, "corrente" to corrente, "relacao" to relacao, "freio" to freio, "pneus" to pneus, "vela" to vela, "filtro" to filtro)
    return when (t) {
        TipoMoto.STREET -> p(61 to 69, 38 to 72, 17 to 70, 103 to 73, 120 to 60, 70 to 46, 45 to 45)
        TipoMoto.SCOOTER -> p(52 to 81, 37 to 76, 20 to 83, 109 to 81, 122 to 67, 65 to 71, 28 to 59)
        TipoMoto.TRAIL -> p(57 to 67, 38 to 71, 20 to 75, 106 to 75, 123 to 64, 63 to 51, 46 to 45)
        TipoMoto.BIGTRAIL -> p(58 to 72, 40 to 75, 23 to 83, 106 to 79, 122 to 68, 73 to 61, 46 to 57)
        TipoMoto.ESPORTIVA -> p(56 to 65, 37 to 69, 18 to 72, 104 to 75, 122 to 62, 71 to 55, 58 to 41)
        TipoMoto.CUSTOM -> p(62 to 73, 38 to 75, 18 to 75, 106 to 75, 122 to 62, 60 to 55, 42 to 59)
    }
}

/** Tipo escolhido (estado global, como o tema: a tela muda na hora). */
object EstiloMoto {
    var tipo by mutableStateOf(TipoMoto.STREET)
}

// ---------- Trocar a cor da moto ----------

private fun rgbParaHsv(c: Int): FloatArray {
    val r = ((c shr 16) and 0xFF) / 255f
    val g = ((c shr 8) and 0xFF) / 255f
    val b = (c and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val d = max - min
    var h = when {
        d == 0f -> 0f
        max == r -> 60f * (((g - b) / d) % 6f)
        max == g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }
    if (h < 0) h += 360f
    val s = if (max == 0f) 0f else d / max
    return floatArrayOf(h, s, max)
}

private fun hsvParaRgb(h0: Float, s: Float, v: Float, alfa: Int): Int {
    val h = ((h0 % 360f) + 360f) % 360f
    val c = v * s
    val x = c * (1 - abs((h / 60f) % 2 - 1))
    val m = v - c
    val (r, g, b) = when {
        h < 60 -> Triple(c, x, 0f)
        h < 120 -> Triple(x, c, 0f)
        h < 180 -> Triple(0f, c, x)
        h < 240 -> Triple(0f, x, c)
        h < 300 -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun k(t: Float) = ((t + m) * 255f + 0.5f).toInt().coerceIn(0, 255)
    return (alfa shl 24) or (k(r) shl 16) or (k(g) shl 8) or k(b)
}

private const val BASE_H = 21f   // laranja do desenho original
private const val BASE_S = 0.82f
private const val BASE_V = 0.95f

/** O pixel é da pintura laranja/vermelha da moto (e não contorno, pneu, cromado ou farol)? */
fun ehPintura(c: Int): Boolean {
    if ((c ushr 24) < 128) return false
    val (h, s, v) = rgbParaHsv(c).let { Triple(it[0], it[1], it[2]) }
    return s > 0.35f && v > 0.2f && (h <= 42f || h >= 330f)
}

/**
 * Repinta a moto: os tons laranja viram tons da cor [alvo], mantendo luz e sombra do desenho.
 */
fun recolorir(px: IntArray, alvo: Int): IntArray {
    val t = rgbParaHsv(alvo)
    if (abs(t[0] - BASE_H) < 3 && abs(t[1] - BASE_S) < 0.05f) return px.copyOf()
    return IntArray(px.size) { i ->
        val c = px[i]
        if (!ehPintura(c)) c else {
            val o = rgbParaHsv(c)
            val desvio = (if (o[0] >= 330f) o[0] - 360f else o[0]) - BASE_H
            val h = t[0] + desvio * 0.3f
            val s = (o[1] * t[1] / BASE_S).coerceIn(0f, 1f)
            val v = (o[2] * t[2] / BASE_V).coerceIn(0f, 1f)
            hsvParaRgb(h, s, v, c ushr 24)
        }
    }
}

private val cache = HashMap<String, Bitmap>()

/** Desenho da moto do [tipo] na [cor] (guardado para não refazer toda hora). */
fun bitmapMoto(context: Context, tipo: TipoMoto, cor: CorMoto): Bitmap = synchronized(cache) {
    cache.getOrPut("${tipo.id}-${cor.id}") {
        val original = BitmapFactory.decodeResource(context.resources, tipo.res, BitmapFactory.Options().apply { inScaled = false })
        val w = original.width
        val h = original.height
        val px = IntArray(w * h)
        original.getPixels(px, 0, w, 0, 0, w, h)
        val novo = recolorir(px, cor.principal.toInt())
        Bitmap.createBitmap(novo, w, h, Bitmap.Config.ARGB_8888)
    }
}

/** Desenha a moto num Canvas (cards e vídeo), sem borrar os pixels. Largura em px; altura proporcional. */
fun desenharMoto(c: Canvas, bmp: Bitmap, x: Float, y: Float, largura: Float, espelhar: Boolean = false) {
    val altura = largura * bmp.height / bmp.width
    val p = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    c.save()
    if (espelhar) c.scale(-1f, 1f, x + largura / 2, y + altura / 2)
    c.drawBitmap(bmp, null, RectF(x, y, x + largura, y + altura), p)
    c.restore()
}

/** A moto do app na tela, do tipo e cor escolhidos. */
@Composable
fun MotoImagem(cor: CorMoto, largura: Dp, tipo: TipoMoto = EstiloMoto.tipo) {
    val context = LocalContext.current
    val bmp = remember(tipo, cor) { bitmapMoto(context, tipo, cor).asImageBitmap() }
    Image(
        bmp, "Sua moto: ${tipo.nome}, ${cor.nome.lowercase()}",
        Modifier.width(largura).height(largura * 0.75f),
        contentScale = ContentScale.Fit,
        filterQuality = FilterQuality.None,
    )
}
