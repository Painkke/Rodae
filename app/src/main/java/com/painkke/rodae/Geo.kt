package com.painkke.rodae

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Contas de mapa sem Android (para dar para testar). */
data class Ponto(val lat: Double, val lon: Double)

/** Distância em km entre dois pontos (fórmula de haversine). */
fun distanciaKm(a: Ponto, b: Ponto): Double {
    val r = 6371.0
    val dLat = Math.toRadians(b.lat - a.lat)
    val dLon = Math.toRadians(b.lon - a.lon)
    val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
    return 2 * r * asin(sqrt(h.coerceIn(0.0, 1.0)))
}

/** Km acumulado em cada ponto da linha (o primeiro é 0). */
fun kmAcumulado(linha: List<Ponto>): DoubleArray {
    val out = DoubleArray(linha.size)
    for (i in 1 until linha.size) out[i] = out[i - 1] + distanciaKm(linha[i - 1], linha[i])
    return out
}

/** Até [n] pontos espalhados pela linha, sempre com o primeiro e o último. */
fun amostrar(linha: List<Ponto>, n: Int): List<Ponto> {
    if (linha.size <= n) return linha
    return (0 until n).map { linha[(it.toLong() * (linha.size - 1) / (n - 1)).toInt()] }
}

/** Em que km da rota fica o ponto (pelo ponto da rota mais perto) e a que distância dela. */
fun posicaoNaRota(p: Ponto, rota: List<Ponto>, acumulado: DoubleArray): Pair<Double, Double> {
    var melhor = 0
    var menor = Double.MAX_VALUE
    rota.forEachIndexed { i, q ->
        val d = distanciaKm(p, q)
        if (d < menor) { menor = d; melhor = i }
    }
    return acumulado[melhor] to menor
}

/** Ponto da rota no km pedido (aproximado pelo ponto mais próximo). */
fun pontoNoKm(rota: List<Ponto>, acumulado: DoubleArray, km: Double): Ponto {
    val i = acumulado.indexOfFirst { it >= km }.let { if (it < 0) rota.lastIndex else it }
    return rota[i]
}

/** Uma parada para abastecer: em que km da rota e em qual posto. */
data class ParadaPosto(val km: Double, val nome: String, val ponto: Ponto)

/** Resultado do plano de combustível. [trechosSemPosto]: (km de início, km de fim) onde a autonomia não alcança. */
data class PlanoCombustivel(val paradas: List<ParadaPosto>, val trechosSemPosto: List<Pair<Double, Double>>)

/**
 * Escolhe onde abastecer: sai de tanque cheio e, a cada vez, vai até o posto mais distante
 * que a autonomia segura alcança. Se nenhum posto alcança, marca o trecho como perigoso.
 * [postos]: (km na rota, nome, ponto), em qualquer ordem.
 */
fun planejarCombustivel(distanciaTotal: Double, autonomiaSegura: Double, postos: List<ParadaPosto>): PlanoCombustivel {
    val ordenados = postos.sortedBy { it.km }
    val paradas = mutableListOf<ParadaPosto>()
    val semPosto = mutableListOf<Pair<Double, Double>>()
    var atual = 0.0
    var guarda = 0
    while (atual + autonomiaSegura < distanciaTotal && guarda++ < 500) {
        val alcancaveis = ordenados.filter { it.km > atual + 0.5 && it.km <= atual + autonomiaSegura }
        if (alcancaveis.isNotEmpty()) {
            val p = alcancaveis.last()
            paradas += p
            atual = p.km
        } else {
            val proximo = ordenados.firstOrNull { it.km > atual + autonomiaSegura }
            val fim = proximo?.km ?: distanciaTotal
            semPosto += atual to fim
            if (proximo == null) break
            paradas += proximo
            atual = proximo.km
        }
    }
    return PlanoCombustivel(paradas, semPosto)
}

/** Divide a viagem em dias de até [kmPorDia]: devolve o km em que cada dia termina. */
fun dividirEtapas(distanciaTotal: Double, kmPorDia: Double): List<Double> {
    if (kmPorDia <= 0 || distanciaTotal <= 0) return listOf(distanciaTotal)
    val dias = kotlin.math.ceil(distanciaTotal / kmPorDia).toInt().coerceAtLeast(1)
    // Divide por igual, para não sobrar um último dia de 20 km.
    return (1..dias).map { distanciaTotal * it / dias }
}

/** Formata a duração em horas como "5h40". */
fun duracaoTexto(horas: Double): String {
    val total = (horas * 60).toInt()
    return if (total < 60) "${total}min" else "${total / 60}h" + (total % 60).let { if (it == 0) "" else String.format("%02d", it) }
}
