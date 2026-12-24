package com.painkke.rodae

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/* A espera do planejador: a motinho vai da garagem à bandeira enquanto o app monta a viagem. */

/** Onde ficam as coisas na estrada do nascer do sol, em pontos do desenho. */
object CenaMontando {
    const val ALT = 128
    /** O chão da motinho e a altura do rastro. */
    const val CHAO = 114
    const val CASA_X = Cena.X0 + 4
    const val BANDEIRA_X = Cena.X0 + 170
    /** De onde a onde vai o meio da motinho. */
    const val DE = Cena.X0 + 28
    const val ATE = Cena.X0 + 152

    fun motoX(porcento: Double): Int = (DE + (ATE - DE) * porcento.coerceIn(0.0, 100.0) / 100).toInt()
}

/** A bandeira da chegada, maior que a do mapa. */
private val BANDEIRA = listOf(
    "kkkkkkkkkkkkkkkkkkkkk", "kwwrkkkwwwkkkwwwkkkwk", "kwwrkkkwwwkkkwwwkkkwk", "kwwrkkkwwwkkkwwwkkkwk",
    "kwwrwwwkkkwwwkkkwwwkk", "kwwrwwwkkkwwwkkkwwwkk", "kwwrwwwkkkwwwkkkwwwkk", "kwwrkkkwwwkkkwwwkkkwk",
    "kwwrkkkwwwkkkwwwkkkwk", "kwwrkkkwwwkkkwwwkkkwk", "kwwkkkkkkkkkkkkkkkkkk", "kwwk", "kwwk", "kwwk", "kwwk", "kwwk", "kwwk",
    "kwwk", "kwwk", "kwwk", ".kk.",
)

/** O nascer do sol com a garagem de um lado e a bandeira do outro. */
fun montarEstradaDaEspera(fundo: IntArray): IntArray {
    val px = fundo.copyOf()
    carimbar(px, Cena.LARG, CenaMontando.ALT, FIG_GARAGEM, CORES_MAPA, CenaMontando.CASA_X, 89)
    carimbar(px, Cena.LARG, CenaMontando.ALT, BANDEIRA, CORES_MAPA, CenaMontando.BANDEIRA_X, 86)
    return px
}

@Composable
fun TelaMontando(cancelar: () -> Unit) {
    val context = LocalContext.current
    val cor = remember { corMoto(Store(context).loadCorMoto()) }
    var p by remember { mutableDoubleStateOf(Montagem.quanto(System.currentTimeMillis())) }
    LaunchedEffect(Unit) {
        while (true) {
            // Chega perto aos poucos: quando uma parte acaba de repente, a motinho acelera em vez de pular
            val alvo = Montagem.quanto(System.currentTimeMillis())
            p = if (alvo - p < 0.05) maxOf(p, alvo) else p + (alvo - p) * 0.28
            delay(60)
        }
    }
    // A busca leva 1 ou 2 minutos: a tela não pode apagar no meio
    val vista = LocalView.current
    DisposableEffect(Unit) {
        vista.keepScreenOn = true
        onDispose { vista.keepScreenOn = false }
    }

    TelaComFolha(
        alto = { EstradaDaEspera(p, cor) },
        rodape = { PixelButton("Cancelar", cancelar, Modifier.fillMaxWidth(), bg = Areia) },
    ) {
        Column(
            Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Montando a viagem, ${quantoFalta(p)}" },
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("${p.toInt().coerceIn(0, 100)}%", style = pixel(52, DarkOrange), maxLines = 1)
                Text(quantoFalta(p), style = body(16, Slate, FontWeight.SemiBold), modifier = Modifier.padding(bottom = 10.dp))
            }
            Box(Modifier.fillMaxWidth().height(16.dp).background(Borda)) {
                Box(Modifier.fillMaxWidth((p / 100).toFloat().coerceIn(0f, 1f)).height(16.dp).background(Orange))
            }
        }
        Column { Etapa.values().forEach { LinhaDaEtapa(it) } }
    }
}

@Composable
private fun EstradaDaEspera(p: Double, cor: CorMoto) {
    CenaPixel(CenaMontando.ALT, "Uma moto na estrada, da garagem até a bandeira de chegada", "montando", { c: Context -> montarEstradaDaEspera(pixelsDoRecurso(c, R.drawable.nascer_do_sol).first) }) { esc, dx, dy ->
        Canvas(Modifier.matchParentSize()) {
            fun ret(x: Int, y: Int, w: Int, h: Int, c: Color) = drawRect(c, Offset((dx + x * esc).toFloat(), (dy + y * esc).toFloat()), Size((w * esc).toFloat(), (h * esc).toFloat()))
            val x = CenaMontando.motoX(p)
            ret(CenaMontando.CASA_X + 12, CenaMontando.CHAO - 4, x - CenaMontando.CASA_X - 12, 4, Orange)
            // Um pulinho de um ponto, como em estrada de verdade
            val pulo = if (!Montagem.pronto && (System.currentTimeMillis() / 240) % 2 == 0L) 1 else 0
            val cores = CORES_MAPA + mapOf('o' to cor.principal.toInt(), 'O' to cor.sombra.toInt())
            MOTO_MAPA.forEachIndexed { j, l ->
                l.forEachIndexed { i, ch -> cores[ch]?.let { ret(x - 12 + i, CenaMontando.CHAO - 15 + j - pulo, 1, 1, Color(it)) } }
            }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)) {
            TextoJusto("Montando a viagem", pixel(30, Cream))
            TextoJusto(Montagem.titulo, body(16, Cream, FontWeight.SemiBold))
        }
    }
}

@Composable
private fun LinhaDaEtapa(e: Etapa) {
    val achado = Montagem.achados[e]
    val agora = achado == null && e == Montagem.etapa
    val fundo = when { achado == null -> if (agora) Orange else Areia; achado.ok -> VerdeCerto; else -> Yellow }
    Row(
        Modifier.fillMaxWidth().then(if (e != Etapa.CLIMA) Modifier.pontilhado(Borda) else Modifier).heightIn(min = 66.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(42.dp).background(fundo, FormaPixel), contentAlignment = Alignment.Center) {
            when {
                achado == null -> Icone(e.icone, if (agora) Navy else Slate, 26.dp)
                achado.ok -> Icone(CERTO, Color.White, 24.dp)
                else -> Icone(IC_ALERTA, Navy, 26.dp)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(e.titulo, style = body(17, if (achado != null || agora) Tinta else Slate, if (achado != null || agora) FontWeight.Bold else FontWeight.SemiBold))
            if (achado != null || agora) Text(achado?.texto ?: "procurando…", style = body(15, Slate))
        }
    }
}
