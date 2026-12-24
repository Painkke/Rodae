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

/** Formata a duração em horas como "5h40" ou "45 min". */
fun duracaoTexto(horas: Double): String {
    val total = (horas * 60).toInt()
    return if (total < 60) "$total min" else "${total / 60}h" + (total % 60).let { if (it == 0) "" else String.format("%02d", it) }
}

/** Suaviza o começo e o fim de uma animação (0 → 1). */
fun suavizar(t: Double): Double {
    val x = t.coerceIn(0.0, 1.0)
    return x * x * (3 - 2 * x)
}

/**
 * Quantos pontos da linha já foram "percorridos" quando a animação chega em [km]
 * (índice do último ponto com acumulado <= km), por busca binária.
 */
fun indiceAteKm(acumulado: DoubleArray, km: Double): Int {
    if (acumulado.isEmpty()) return -1
    var lo = 0
    var hi = acumulado.lastIndex
    if (km >= acumulado[hi]) return hi
    while (lo < hi) {
        val mid = (lo + hi + 1) / 2
        if (acumulado[mid] <= km) lo = mid else hi = mid - 1
    }
    return lo
}

/** Posição exata no km pedido, interpolando entre os dois pontos vizinhos. */
fun pontoInterpolado(linha: List<Ponto>, acumulado: DoubleArray, km: Double): Ponto {
    val i = indiceAteKm(acumulado, km)
    if (i < 0) return Ponto(0.0, 0.0)
    if (i >= linha.lastIndex) return linha.last()
    val trecho = acumulado[i + 1] - acumulado[i]
    val f = if (trecho > 0) ((km - acumulado[i]) / trecho).coerceIn(0.0, 1.0) else 0.0
    val a = linha[i]; val b = linha[i + 1]
    return Ponto(a.lat + (b.lat - a.lat) * f, a.lon + (b.lon - a.lon) * f)
}

/**
 * Em que km da viagem a pessoa está, pela posição dela na estrada. Se a rota passa mais de uma vez pelo
 * mesmo lugar (ida e volta), fica com a passagem mais perto do km [esperado]. Nulo se ela está a mais de
 * [longe] km da rota.
 */
fun kmNaViagem(p: Ponto, rota: List<Ponto>, kms: DoubleArray, esperado: Double, longe: Double = 3.0): Double? {
    if (rota.isEmpty()) return null
    val d = DoubleArray(rota.size) { distanciaKm(p, rota[it]) }
    val menor = d.min()
    if (menor > longe) return null
    val passagem = rota.indices.filter { d[it] <= menor + 0.7 }.minBy { kotlin.math.abs(kms[it] - esperado) }
    // Dentro dessa passagem, o ponto mais perto de verdade
    return kms[rota.indices.filter { kotlin.math.abs(kms[it] - kms[passagem]) <= 2.0 }.minBy { d[it] }]
}
