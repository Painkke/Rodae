package com.painkke.rodae

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos

/**
 * Cards (imagens 1080 × 1920, tamanho de story) para compartilhar viagem e conquista.
 * A rota é desenhada estilizada, sem o mapa de fundo: fica limpa e não depende de internet.
 */
object Card {
    private const val W = 1080
    private const val H = 1920
    private val CREME = 0xFFFFF4DC.toInt()
    private val AZUL = 0xFF1B2238.toInt()
    private val LARANJA = 0xFFF2722B.toInt()
    private val LARANJA_ESC = 0xFFC9521A.toInt()
    private val AMARELO = 0xFFFFC94A.toInt()
    private val CINZA = 0xFF4A5468.toInt()

    private fun fonte(context: Context): Typeface =
        ResourcesCompat.getFont(context, R.font.pixelify_sans) ?: Typeface.MONOSPACE

    private fun pincel(cor: Int, tamanho: Float, tipo: Typeface? = null) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cor
        textSize = tamanho
        if (tipo != null) typeface = tipo
    }

    /** Quebra o texto em linhas que caibam em [largura]. */
    private fun linhas(texto: String, p: Paint, largura: Float): List<String> {
        val out = mutableListOf<String>()
        var atual = ""
        texto.split(" ").forEach { palavra ->
            val teste = if (atual.isEmpty()) palavra else "$atual $palavra"
            if (p.measureText(teste) <= largura) atual = teste else { if (atual.isNotEmpty()) out += atual; atual = palavra }
        }
        if (atual.isNotEmpty()) out += atual
        return out
    }

    /** Desenha um sprite de letras (mesma paleta do app) com o canto superior esquerdo em (x, y). */
    private fun sprite(c: Canvas, rows: List<String>, x: Float, y: Float, px: Float, extra: Map<Char, Int> = emptyMap()) {
        val p = Paint()
        rows.forEachIndexed { j, row ->
            row.forEachIndexed { i, ch ->
                if (ch == '.') return@forEachIndexed
                p.color = extra[ch] ?: PALETTE[ch]?.toArgb() ?: AZUL
                c.drawRect(x + i * px, y + j * px, x + (i + 1) * px + 0.5f, y + (j + 1) * px + 0.5f, p)
            }
        }
    }

    /** Caixa com borda grossa e sombra deslocada, estilo pixel. */
    private fun caixa(c: Canvas, r: RectF, fundo: Int) {
        c.drawRect(r.left + 14, r.top + 14, r.right + 14, r.bottom + 14, pincel(AZUL, 0f))
        c.drawRect(r, pincel(fundo, 0f))
        val borda = pincel(AZUL, 0f).apply { style = Paint.Style.STROKE; strokeWidth = 10f }
        c.drawRect(r, borda)
    }

    private fun topo(c: Canvas, f: Typeface, subtitulo: String) {
        c.drawRect(0f, 0f, W.toFloat(), 230f, pincel(AZUL, 0f))
        c.drawText("RODAÊ", 70f, 140f, pincel(CREME, 110f, f))
        c.drawText(subtitulo, 74f, 200f, pincel(AMARELO, 40f, f))
    }

    private fun rodape(c: Canvas, f: Typeface) {
        val p = pincel(CINZA, 34f, f).apply { textAlign = Paint.Align.CENTER }
        c.drawText("feito com o Rodaê · app de quem roda de moto", W / 2f, H - 60f, p)
    }

    private fun salvar(context: Context, bmp: Bitmap, nome: String): File {
        val dir = File(context.cacheDir, "cards").apply { mkdirs() }
        val f = File(dir, nome)
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    fun viagem(context: Context, v: Viagem, pontos: List<Ponto>, cor: CorMoto, cidades: List<String>): File {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val f = fonte(context)
        c.drawColor(CREME)
        topo(c, f, "diário de estrada")

        val data = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(v.inicio))
        c.drawText("VIAGEM DE $data", 70f, 330f, pincel(LARANJA_ESC, 46f, f))

        // Rota estilizada
        val box = RectF(70f, 380f, W - 84f, 1260f)
        caixa(c, box, AZUL)
        if (pontos.size >= 2) {
            val latMed = pontos.map { it.lat }.average()
            val k = cos(Math.toRadians(latMed))
            val xs = pontos.map { it.lon * k }
            val ys = pontos.map { it.lat }
            val minX = xs.min(); val maxX = xs.max(); val minY = ys.min(); val maxY = ys.max()
            val margem = 80f
            val larg = box.width() - 2 * margem
            val alt = box.height() - 2 * margem
            val esc = minOf(larg / (maxX - minX).coerceAtLeast(1e-6), alt / (maxY - minY).coerceAtLeast(1e-6)).toFloat()
            val ox = box.left + margem + (larg - ((maxX - minX) * esc).toFloat()) / 2
            val oy = box.top + margem + (alt - ((maxY - minY) * esc).toFloat()) / 2
            fun px(i: Int) = ox + ((xs[i] - minX) * esc).toFloat()
            fun py(i: Int) = oy + ((maxY - ys[i]) * esc).toFloat()
            val caminho = Path().apply {
                moveTo(px(0), py(0))
                for (i in 1 until pontos.size) lineTo(px(i), py(i))
            }
            val traco = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            }
            c.drawPath(caminho, traco.apply { color = 0x55F2722B; strokeWidth = 34f })
            c.drawPath(caminho, traco.apply { color = LARANJA; strokeWidth = 14f })
            c.drawCircle(px(0), py(0), 26f, pincel(0xFF2E9E6A.toInt(), 0f))
            c.drawCircle(px(pontos.lastIndex), py(pontos.lastIndex), 26f, pincel(0xFFC0392B.toInt(), 0f))
        } else {
            c.drawText("(percurso não salvo)", box.left + 60, box.centerY(), pincel(CREME, 40f, f))
        }

        // Números
        val y0 = 1400f
        val rotulo = pincel(CINZA, 36f)
        val valor = pincel(AZUL, 84f, f)
        val media = if (v.horas > 0) v.km / v.horas else 0.0
        listOf(
            "DISTÂNCIA" to "${fmt(v.km, 1)} km",
            "TEMPO" to duracaoTexto(v.horas),
            "MÉDIA" to "${fmt(media, 0)} km/h",
        ).forEachIndexed { i, (r, t) ->
            val x = 70f + i * 330f
            c.drawText(r, x, y0, rotulo)
            c.drawText(t, x, y0 + 90f, if (t.length > 8) pincel(AZUL, 66f, f) else valor)
        }

        // Cidades
        if (cidades.isNotEmpty()) {
            val p = pincel(AZUL, 40f)
            var y = 1590f
            linhas("Passou por: " + cidades.joinToString(", ") { it.substringBefore("/") }, p, W - 420f).take(3).forEach {
                c.drawText(it, 70f, y, p); y += 54f
            }
        }

        // A moto, na cor escolhida
        sprite(c, MOTO, W - 70f - 24 * 11f, 1560f, 11f, mapOf('o' to cor.principal.toInt(), 'O' to cor.sombra.toInt()))
        rodape(c, f)
        return salvar(context, bmp, "viagem-${v.id}.png")
    }

    fun conquista(context: Context, cq: Conquista, quando: Long?): File {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val f = fonte(context)
        c.drawColor(CREME)
        topo(c, f, "conquista")
        val centro = pincel(LARANJA_ESC, 54f, f).apply { textAlign = Paint.Align.CENTER }
        c.drawText(if (cq.aviso) "CONQUISTA... VERGONHOSA" else "CONQUISTA DESBLOQUEADA", W / 2f, 400f, centro)

        val px = 34f
        val largura = MEDALHA[0].length * px
        val medalha = if (cq.aviso) MEDALHA.map { it.replace('p', 'o').replace('P', 'O') } else MEDALHA
        caixa(c, RectF(140f, 470f, W - 154f, 1270f), 0xFFFFFFFF.toInt())
        sprite(c, medalha, (W - largura) / 2f, 540f, px)

        val nome = pincel(AZUL, 96f, f).apply { textAlign = Paint.Align.CENTER }
        var y = 1420f
        linhas(cq.nome, nome, W - 140f).forEach { c.drawText(it, W / 2f, y, nome); y += 110f }
        val desc = pincel(CINZA, 46f).apply { textAlign = Paint.Align.CENTER }
        linhas(cq.descricao, desc, W - 200f).forEach { c.drawText(it, W / 2f, y, desc); y += 62f }
        quando?.let {
            val d = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(it))
            c.drawText("em $d", W / 2f, y + 40f, pincel(LARANJA_ESC, 42f, f).apply { textAlign = Paint.Align.CENTER })
        }
        rodape(c, f)
        return salvar(context, bmp, "conquista-${cq.id}.png")
    }

    /** Abre o "compartilhar" do Android com a imagem (WhatsApp, Instagram, galeria...). */
    fun compartilhar(context: Context, arquivo: File, texto: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fotos", arquivo)
        val i = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, texto)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try { context.startActivity(Intent.createChooser(i, "Compartilhar")) } catch (e: Exception) { }
    }
}
