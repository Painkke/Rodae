package com.painkke.rodae

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Os 16 municípios do Amapá, para o desafio. */
val MUNICIPIOS_AP = listOf(
    "Macapá", "Santana", "Mazagão", "Porto Grande", "Ferreira Gomes", "Tartarugalzinho",
    "Amapá", "Calçoene", "Oiapoque", "Pedra Branca do Amapari", "Serra do Navio",
    "Laranjal do Jari", "Vitória do Jari", "Itaubal", "Cutias", "Pracuúba",
)

/** "Pracuúba" -> "pracuuba": para comparar nomes sem acento e maiúscula. */
fun semAcento(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase().trim()

/** Carimbos do passaporte: "Cidade/UF" -> quando carimbou (o primeiro). */
fun Store.loadCarimbos(): Map<String, Long> {
    val raw = prefsTexto("carimbos") ?: return emptyMap()
    return try {
        val o = JSONObject(raw)
        o.keys().asSequence().associateWith { o.getLong(it) }
    } catch (e: Exception) {
        emptyMap()
    }
}

/** Junta carimbos novos (sem mudar a data dos antigos). Devolve só os que eram novos. */
fun Store.carimbar(cidades: Collection<String>, quando: Long = System.currentTimeMillis()): List<String> {
    val atual = loadCarimbos().toMutableMap()
    val novos = cidades.filter { it.isNotBlank() && it !in atual }.distinct()
    novos.forEach { atual[it] = quando }
    if (novos.isNotEmpty()) {
        val o = JSONObject()
        atual.forEach { (k, v) -> o.put(k, v) }
        salvarTexto("carimbos", o.toString())
    }
    return novos
}

/** Cidades por onde cada viagem passou (id da viagem -> lista). */
fun Store.cidadesDaViagem(id: String): List<String> = try {
    JSONObject(prefsTexto("cidadesViagens") ?: "{}").optJSONArray(id)?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
} catch (e: Exception) {
    emptyList()
}

fun Store.salvarCidadesDaViagem(id: String, cidades: List<String>) {
    val o = try { JSONObject(prefsTexto("cidadesViagens") ?: "{}") } catch (e: Exception) { JSONObject() }
    o.put(id, org.json.JSONArray(cidades))
    salvarTexto("cidadesViagens", o.toString())
}

/** Quais dos 16 municípios do Amapá já foram carimbados. */
fun municipiosApVisitados(carimbos: Map<String, Long>): Set<String> {
    val doAp = carimbos.keys.filter { it.endsWith("/AP") }.map { semAcento(it.substringBefore("/")) }.toSet()
    return MUNICIPIOS_AP.filter { semAcento(it) in doAp }.toSet()
}

/**
 * Descobre por quais cidades a viagem passou: pega um ponto a cada ~3 km do percurso
 * (no máximo 30) e pergunta o nome da cidade de cada um. Roda fora da tela; leva ~1 s por ponto.
 */
fun cidadesDoPercurso(pontos: List<Ponto>): Set<String> {
    if (pontos.isEmpty()) return emptySet()
    val acum = kmAcumulado(pontos)
    val total = acum.last()
    val passo = maxOf(3.0, total / 30)
    val escolhidos = mutableListOf(pontos.first())
    var proximo = passo
    for (i in pontos.indices) {
        if (acum[i] >= proximo) { escolhidos += pontos[i]; proximo += passo }
    }
    escolhidos += pontos.last()
    val cidades = mutableSetOf<String>()
    escolhidos.forEach { p ->
        try {
            Rede.nomeDaCidade(p)?.let { cidades += it }
        } catch (e: Exception) { }
        Thread.sleep(1100) // regra do serviço de endereços: 1 pedido por segundo
    }
    return cidades
}

/** Carimba a cidade onde a pessoa está agora. */
fun carimbarAqui(context: Context, store: Store, resposta: (String) -> Unit) {
    if (!temLocalizacao(context)) { resposta("Libere a localização no Mapa primeiro."); return }
    localizacaoAtual(context) { l ->
        if (l == null) { resposta("Não consegui sua localização. Ligue o GPS."); return@localizacaoAtual }
        Rede.fundo(
            { Rede.nomeDaCidade(l.ponto()) },
            ok = { c ->
                if (c == null) resposta("Não achei o nome da cidade aqui.")
                else if (store.carimbar(listOf(c)).isNotEmpty()) resposta("Carimbado: $c!")
                else resposta("$c já estava no seu passaporte.")
            },
            erro = resposta,
        )
    }
}

@Composable
fun TelaPassaporte(store: Store, mudou: () -> Unit, voltar: () -> Unit) {
    val context = LocalContext.current
    var carimbos by remember { mutableStateOf(store.loadCarimbos()) }
    var status by remember { mutableStateOf<String?>(null) }
    var carimbando by remember { mutableStateOf(false) }
    val df = remember { SimpleDateFormat("dd/MM/yy", Locale("pt", "BR")) }
    val visitadosAp = municipiosApVisitados(carimbos)
    val datasAp = carimbos.filterKeys { it.endsWith("/AP") }.mapKeys { semAcento(it.key.substringBefore("/")) }

    TextButton(onClick = voltar) { Text("‹ Voltar", style = body(14, DarkOrange)) }
    Titulo("Passaporte", "${carimbos.size} cidade(s) carimbada(s)")
    Text(
        "Cada cidade por onde uma viagem gravada passa vira um carimbo. Também dá para carimbar onde você está agora.",
        style = body(13, Slate),
    )
    PixelButton(if (carimbando) "Procurando a cidade…" else "Carimbar onde estou", {
        carimbando = true
        carimbarAqui(context, store) { msg ->
            carimbando = false
            status = msg
            carimbos = store.loadCarimbos()
            mudou()
        }
    }, bg = Yellow, icon = ICON_PIN, enabled = !carimbando)
    status?.let { Text(it, style = body(14, DarkOrange)) }

    Text("Desafio Amapá: ${visitadosAp.size} de 16", style = pixel(20))
    PixelBar(visitadosAp.size / 16f, Green)
    MUNICIPIOS_AP.chunked(2).forEachIndexed { linha, par ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            par.forEachIndexed { i, m ->
                val ok = m in visitadosAp
                val data = datasAp[semAcento(m)]
                Selo(m, ok, data?.let { df.format(Date(it)) }, if ((linha + i) % 2 == 0) -3f else 2.5f, Modifier.weight(1f))
            }
            if (par.size == 1) Spacer(Modifier.weight(1f))
        }
    }

    val outras = carimbos.filterKeys { !it.endsWith("/AP") }
    if (outras.isNotEmpty()) {
        Text("Outras cidades", style = pixel(20))
        outras.entries.sortedBy { it.value }.forEach { (cidade, quando) ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(cidade, style = body(14))
                Text(df.format(Date(quando)), style = body(13, Slate))
            }
        }
    }
}

/** Um carimbo: colorido quando visitado, apagado quando não. Levemente torto, como carimbo de verdade. */
@Composable
private fun Selo(nome: String, ok: Boolean, data: String?, giro: Float, modifier: Modifier) {
    val cor = if (ok) Color(0xFFB23A1E) else Color(0xFFC3CADB)
    Box(
        modifier
            .heightIn(min = 76.dp)
            .semantics(mergeDescendants = true) { contentDescription = if (ok) "$nome, visitado em $data" else "$nome, ainda não visitado" },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .rotate(if (ok) giro else 0f)
                .background(if (ok) Color(0xFFFFF1E8) else Color(0xFFF3F0E8))
                .border(3.dp, cor)
                .padding(3.dp)
                .border(1.dp, cor)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(nome.uppercase(), style = pixel(13, if (ok) cor else Slate), textAlign = TextAlign.Center)
            Text(if (ok) "★ $data ★" else "a visitar", style = body(11, if (ok) cor else Slate))
        }
    }
}
