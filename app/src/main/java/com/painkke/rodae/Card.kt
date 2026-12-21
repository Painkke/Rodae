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
    internal const val W = 1080
    internal const val H = 1920
    internal val CREME = 0xFFFFF4DC.toInt()
    internal val AZUL = 0xFF1B2238.toInt()
    internal val LARANJA = 0xFFF2722B.toInt()
    internal val LARANJA_ESC = 0xFFC9521A.toInt()
    internal val AMARELO = 0xFFFFC94A.toInt()
    internal val CINZA = 0xFF4A5468.toInt()

    /** Letra pixel, só para a marca RODAÊ no topo dos cards. */
    private var marcaTf: Typeface? = null
    /** Barlow, para o texto comum dos cards. */
    private var corpoTf: Typeface? = null

    /** Barlow Condensed Bold: títulos e números dos cards. Também carrega as outras letras. */
    internal fun fonte(context: Context): Typeface {
        if (marcaTf == null) marcaTf = ResourcesCompat.getFont(context, R.font.pixelify_sans)
        if (corpoTf == null) corpoTf = ResourcesCompat.getFont(context, R.font.barlow_medium)
        return ResourcesCompat.getFont(context, R.font.barlow_condensed_bold) ?: Typeface.DEFAULT_BOLD
    }

    internal fun pincel(cor: Int, tamanho: Float, tipo: Typeface? = null) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = cor
        textSize = tamanho
        (tipo ?: corpoTf)?.let { typeface = it }
    }

    /** Quebra o texto em linhas que caibam em [largura]. */
    internal fun linhas(texto: String, p: Paint, largura: Float): List<String> {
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
    internal fun sprite(c: Canvas, rows: List<String>, x: Float, y: Float, px: Float, extra: Map<Char, Int> = emptyMap()) {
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
    internal fun caixa(c: Canvas, r: RectF, fundo: Int) {
        c.drawRect(r.left + 14, r.top + 14, r.right + 14, r.bottom + 14, pincel(AZUL, 0f))
        c.drawRect(r, pincel(fundo, 0f))
        val borda = pincel(AZUL, 0f).apply { style = Paint.Style.STROKE; strokeWidth = 10f }
        c.drawRect(r, borda)
    }

    internal fun topo(c: Canvas, f: Typeface, subtitulo: String) {
        c.drawRect(0f, 0f, W.toFloat(), 230f, pincel(AZUL, 0f))
        c.drawText("RODAÊ", 70f, 140f, pincel(CREME, 110f, marcaTf ?: f))
        c.drawText(subtitulo.uppercase(), 74f, 200f, pincel(AMARELO, 44f, f).apply { letterSpacing = 0.06f })
    }

    internal fun rodape(c: Canvas, f: Typeface) {
        val p = pincel(CINZA, 34f).apply { textAlign = Paint.Align.CENTER }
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
        val box = RectF(70f, 380f, W - 84f, 1200f)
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

        // Números: distância grande, tempo e média menores embaixo
        val rotulo = pincel(CINZA, 36f)
        val media = if (v.horas > 0) v.km / v.horas else 0.0
        c.drawText("DISTÂNCIA", 70f, 1290f, rotulo)
        c.drawText("${fmt(v.km, 1)} km", 70f, 1420f, pincel(AZUL, 130f, f))
        c.drawText("TEMPO", 70f, 1510f, rotulo)
        c.drawText(duracaoTexto(v.horas), 70f, 1590f, pincel(AZUL, 64f, f))
        c.drawText("MÉDIA", 560f, 1510f, rotulo)
        c.drawText("${fmt(media, 0)} km/h", 560f, 1590f, pincel(AZUL, 64f, f))

        // Cidades
        if (cidades.isNotEmpty()) {
            val p = pincel(AZUL, 38f)
            var y = 1690f
            linhas("Passou por: " + cidades.joinToString(", ") { it.substringBefore("/") }, p, W - 420f).take(2).forEach {
                c.drawText(it, 70f, y, p); y += 52f
            }
        }

        // A moto, na cor escolhida
        desenharMoto(c, bitmapMoto(context, EstiloMoto.tipo, cor), W - 70f - 256f, 1620f, 256f)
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
        val res = medalhaRes(context, cq.id)
        if (res != 0) {
            val bmp = android.graphics.BitmapFactory.decodeResource(context.resources, res, android.graphics.BitmapFactory.Options().apply { inScaled = false })
            val lado = 672f
            c.drawBitmap(bmp, null, RectF((W - lado) / 2f, 534f, (W + lado) / 2f, 534f + lado), Paint().apply { isFilterBitmap = false })
        } else {
            sprite(c, medalha, (W - largura) / 2f, 540f, px)
        }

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

    /** Card da retrospectiva do ano: km grande, frase e uma grade de números. */
    fun retrospectiva(context: Context, r: Retrospectiva, cor: CorMoto): File {
        val bmp = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val f = fonte(context)
        c.drawColor(CREME)
        topo(c, f, "retrospectiva ${r.ano}")

        val box = RectF(70f, 300f, W - 84f, 820f)
        caixa(c, box, AZUL)
        c.drawText("EU RODEI", box.left + 60, box.top + 110, pincel(AMARELO, 52f, f))
        val kmTxt = "${fmt(r.km, 0)} km"
        var tam = 190f
        val pKm = pincel(CREME, tam, f)
        while (pKm.measureText(kmTxt) > box.width() - 120 && tam > 80) { tam -= 10; pKm.textSize = tam }
        c.drawText(kmTxt, box.left + 60, box.top + 320, pKm)
        val pf = pincel(CREME, 40f)
        var yf = box.top + 410
        linhas(fraseDoAno(r.km), pf, box.width() - 120).take(2).forEach { c.drawText(it, box.left + 60, yf, pf); yf += 52 }

        // Grade 2 x 3 de números
        val itens = buildList {
            add("VIAGENS" to "${r.viagens}")
            add("HORAS" to duracaoTexto(r.horas))
            add("MAIOR VIAGEM" to "${fmt(r.maiorViagemKm, 0)} km")
            add("CIDADES NOVAS" to "${r.cidadesNovas.size}")
            add("COMBUSTÍVEL" to "R$ ${fmt(r.gastoCombustivel, 0)}")
            add("CONQUISTAS" to "${r.conquistas}")
        }
        val rot = pincel(CINZA, 34f)
        val num = pincel(AZUL, 76f, f)
        itens.forEachIndexed { i, (t, v) ->
            val x = 70f + (i % 2) * 500f
            val y = 930f + (i / 2) * 190f
            c.drawText(t, x, y, rot)
            var ts = 76f
            num.textSize = ts
            while (num.measureText(v) > 440 && ts > 40) { ts -= 4; num.textSize = ts }
            c.drawText(v, x, y + 90, num)
        }
        r.melhorMes?.let { (mes, km) ->
            c.drawText("Mês mais rodado: ${MESES[mes - 1]} (${fmt(km, 0)} km)", 70f, 1540f, pincel(LARANJA_ESC, 42f, f))
        }
        if (r.cidadesNovas.isNotEmpty()) {
            val p = pincel(AZUL, 36f)
            var y = 1620f
            linhas(r.cidadesNovas.joinToString(", ") { it.substringBefore("/") }, p, W - 420f).take(2).forEach {
                c.drawText(it, 70f, y, p); y += 50f
            }
        }
        desenharMoto(c, bitmapMoto(context, EstiloMoto.tipo, cor), W - 70f - 256f, 1620f, 256f)
        rodape(c, f)
        return salvar(context, bmp, "retrospectiva-${r.ano}.png")
    }

    /** Abre o "compartilhar" do Android com a imagem (WhatsApp, Instagram, galeria...). */
    /** Abre a janela "Postar" (Instagram, WhatsApp, Facebook, galeria ou outros apps). */
    fun compartilhar(context: Context, arquivo: File, texto: String, tipo: String = "image/png") {
        Postar.pendente = PedidoPostar(arquivo, texto, tipo)
    }
}
