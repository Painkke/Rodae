package com.painkke.rodae

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import java.io.File

/**
 * A imagem do plano para mandar à família: o mapa emoldurado, a hora de sair e de chegar e as paradas.
 * Tem 1080 pixels de largura e a altura que a viagem pedir.
 */
object CartaoFamilia {
    private const val W = 1080
    /** Um ponto do mapa em pixel vale 5 pixels da imagem. */
    private const val PT = 5
    private const val MAPA_W = 198
    private const val MARGEM = 25f
    private const val MOLDURA = 20f
    private const val LINHA = 126f
    private const val MAX_LINHAS = 7

    private const val PAREDE = 0xFF2B3B57.toInt()
    private const val RIPA = 0xFF1F2D45.toInt()
    private const val PRETO = 0xFF141A28.toInt()
    private const val MADEIRA = 0xFF8A5A34.toInt()
    private const val PAPEL = 0xFFFFF4DC.toInt()
    private const val CREME = 0xFFFFF6DF.toInt()
    private const val TINTA = 0xFF1B2636.toInt()
    private const val CINZA = 0xFF4C5A6B.toInt()
    private const val AMARELO = 0xFFFFC94A.toInt()
    private const val LARANJA = 0xFFF2722B.toInt()
    private const val LARANJA_ESC = 0xFFA63F0E.toInt()
    private const val PONTINHO = 0xFFD6C8A4.toInt()

    private class Letras(context: Context) {
        private fun ler(context: Context, id: Int): Typeface = ResourcesCompat.getFont(context, id) ?: Typeface.DEFAULT_BOLD
        val marca = ler(context, R.font.pixelify_sans)
        val grande = ler(context, R.font.barlow_condensed_bold)
        val forte = ler(context, R.font.barlow_bold)
        val media = ler(context, R.font.barlow_semibold)
        val comum = ler(context, R.font.barlow_medium)
    }

    private fun tinta(cor: Int) = Paint().apply { color = cor }

    private fun letra(tipo: Typeface, tam: Float, cor: Int, lado: Paint.Align = Paint.Align.LEFT) =
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = tipo; textSize = tam; color = cor; textAlign = lado }

    /** Escreve em uma linha só: diminui a letra até [minimo] e, se ainda não couber, corta com reticências. */
    private fun escrever(c: Canvas, texto: String, x: Float, y: Float, p: Paint, largura: Float, minimo: Float) {
        while (p.measureText(texto) > largura && p.textSize > minimo) p.textSize -= 1f
        var t = texto
        while (p.measureText(t) > largura && t.length > 4) t = t.trimEnd('…').dropLast(1).trimEnd() + "…"
        c.drawText(t, x, y, p)
    }

    /** Um desenho feito de letras, com pontos de [px] pixels. */
    private fun desenho(c: Canvas, linhas: List<String>, x: Float, y: Float, px: Int, cor: (Char) -> Int?) {
        val p = Paint()
        linhas.forEachIndexed { j, l ->
            l.forEachIndexed { i, ch -> cor(ch)?.let { p.color = it; c.drawRect(x + i * px, y + j * px, x + (i + 1) * px, y + (j + 1) * px, p) } }
        }
    }

    private fun icone(c: Canvas, ic: List<String>, x: Float, y: Float, cor: Int) {
        val n = ic.maxOf { it.length }
        desenho(c, ic, x + (80 - n * 5) / 2, y + (80 - ic.size * 5) / 2, 5) { if (it == '.') null else cor }
    }

    private fun pontinhos(c: Canvas, x0: Float, x1: Float, y: Float) {
        val p = tinta(PONTINHO)
        var x = x0
        while (x < x1) { c.drawRect(x, y, x + 5, y + 5, p); x += 10 }
    }

    /** Moldura de madeira com contorno escuro. */
    private fun moldura(c: Canvas, topo: Float, alto: Float) {
        c.drawRect(MARGEM - 5, topo - 5, W - MARGEM + 5, topo + alto + 5, tinta(PRETO))
        c.drawRect(MARGEM, topo, W - MARGEM, topo + alto, tinta(MADEIRA))
    }

    /** O mapa com a rota, os alfinetes e os nomes. */
    private fun mapa(context: Context, c: Canvas, p: PlanoCompleto, topo: Float, alt: Int, f: Letras) {
        val pontos = p.dados.trajeto.pontos
        val dados = MapaAp.dados(context)
        val doApp = dados.cobre(pontos)
        val v = if (doApp) Vista.enquadrar(pontos, MAPA_W, alt, 24, 20, 24, 18) else Vista.enquadrar(pontos, MAPA_W, alt, 24, 20, 24, 18, escMin = 0.5)
        val m = desenharMapaDoPlano(if (doApp) desenharMapa(dados, v, nevoa = 0f).also { riscarVias(it) } else mapaDePapel(dados, v), p, doApp, alfinetes = p.roteiro.abastecidas <= 5)
        val bmp = Bitmap.createBitmap(m.desenho.px, v.w, v.h, Bitmap.Config.ARGB_8888)
        val x0 = MARGEM + MOLDURA
        c.drawBitmap(bmp, null, RectF(x0, topo, x0 + v.w * PT, topo + v.h * PT), Paint().apply { isFilterBitmap = false })

        val nome = letra(f.forte, 36f, CREME)
        val menor = letra(f.media, 32f, CREME)
        val nomes = nomesNoMapa(p)
        val pedidos = nomes.map { n ->
            val larg = maxOf(nome.measureText(n.nome), n.detalhe?.let { menor.measureText(it) } ?: 0f)
            PedidoEtiqueta(n.nome + n.detalhe, v.x(n.ponto), v.y(n.ponto) - 5, ((larg + 40) / PT).toInt() + 1, if (n.detalhe == null) 12 else 20, n.longe)
        }
        val postas = colocarEtiquetas(pedidos, v.w, v.h, m.figuras, m.rota)
        nomes.forEach { n ->
            val q = postas[n.nome + n.detalhe] ?: return@forEach
            val x = x0 + q.x * PT
            val y = topo + q.y * PT
            val w = q.w * PT.toFloat()
            val h = q.h * PT.toFloat()
            val fundo = tinta(if (n.terra) 0xFF6B3D1E.toInt() else 0xFF15202E.toInt())
            c.drawRect(x + PT, y, x + w - PT, y + h, fundo)
            c.drawRect(x, y + PT, x + w, y + h - PT, fundo)
            c.drawText(n.nome, x + 20, y + 43, nome)
            n.detalhe?.let { c.drawText(it, x + 20, y + 82, menor) }
        }
    }

    fun imagem(context: Context, p: PlanoCompleto, cor: CorMoto): Bitmap {
        val f = Letras(context)
        val r = p.roteiro
        val saida = r.paradas.first().hora
        val variosDias = r.dias.size > 1
        val todas = linhasParaFamilia(p)
        val linhas = resumir(todas, if (variosDias) MAX_LINHAS + 3 else MAX_LINHAS)
        val aMenos = todas.size - linhas.size
        val dias = linhas.groupBy { it.dia }

        val pts = p.dados.trajeto.pontos
        val emPe = pts.maxOf { it.lat } - pts.minOf { it.lat } > (pts.maxOf { it.lon } - pts.minOf { it.lon }) * 1.1
        val altMapa = if (emPe) 160 else 122
        val topoMapa = 245f
        val altQuadro = altMapa * PT + 2 * MOLDURA
        val topoPapel = topoMapa + altQuadro + 32
        val altHoras = if (variosDias) 250f else 212f
        val altPapel = altHoras + linhas.size * LINHA + (if (variosDias) dias.size * 66f else 0f) + (if (aMenos > 0) 66f else 0f) + 14f
        val total = topoPapel + altPapel + 2 * MOLDURA + 96

        val bmp = Bitmap.createBitmap(W, total.toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(PAREDE)
        val ripa = tinta(RIPA)
        var rx = 85f
        while (rx < W) { c.drawRect(rx, 0f, rx + 5, total, ripa); rx += 90 }

        // Alto: a marca, o dia e para onde vai
        val capacete = BitmapFactory.decodeResource(context.resources, R.drawable.marca_capacete, BitmapFactory.Options().apply { inScaled = false })
        c.drawBitmap(capacete, null, RectF(45f, 28f, 115f, 98f), Paint().apply { isFilterBitmap = true })
        c.drawText("RODAÊ", 132f, 84f, letra(f.marca, 60f, CREME))
        c.drawText(diaPorExtenso(saida), W - 45f, 80f, letra(f.media, 38f, AMARELO, Paint.Align.RIGHT))
        escrever(c, tituloParaFamilia(p), 45f, 212f, letra(f.grande, 110f, CREME), W - 90f, 62f)

        moldura(c, topoMapa, altQuadro)
        mapa(context, c, p, topoMapa + MOLDURA, altMapa, f)

        moldura(c, topoPapel, altPapel + 2 * MOLDURA)
        val esq = MARGEM + MOLDURA + 35
        val dir = W - esq
        c.drawRect(MARGEM + MOLDURA, topoPapel + MOLDURA, W - MARGEM - MOLDURA, topoPapel + MOLDURA + altPapel, tinta(PAPEL))

        // A hora de sair e a de chegar, com a motinho no meio
        var y = topoPapel + MOLDURA
        c.drawText("Saio às", esq, y + 62, letra(f.media, 40f, CINZA))
        c.drawText("Chego lá pelas", dir, y + 62, letra(f.media, 40f, CINZA, Paint.Align.RIGHT))
        val hora = letra(f.grande, 124f, TINTA)
        c.drawText(fmtHora(saida), esq, y + 172, hora)
        c.drawText(fmtHora(r.chegada), dir, y + 172, letra(f.grande, 124f, LARANJA_ESC, Paint.Align.RIGHT))
        if (variosDias) {
            c.drawText(diaDaSemana(saida), esq, y + 222, letra(f.media, 36f, CINZA))
            c.drawText(diaDaSemana(r.chegada), dir, y + 222, letra(f.media, 36f, CINZA, Paint.Align.RIGHT))
        }
        val e0 = esq + hora.measureText("00:00") + 40
        val e1 = dir - hora.measureText("00:00") - 40
        val cores = CORES_MAPA + mapOf('o' to cor.principal.toInt(), 'O' to cor.sombra.toInt())
        desenho(c, MOTO_MAPA, ((e0 + e1) / 2 - MOTO_MAPA[0].length * 3.5f).toInt().toFloat(), y + 22, 7) { cores[it] }
        val faixa = tinta(LARANJA)
        var x = e0
        while (x < e1) { c.drawRect(x, y + 132, minOf(x + 30, e1), y + 146, faixa); x += 50 }
        c.drawText("${fmtInt(r.kmTotal.toInt())} km", (e0 + e1) / 2, y + 190, letra(f.media, 38f, CINZA, Paint.Align.CENTER))
        y += altHoras

        // As paradas
        dias.forEach { (dia, doDia) ->
            if (variosDias) {
                pontinhos(c, esq, dir, y)
                c.drawText("Dia $dia, ${diaDaSemana(doDia.first().hora)}", esq, y + 52, letra(f.grande, 46f, LARANJA_ESC))
                y += 66
            }
            doDia.forEach { l ->
                pontinhos(c, esq, dir, y)
                icone(c, l.icone, esq, y + 24, if (l.forte) LARANJA_ESC else CINZA)
                c.drawText(fmtHora(l.hora), esq + 108, y + 87, letra(f.grande, 68f, TINTA))
                val tx = esq + 280
                escrever(c, l.titulo, tx, y + 59, letra(f.forte, 45f, TINTA), dir - tx, 36f)
                escrever(c, l.detalhe, tx, y + 104, letra(f.comum, 37f, CINZA), dir - tx, 32f)
                y += LINHA
            }
        }
        if (aMenos > 0) {
            pontinhos(c, esq, dir, y)
            c.drawText("e mais ${plural(aMenos.toLong(), "parada rápida", "paradas rápidas")} no caminho", W / 2f, y + 50, letra(f.media, 36f, CINZA, Paint.Align.CENTER))
        }
        c.drawText("Os horários são uma previsão.", W / 2f, total - 36, letra(f.media, 38f, 0xFFC9D4E2.toInt(), Paint.Align.CENTER))
        return bmp
    }

    /** Guarda a imagem onde os outros apps podem ler. Sempre no mesmo arquivo: não junta lixo. */
    fun salvar(context: Context, bmp: Bitmap): File {
        val dir = File(context.cacheDir, "cards").apply { mkdirs() }
        return File(dir, "plano-para-a-familia.png").also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
}
