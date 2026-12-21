package com.painkke.rodae

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/** Um dia da viagem: até que km vai, onde termina e a chance de chuva lá (hoje, amanhã, depois). */
data class Etapa(val dia: Int, val kmInicio: Double, val kmFim: Double, val ponto: Ponto, val cidade: String?, val chuva: List<Int>?)

data class ResultadoPlano(
    val origem: Ponto,
    val origemNome: String,
    val destino: Ponto,
    val destinoNome: String,
    val rota: List<Ponto>,
    val km: Double,
    val etapas: List<Etapa>,
    val combustivel: PlanoCombustivel?,
    val postosEncontrados: Int,
    val autonomiaSegura: Double,
    val chuvaOrigem: List<Int>?,
    val avisos: List<String>,
)

private fun curto(nome: String) = nome.split(",").take(2).joinToString(",").trim()

/**
 * Monta o plano inteiro. Roda fora da tela (dentro de Rede.fundo) e pode levar uns 20–40 s.
 * Partes opcionais (postos, clima, nomes de cidades) que falharem viram avisos, não erro.
 */
fun calcularPlano(
    origemTexto: String,
    minhaPosicao: Ponto?,
    destinoTexto: String,
    kmPorDia: Double,
    autonomiaSegura: Double,
): ResultadoPlano {
    val avisos = mutableListOf<String>()
    val (origem, origemNome) = if (origemTexto.isBlank()) {
        (minhaPosicao ?: throw IllegalStateException("ative a localização ou escreva a origem")) to "Onde você está"
    } else {
        Rede.buscarLugar(origemTexto)?.let { it.first to curto(it.second) }
            ?: throw IllegalStateException("não encontrei \"$origemTexto\"")
    }
    Thread.sleep(1100) // o serviço de endereços pede no máximo 1 pedido por segundo
    val (destino, destinoNome) = Rede.buscarLugar(destinoTexto)?.let { it.first to curto(it.second) }
        ?: throw IllegalStateException("não encontrei \"$destinoTexto\"")
    val rota = Rede.rota(origem, destino) ?: throw IllegalStateException("não achei rota de estrada entre os dois lugares")
    val acumulado = kmAcumulado(rota.pontos)

    // Postos ao longo da rota
    var combustivel: PlanoCombustivel? = null
    var nPostos = 0
    try {
        val postos = postosNaRota(rota.pontos).mapNotNull { l ->
            val (km, longe) = posicaoNaRota(l.ponto, rota.pontos, acumulado)
            if (longe <= 2.0) ParadaPosto(km * rota.km / acumulado.last().coerceAtLeast(0.001), l.nome, l.ponto) else null
        }
        nPostos = postos.size
        combustivel = planejarCombustivel(rota.km, autonomiaSegura, postos)
    } catch (e: Exception) {
        avisos += "Não consegui buscar os postos da rota agora (serviço do mapa ocupado). Tente calcular de novo."
    }

    // Etapas por dia
    val fins = dividirEtapas(rota.km, kmPorDia)
    val pontosFim = fins.map { pontoNoKm(rota.pontos, acumulado, it * acumulado.last() / rota.km) }
    var chuvaOrigem: List<Int>? = null
    var chuvaEtapas: List<List<Int>?> = fins.map { null }
    try {
        val c = Rede.chuva(listOf(origem) + pontosFim)
        chuvaOrigem = c.getOrNull(0)
        chuvaEtapas = pontosFim.indices.map { c.getOrNull(it + 1) }
    } catch (e: Exception) {
        avisos += "Previsão do tempo indisponível agora."
    }
    val cidades = pontosFim.mapIndexed { i, p ->
        if (i == pontosFim.lastIndex) destinoNome
        else if (i < 8) {
            try { Thread.sleep(1100); Rede.nomeDaCidade(p) } catch (e: Exception) { null }
        } else null
    }
    val etapas = fins.mapIndexed { i, fim ->
        Etapa(i + 1, if (i == 0) 0.0 else fins[i - 1], fim, pontosFim[i], cidades[i], chuvaEtapas[i])
    }
    return ResultadoPlano(origem, origemNome, destino, destinoNome, rota.pontos, rota.km, etapas, combustivel, nPostos, autonomiaSegura, chuvaOrigem, avisos)
}

fun abrirRotaNoMaps(context: Context, de: Ponto, ate: Ponto) {
    val url = "https://www.google.com/maps/dir/?api=1&origin=${de.lat},${de.lon}&destination=${ate.lat},${ate.lon}&travelmode=driving"
    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { }
}

/** "Hoje 20% · Amanhã 70% · Qua 40%" */
fun textoChuva(c: List<Int>): String {
    val hoje = LocalDate.now()
    return c.take(3).mapIndexed { i, p ->
        val dia = when (i) {
            0 -> "Hoje"
            1 -> "Amanhã"
            else -> hoje.plusDays(i.toLong()).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale("pt", "BR")).replaceFirstChar { it.uppercase() }.removeSuffix(".")
        }
        "$dia $p%"
    }.joinToString(" · ")
}

/** Painel de baixo do mapa, no modo Planejar. */
@Composable
fun PainelPlanejar(
    origem: String, mudarOrigem: (String) -> Unit,
    destino: String, mudarDestino: (String) -> Unit,
    kmDia: String, mudarKmDia: (String) -> Unit,
    velMedia: String, mudarVelMedia: (String) -> Unit,
    calculando: Boolean,
    status: String?,
    resultado: ResultadoPlano?,
    consumo: Double,
    precoLitro: Double?,
    calcular: () -> Unit,
    abrirNoMaps: () -> Unit,
) {
    Campo("Saindo de (vazio = onde estou)", origem, mudarOrigem, KeyboardType.Text)
    Campo("Destino (cidade, estado)", destino, mudarDestino, KeyboardType.Text)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Campo("Por dia", kmDia, mudarKmDia, KeyboardType.Number, "km", Modifier.weight(1f))
        Campo("Média", velMedia, mudarVelMedia, KeyboardType.Number, "km/h", Modifier.weight(1f))
    }
    PixelButton(if (calculando) "Calculando…" else "Calcular viagem", { if (!calculando) calcular() }, icon = ICON_PIN)
    status?.let { Text(it, style = body(13, Slate)) }

    val r = resultado ?: return
    val vel = parseNum(velMedia) ?: 60.0
    val litros = r.km / consumo
    PixelCard {
        Text("${curto(r.origemNome)} → ${curto(r.destinoNome)}", style = pixel(18))
        Text("${fmt(r.km, 0)} km · ${duracaoTexto(r.km / vel)} pilotando a ${fmt(vel, 0)} km/h · ${r.etapas.size} dia(s)", style = body(14))
        Text(
            "Gasolina: uns ${fmt(litros, 1)} L" + (precoLitro?.let { " ≈ ${reais(litros * it)}" } ?: "") +
                " (média de ${fmt(consumo, 1)} km/L)",
            style = body(14),
        )
        r.chuvaOrigem?.let { Text("Chuva na saída: ${textoChuva(it)}", style = body(13, Slate)) }
        TextButton(onClick = abrirNoMaps) { Text("Abrir a rota no Google Maps", style = body(14, DarkOrange)) }
    }

    Text("Etapas", style = pixel(19))
    r.etapas.forEach { e ->
        PixelCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Dia ${e.dia}", style = pixel(17))
                Text("km ${fmt(e.kmInicio, 0)} → ${fmt(e.kmFim, 0)}", style = body(13, Slate))
            }
            Text("Termina perto de: ${e.cidade ?: "(sem nome no mapa)"}", style = body(14))
            Text("${duracaoTexto((e.kmFim - e.kmInicio) / vel)} pilotando. Pare a cada 1h30 para descansar.", style = body(12, Slate))
            e.chuva?.let { Text("Chuva: ${textoChuva(it)}", style = body(12, if (it.take(2).any { p -> p >= 60 }) DarkOrange else Slate)) }
        }
    }

    Text("Onde abastecer", style = pixel(19))
    Text("Autonomia segura considerada: ${fmt(r.autonomiaSegura, 0)} km (80% do tanque cheio).", style = body(12, Slate))
    val c = r.combustivel
    if (c == null) {
        Text("Sem dados de postos agora.", style = body(14))
    } else {
        if (c.paradas.isEmpty() && c.trechosSemPosto.isEmpty()) {
            Text("Com o tanque cheio na saída, dá para chegar sem parar. Mesmo assim, abasteça quando passar de meio tanque.", style = body(14))
        }
        c.paradas.forEach { p ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(p.nome, style = body(14), modifier = Modifier.weight(1f))
                Text("km ${fmt(p.km, 0)}", style = pixel(15, DarkOrange))
            }
        }
        c.trechosSemPosto.forEach { (a, b) ->
            Text(
                "Atenção: do km ${fmt(a, 0)} ao km ${fmt(b, 0)} não achei posto no mapa dentro da sua autonomia. Confirme com moradores e leve um galão se precisar.",
                style = body(14, DarkOrange),
            )
        }
        Text("${r.postosEncontrados} postos encontrados perto da rota. O mapa é colaborativo e pode faltar posto, principalmente no interior.", style = body(12, Slate))
    }
    r.avisos.forEach { Text(it, style = body(12, DarkOrange)) }
}
