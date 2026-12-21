package com.painkke.rodae

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId

/** O ano resumido em números. */
data class Retrospectiva(
    val ano: Int,
    val km: Double,
    val viagens: Int,
    val horas: Double,
    val maiorViagemKm: Double,
    val velMax: Double,
    val litros: Double,
    val gastoCombustivel: Double,
    val abastecimentos: Int,
    val manutencoes: Int,
    val gastoManutencao: Double,
    val conquistas: Int,
    val cidadesNovas: List<String>,
    val notas: Int,
    /** Mês (1 a 12) em que mais rodou nas viagens gravadas, e quantos km. */
    val melhorMes: Pair<Int, Double>?,
) {
    val vazio: Boolean get() = viagens == 0 && abastecimentos == 0 && manutencoes == 0 && conquistas == 0
}

val MESES = listOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro")

fun anoDe(t: Long, zona: ZoneId = ZoneId.systemDefault()): Int = Instant.ofEpochMilli(t).atZone(zona).year
private fun mesDe(t: Long, zona: ZoneId) = Instant.ofEpochMilli(t).atZone(zona).monthValue

/**
 * Monta a retrospectiva do [ano]. Os km vêm das viagens gravadas; se não gravou nenhuma,
 * usa a diferença do hodômetro entre o primeiro e o último abastecimento do ano.
 */
fun resumoDoAno(
    ano: Int,
    viagens: List<Viagem>,
    abastecimentos: List<Abastecimento>,
    manutencoes: List<Manutencao>,
    conquistas: Map<String, Long>,
    carimbos: Map<String, Long>,
    notas: List<Nota>,
    zona: ZoneId = ZoneId.systemDefault(),
): Retrospectiva {
    val vs = viagens.filter { anoDe(it.inicio, zona) == ano }
    val ab = abastecimentos.filter { anoDe(it.data, zona) == ano }
    val mn = manutencoes.filter { anoDe(it.data, zona) == ano }
    val kmViagens = vs.sumOf { it.km }
    val odos = ab.map { it.odometro }.filter { it > 0 }
    val kmHodometro = if (odos.size >= 2) odos.max() - odos.min() else 0.0
    val porMes = vs.groupBy { mesDe(it.inicio, zona) }.mapValues { (_, l) -> l.sumOf { it.km } }
    return Retrospectiva(
        ano = ano,
        km = maxOf(kmViagens, kmHodometro),
        viagens = vs.size,
        horas = vs.sumOf { it.horas },
        maiorViagemKm = vs.maxOfOrNull { it.km } ?: 0.0,
        velMax = vs.maxOfOrNull { it.velMaxKmh } ?: 0.0,
        litros = ab.sumOf { it.litros },
        gastoCombustivel = ab.sumOf { it.total },
        abastecimentos = ab.size,
        manutencoes = mn.size,
        gastoManutencao = mn.sumOf { it.valor },
        conquistas = conquistas.values.count { anoDe(it, zona) == ano },
        cidadesNovas = carimbos.filterValues { anoDe(it, zona) == ano }.entries.sortedBy { it.value }.map { it.key },
        notas = notas.count { anoDe(it.quando, zona) == ano },
        melhorMes = porMes.maxByOrNull { it.value }?.toPair(),
    )
}

/** Anos que têm alguma coisa registrada (mais recente primeiro). Sempre inclui o ano atual. */
fun anosComDados(viagens: List<Viagem>, abastecimentos: List<Abastecimento>, agora: Long = System.currentTimeMillis()): List<Int> =
    (viagens.map { anoDe(it.inicio) } + abastecimentos.map { anoDe(it.data) } + anoDe(agora)).distinct().sortedDescending()

/** Frase curta e divertida para o tamanho do ano. */
fun fraseDoAno(km: Double): String = when {
    km <= 0 -> "O ano da garagem. Bora mudar isso?"
    km < 500 -> "Rodando pela cidade, de boa."
    km < 2_000 -> "Já deu pra conhecer as redondezas!"
    km < 5_000 -> "Estradeiro em formação."
    km < 10_000 -> "Isso é chão que não acaba mais!"
    km < 40_075 -> "Faltam ${fmtInt((40_075 - km).toInt())} km para dar a volta na Terra."
    else -> "Deu mais que uma volta na Terra. Lenda."
}

@Composable
private fun Destaque(titulo: String, valor: String, detalhe: String? = null, bg: Color = CartaoFundo, cor: Color = Tinta) {
    PixelCard(bg = bg) {
        Text(titulo.uppercase(), style = body(12, if (bg == CartaoFundo) Slate else cor))
        Text(valor, style = pixel(34, cor))
        if (detalhe != null) Text(detalhe, style = body(14, cor))
    }
}

@Composable
fun TelaRetrospectiva(
    store: Store,
    viagens: List<Viagem>,
    abastecimentos: List<Abastecimento>,
    manutencoes: List<Manutencao>,
    conquistas: Map<String, Long>,
    cor: CorMoto,
    voltar: () -> Unit,
) {
    val context = LocalContext.current
    val anos = remember(viagens, abastecimentos) { anosComDados(viagens, abastecimentos) }
    var ano by remember { mutableIntStateOf(anos.first()) }
    val notas = remember { store.loadNotas() }
    val carimbos = remember { store.loadCarimbos() }
    val r = remember(ano, viagens, abastecimentos, manutencoes, conquistas) {
        resumoDoAno(ano, viagens, abastecimentos, manutencoes, conquistas, carimbos, notas)
    }

    TextButton(onClick = voltar) { Text("‹ Voltar", style = body(14, DarkOrange)) }
    Titulo("Retrospectiva $ano", "O seu ano em cima da moto.")
    if (anos.size > 1) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            anos.take(4).forEach { a ->
                val on = a == ano
                Box(
                    Modifier.weight(1f).heightIn(min = 40.dp).background(if (on) Orange else CartaoFundo).border(2.dp, Borda)
                        .clickable(role = Role.RadioButton) { ano = a },
                    contentAlignment = Alignment.Center,
                ) { Text("$a", style = pixel(16, if (on) Navy else Tinta)) }
            }
        }
    }

    if (r.vazio) {
        PixelCard { Text("Nada registrado em $ano ainda. Grave uma viagem ou anote um abastecimento e volte aqui!", style = body(15)) }
        return
    }

    PixelCard(bg = Navy) {
        Text("VOCÊ RODOU", style = body(13, Yellow))
        Text("${fmt(r.km, 0)} km", style = pixel(48, Cream))
        Text(fraseDoAno(r.km), style = body(15, Cream))
    }
    if (r.viagens > 0) {
        Destaque(
            "Viagens gravadas", "${r.viagens}",
            "${duracaoTexto(r.horas)} em cima da moto · a maior teve ${fmt(r.maiorViagemKm, 0)} km",
        )
    }
    r.melhorMes?.let { (mes, km) ->
        Destaque("Mês mais rodado", MESES[mes - 1].replaceFirstChar { it.uppercase() }, "${fmt(km, 0)} km em viagens", bg = Yellow, cor = Navy)
    }
    if (r.cidadesNovas.isNotEmpty()) {
        Destaque(
            "Cidades novas no passaporte", "${r.cidadesNovas.size}",
            r.cidadesNovas.joinToString(", ") { it.substringBefore("/") },
            bg = AvisoFundo,
        )
    }
    if (r.abastecimentos > 0) {
        val media = if (r.km > 0 && r.litros > 0) r.km / r.litros else 0.0
        Destaque(
            "Combustível", reais(r.gastoCombustivel),
            "${fmt(r.litros, 1)} L em ${r.abastecimentos} abastecimento(s)" + if (media > 0) " · ~${fmt(media, 1)} km/L" else "",
        )
    }
    if (r.manutencoes > 0) {
        Destaque("Cuidados com a moto", "${r.manutencoes} manutenção(ões)", if (r.gastoManutencao > 0) "${reais(r.gastoManutencao)} investidos" else null)
    }
    if (r.conquistas > 0 || r.notas > 0) {
        Destaque(
            "E mais", "${r.conquistas} conquista(s)",
            if (r.notas > 0) "${r.notas} nota(s) no diário de viagem" else null,
            bg = Green, cor = Cream,
        )
    }
    if (r.velMax > 0) Text("Velocidade máxima registrada: ${fmt(r.velMax, 0)} km/h. Juízo, hein!", style = body(13, Slate))

    PixelButton("Compartilhar retrospectiva", {
        val f = Card.retrospectiva(context, r, cor)
        Card.compartilhar(context, f, "Minha retrospectiva $ano de moto: ${fmt(r.km, 0)} km! (Rodaê)")
    }, bg = Orange, icon = ICON_TROPHY)
    Box(Modifier.padding(bottom = 8.dp))
}
