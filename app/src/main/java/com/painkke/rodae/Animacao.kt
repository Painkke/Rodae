package com.painkke.rodae

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.cos

/**
 * Vídeo da viagem estilo "Relive": a rota vai sendo desenhada, a motinho anda por ela,
 * os km sobem e as notas do diário aparecem quando a moto passa por elas.
 * Tudo feito no celular (MediaCodec), sem internet. MP4 vertical 720 × 1280, ~10 s.
 */
object Animacao {
    private const val VW = 720
    private const val VH = 1280
    private const val FPS = 30
    private const val INTRO = 18      // 0,6 s parado no início
    private const val DESENHO = 210   // 7 s desenhando
    private const val FINAL = 90      // 3 s com o resumo
    private const val TOTAL = INTRO + DESENHO + FINAL

    fun gerar(
        context: Context,
        v: Viagem,
        percurso: List<Ponto>,
        cor: CorMoto,
        cidades: List<String>,
        notas: List<Nota>,
        progresso: (Float) -> Unit,
    ): File {
        val pontos = amostrar(percurso, 1500)
        require(pontos.size >= 2) { "percurso vazio" }
        val saida = File(File(context.cacheDir, "cards").apply { mkdirs() }, "animacao-${v.id}.mp4")
        if (saida.exists()) saida.delete()

        val formato = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, VW, VH).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, 6_000_000)
            setInteger(MediaFormat.KEY_FRAME_RATE, FPS)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        codec.configure(formato, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = codec.createInputSurface()
        codec.start()
        val muxer = MediaMuxer(saida.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var faixa = -1
        var iniciou = false
        var escritos = 0L
        val info = MediaCodec.BufferInfo()

        fun drenar(fim: Boolean) {
            if (fim) codec.signalEndOfInputStream()
            var esperas = 0
            while (true) {
                val idx = codec.dequeueOutputBuffer(info, 10_000)
                when {
                    idx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!fim || ++esperas > 300) return
                    }
                    idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        faixa = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        iniciou = true
                    }
                    idx >= 0 -> {
                        val buf = codec.getOutputBuffer(idx)
                        if (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) info.size = 0
                        if (buf != null && info.size > 0 && iniciou) {
                            // A tela marca a hora real do desenho; aqui cada quadro ganha o tempo certo do vídeo.
                            info.presentationTimeUs = escritos * 1_000_000L / FPS
                            escritos++
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            muxer.writeSampleData(faixa, buf, info)
                        }
                        codec.releaseOutputBuffer(idx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                    }
                }
            }
        }

        try {
            val cena = Cena(context, v, pontos, cor, cidades, notas)
            for (q in 0 until TOTAL) {
                val c = surface.lockHardwareCanvas()
                try {
                    c.save()
                    c.scale(VW / Card.W.toFloat(), VH / Card.H.toFloat())
                    cena.desenhar(c, q)
                    c.restore()
                } finally {
                    surface.unlockCanvasAndPost(c)
                }
                drenar(false)
                if (q % 6 == 0) progresso(q / TOTAL.toFloat())
            }
            drenar(true)
        } finally {
            try { codec.stop() } catch (_: Exception) { }
            codec.release()
            surface.release()
            try { if (iniciou) muxer.stop() } catch (_: Exception) { }
            muxer.release()
        }
        progresso(1f)
        return saida
    }

    /** Desenha cada quadro. Coordenadas no tamanho dos cards (1080 × 1920); o vídeo é reduzido. */
    private class Cena(
        context: Context,
        val v: Viagem,
        val pontos: List<Ponto>,
        val cor: CorMoto,
        val cidades: List<String>,
        notas: List<Nota>,
    ) {
        val f = Card.fonte(context)
        val acumulado = kmAcumulado(pontos)
        val totalRota = acumulado.last().coerceAtLeast(1e-6)
        val box = RectF(70f, 330f, Card.W - 84f, 1290f)
        val xs: FloatArray
        val ys: FloatArray
        val data = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR")).format(Date(v.inicio))
        val marcas: List<Pair<Double, Nota>> = notas.mapNotNull { n ->
            val p = n.ponto ?: return@mapNotNull null
            val (km, dist) = posicaoNaRota(p, pontos, acumulado)
            if (dist < 3.0) km to n else null
        }.sortedBy { it.first }
        val rotaInteira = Path()
        val tracoFundo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
            color = 0xFF3B4256.toInt(); strokeWidth = 12f
        }
        val tracoBrilho = Paint(tracoFundo).apply { color = 0x55F2722B; strokeWidth = 36f }
        val traco = Paint(tracoFundo).apply { color = Card.LARANJA; strokeWidth = 14f }
        val rotulo = Card.pincel(Card.CINZA, 36f)
        val numGrande = Card.pincel(Card.AZUL, 130f, f)
        val numMedio = Card.pincel(Card.AZUL, 64f, f)
        val motoCores = mapOf('o' to cor.principal.toInt(), 'O' to cor.sombra.toInt())

        init {
            val latMed = pontos.map { it.lat }.average()
            val k = cos(Math.toRadians(latMed))
            val gx = pontos.map { it.lon * k }
            val gy = pontos.map { it.lat }
            val minX = gx.min(); val maxX = gx.max(); val minY = gy.min(); val maxY = gy.max()
            val margem = 110f
            val larg = box.width() - 2 * margem
            val alt = box.height() - 2 * margem
            val esc = minOf(larg / (maxX - minX).coerceAtLeast(1e-6), alt / (maxY - minY).coerceAtLeast(1e-6)).toFloat()
            val ox = box.left + margem + (larg - ((maxX - minX) * esc).toFloat()) / 2
            val oy = box.top + margem + (alt - ((maxY - minY) * esc).toFloat()) / 2
            xs = FloatArray(pontos.size) { ox + ((gx[it] - minX) * esc).toFloat() }
            ys = FloatArray(pontos.size) { oy + ((maxY - gy[it]) * esc).toFloat() }
            rotaInteira.moveTo(xs[0], ys[0])
            for (i in 1 until pontos.size) rotaInteira.lineTo(xs[i], ys[i])
        }

        /** Posição na tela no km da rota, interpolando entre pontos. */
        fun tela(km: Double): Pair<Float, Float> {
            val i = indiceAteKm(acumulado, km)
            if (i >= pontos.lastIndex) return xs.last() to ys.last()
            val trecho = acumulado[i + 1] - acumulado[i]
            val t = if (trecho > 0) ((km - acumulado[i]) / trecho).toFloat().coerceIn(0f, 1f) else 0f
            return (xs[i] + (xs[i + 1] - xs[i]) * t) to (ys[i] + (ys[i + 1] - ys[i]) * t)
        }

        fun desenhar(c: Canvas, q: Int) {
            val p = suavizar((q - INTRO) / DESENHO.toDouble())
            val km = totalRota * p
            c.drawColor(Card.CREME)
            Card.topo(c, f, "diário de estrada")
            c.drawText("VIAGEM DE $data", 70f, 300f, Card.pincel(Card.LARANJA_ESC, 46f, f))

            Card.caixa(c, box, Card.AZUL)
            c.save()
            c.clipRect(box)
            c.drawPath(rotaInteira, tracoFundo)
            val i = indiceAteKm(acumulado, km)
            val (hx, hy) = tela(km)
            if (km > 0) {
                val feito = Path().apply {
                    moveTo(xs[0], ys[0])
                    for (j in 1..i) lineTo(xs[j], ys[j])
                    lineTo(hx, hy)
                }
                c.drawPath(feito, tracoBrilho)
                c.drawPath(feito, traco)
            }
            c.drawCircle(xs[0], ys[0], 24f, Card.pincel(0xFF2E9E6A.toInt(), 0f))
            if (p >= 1.0) c.drawCircle(xs.last(), ys.last(), 24f, Card.pincel(0xFFC0392B.toInt(), 0f))
            // Notas já alcançadas viram quadradinhos amarelos.
            marcas.filter { it.first <= km }.forEach { (kmNota, _) ->
                val (nx, ny) = tela(kmNota)
                c.drawRect(nx - 16, ny - 16, nx + 16, ny + 16, Card.pincel(Card.AZUL, 0f))
                c.drawRect(nx - 11, ny - 11, nx + 11, ny + 11, Card.pincel(Card.AMARELO, 0f))
            }
            // A motinho na ponta, virada para onde está indo.
            val (ax, _) = tela((km - totalRota * 0.02).coerceAtLeast(0.0))
            val px = 6f
            val mw = MOTO[0].length * px
            val mh = MOTO.size * px
            c.save()
            if (hx < ax - 1) c.scale(-1f, 1f, hx, hy)
            Card.sprite(c, MOTO, hx - mw / 2, hy - mh - 6, px, motoCores)
            c.restore()
            c.restore()

            // Legenda: a última nota alcançada fica na tela por ~2,5 s de animação.
            val ultima = marcas.lastOrNull { it.first <= km }
            if (ultima != null && p < 1.0 && km - ultima.first < totalRota * 0.35) {
                val texto = ultima.second.texto.ifBlank { "📷 foto" }
                val pn = Card.pincel(Card.CREME, 40f)
                val linhas = Card.linhas(texto, pn, box.width() - 100).take(2)
                val alto = 30f + linhas.size * 52f
                val r = RectF(box.left + 30, box.bottom - 30 - alto, box.right - 30, box.bottom - 30)
                c.drawRect(r, Card.pincel(0xE6C9521A.toInt(), 0f))
                var y = r.top + 58
                linhas.forEach { c.drawText(it, r.left + 30, y, pn); y += 52 }
            }

            // Contadores
            val frac = p.coerceIn(0.0, 1.0)
            c.drawText("DISTÂNCIA", 70f, 1390f, rotulo)
            c.drawText("${fmt(v.km * frac, 1)} km", 70f, 1520f, numGrande)
            c.drawText("TEMPO", 70f, 1610f, rotulo)
            c.drawText(duracaoTexto(v.horas * frac), 70f, 1690f, numMedio)
            if (p >= 1.0) {
                val alfa = ((q - INTRO - DESENHO) / 15f).coerceIn(0f, 1f)
                val media = if (v.horas > 0) v.km / v.horas else 0.0
                val pm = Card.pincel(Card.AZUL, 64f, f).apply { alpha = (255 * alfa).toInt() }
                c.drawText("MÉDIA", 560f, 1610f, Card.pincel(Card.CINZA, 36f).apply { alpha = (255 * alfa).toInt() })
                c.drawText("${fmt(media, 0)} km/h", 560f, 1690f, pm)
                if (cidades.isNotEmpty()) {
                    val pc = Card.pincel(Card.AZUL, 38f).apply { alpha = (255 * alfa).toInt() }
                    var y = 1770f
                    Card.linhas("Passou por: " + cidades.joinToString(", ") { it.substringBefore("/") }, pc, Card.W - 140f).take(1).forEach {
                        c.drawText(it, 70f, y, pc); y += 50f
                    }
                }
            }
            Card.rodape(c, f)
        }
    }
}

/**
 * Botão "Vídeo da viagem": gera o MP4 mostrando o andamento e abre o compartilhar.
 */
@Composable
fun BotaoVideo(v: Viagem, cor: CorMoto, store: Store) {
    val context = LocalContext.current
    val escopo = rememberCoroutineScope()
    var gerando by remember { mutableStateOf(false) }
    var progresso by remember { mutableFloatStateOf(0f) }
    var erro by remember { mutableStateOf<String?>(null) }

    TextButton(onClick = {
        if (gerando) return@TextButton
        gerando = true; progresso = 0f
        escopo.launch {
            val arquivo = withContext(Dispatchers.Default) {
                try {
                    Animacao.gerar(
                        context, v, lerPercurso(context, v.id), cor,
                        store.cidadesDaViagem(v.id), notasDaViagem(v, store.loadNotas()),
                    ) { progresso = it }
                } catch (e: Exception) {
                    erro = "Não deu para gerar o vídeo neste celular (${e.javaClass.simpleName})."
                    null
                }
            }
            gerando = false
            if (arquivo != null) Card.compartilhar(context, arquivo, "Rodei ${fmt(v.km, 0)} km de moto! (Rodaê)", "video/mp4")
        }
    }) { Text("Vídeo", style = body(14, DarkOrange)) }

    if (gerando) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Montando o vídeo…", style = pixel(20)) },
            text = { LinearProgressIndicator(progress = { progresso }, modifier = Modifier.fillMaxWidth(), color = Orange) },
            confirmButton = {},
        )
    }
    erro?.let {
        AlertDialog(
            onDismissRequest = { erro = null },
            text = { Text(it) },
            confirmButton = { TextButton(onClick = { erro = null }) { Text("OK") } },
        )
    }
}
