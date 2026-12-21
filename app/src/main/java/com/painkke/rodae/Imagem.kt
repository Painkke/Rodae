package com.painkke.rodae

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface

/**
 * Abre a foto já na posição certa (fotos da câmera vêm "deitadas" com a rotação anotada no EXIF)
 * e com no máximo [maxLado] pixels no lado maior.
 */
fun carregarBitmap(context: Context, uri: Uri, maxLado: Int): Bitmap? {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    var amostra = 1
    while (opts.outWidth / (amostra * 2) >= maxLado || opts.outHeight / (amostra * 2) >= maxLado) amostra *= 2
    var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = amostra })
        ?: return null

    val graus = try {
        when (ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
    } catch (e: Exception) {
        0f
    }
    if (graus != 0f) {
        bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(graus) }, true)
    }
    val maior = maxOf(bmp.width, bmp.height)
    if (maior > maxLado) {
        val f = maxLado.toFloat() / maior
        bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt().coerceAtLeast(1), (bmp.height * f).toInt().coerceAtLeast(1), true)
    }
    return bmp
}

/** Reduz aos poucos (metade por vez) para não perder cor nas reduções grandes. */
fun reduzir(bmp: Bitmap, largura: Int, altura: Int): Bitmap {
    var atual = bmp
    while (atual.width / 2 >= largura * 2 && atual.height / 2 >= altura * 2) {
        atual = Bitmap.createScaledBitmap(atual, atual.width / 2, atual.height / 2, true)
    }
    return Bitmap.createScaledBitmap(atual, largura, altura, true)
}

/** Reduz o recorte para no máximo 44 × 32 e converte em pixel art. */
fun pixelizarBitmap(recorte: Bitmap): SpriteMoto? {
    var tw = 44
    var th = (recorte.height * tw / recorte.width).coerceAtLeast(8)
    if (th > 32) {
        th = 32
        tw = (recorte.width * th / recorte.height).coerceAtLeast(8)
    }
    val pequeno = reduzir(recorte, tw, th)
    val px = IntArray(tw * th)
    pequeno.getPixels(px, 0, tw, 0, 0, tw, th)
    return pixelizar(px, tw, th).takeIf { it.rows.isNotEmpty() }
}

/**
 * Transforma a foto da moto em pixel art. [caixa] é a área da moto (ymin, xmin, ymax, xmax de 0 a 1000)
 * vinda da IA; sem ela, usa o centro da foto.
 */
fun motoDaFoto(context: Context, uri: Uri, caixa: List<Int>?): SpriteMoto? {
    val bmp = carregarBitmap(context, uri, 1600) ?: return null
    val w = bmp.width
    val h = bmp.height
    val (y0, x0, y1, x1) = if (caixa != null && caixa.size == 4 && caixa[2] > caixa[0] && caixa[3] > caixa[1]) {
        val m = 25 // folga de 2,5%
        listOf(
            ((caixa[0] - m).coerceAtLeast(0) * h / 1000),
            ((caixa[1] - m).coerceAtLeast(0) * w / 1000),
            ((caixa[2] + m).coerceAtMost(1000) * h / 1000),
            ((caixa[3] + m).coerceAtMost(1000) * w / 1000),
        )
    } else {
        listOf(h / 10, w / 10, h * 9 / 10, w * 9 / 10)
    }
    val cw = (x1 - x0).coerceAtLeast(1).coerceAtMost(w - x0)
    val ch = (y1 - y0).coerceAtLeast(1).coerceAtMost(h - y0)
    return pixelizarBitmap(Bitmap.createBitmap(bmp, x0, y0, cw, ch))
}

/**
 * O desenho que a IA devolve vem com bastante fundo liso em volta:
 * corta essa sobra (pela cor dos cantos) antes de converter.
 */
fun motoDoDesenho(desenho: Bitmap): SpriteMoto? {
    val w = desenho.width
    val h = desenho.height
    val cantos = listOf(desenho.getPixel(0, 0), desenho.getPixel(w - 1, 0), desenho.getPixel(0, h - 1), desenho.getPixel(w - 1, h - 1))
        .map { it and 0xFFFFFF }
    var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
    val passo = maxOf(1, minOf(w, h) / 256)
    for (y in 0 until h step passo) for (x in 0 until w step passo) {
        val c = desenho.getPixel(x, y) and 0xFFFFFF
        if (cantos.all { distCor(c, it) > 35 }) {
            if (x < x0) x0 = x; if (x > x1) x1 = x
            if (y < y0) y0 = y; if (y > y1) y1 = y
        }
    }
    if (x1 <= x0 || y1 <= y0) return null
    val m = maxOf(2, (x1 - x0) / 30)
    x0 = (x0 - m).coerceAtLeast(0); y0 = (y0 - m).coerceAtLeast(0)
    x1 = (x1 + m).coerceAtMost(w - 1); y1 = (y1 + m).coerceAtMost(h - 1)
    return pixelizarBitmap(Bitmap.createBitmap(desenho, x0, y0, x1 - x0 + 1, y1 - y0 + 1))
}
