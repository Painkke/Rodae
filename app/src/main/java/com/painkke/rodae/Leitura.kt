package com.painkke.rodae

import kotlin.math.abs

/** O que o app conseguiu ler da foto da bomba. Qualquer campo pode faltar. */
data class LeituraBomba(val total: Double?, val litros: Double?, val preco: Double?)

private val NUMERO = Regex("""\d{1,4}(?:[.,]\d{1,3})?""")

/** Números com casas decimais encontrados no texto ("25.00", "3,883", "6.44"). */
fun numerosDecimais(texto: String): List<Double> =
    NUMERO.findAll(texto.replace(" ", ""))
        .map { it.value }
        .filter { it.contains('.') || it.contains(',') }
        .mapNotNull { it.replace(',', '.').toDoubleOrNull() }
        .filter { it > 0 }
        .toList()

/**
 * Lê o display da bomba. Procura três números em que total ≈ litros × preço.
 * Sem trio que feche, devolve o que der para supor (o maior número costuma ser o total).
 */
fun lerBomba(texto: String): LeituraBomba {
    val nums = numerosDecimais(texto).distinct()
    var melhor: Triple<Double, Double, Double>? = null
    var menorErro = Double.MAX_VALUE
    for (t in nums) for (l in nums) for (p in nums) {
        if (t == l || t == p || l == p) continue
        if (p !in 2.0..20.0 || l !in 0.1..100.0) continue
        val erro = abs(l * p - t) / t
        if (erro < 0.015 && erro < menorErro) {
            menorErro = erro
            melhor = Triple(t, l, p)
        }
    }
    melhor?.let { return LeituraBomba(it.first, it.second, it.third) }

    // Sem trio: tenta pelo menos o preço (entre 2 e 20 com 2 casas) e o total (o maior).
    val preco = nums.firstOrNull { it in 2.0..20.0 }
    val total = nums.filter { it != preco }.maxOrNull()
    return LeituraBomba(total, null, preco)
}

/**
 * Lê o hodômetro. Hodômetros mecânicos mostram a casa decimal no último dígito
 * (ex.: "073026" = 7.302,6 km). Usa o último km conhecido para decidir.
 */
fun lerHodometro(texto: String, ultimoKm: Int): Int? {
    val candidatos = Regex("""\d[\d .,]{2,9}\d""").findAll(texto)
        .map { it.value.filter(Char::isDigit) }
        .filter { it.length in 4..7 }
        .toList()
    if (candidatos.isEmpty()) return null
    val opcoes = candidatos.flatMap { d ->
        val n = d.toLong()
        listOf(n, n / 10)
    }.map { it.toInt() }.filter { it > 0 }
    if (ultimoKm <= 0) return opcoes.maxOrNull()
    // Prefere o valor logo acima do último km (a moto só anda pra frente), até 3.000 km depois.
    val validas = opcoes.filter { it >= ultimoKm && it - ultimoKm <= 3000 }
    return validas.minOrNull() ?: opcoes.minByOrNull { abs(it - ultimoKm) }
}

/** Confere se total, litros e preço batem entre si (tolerância de 1,5%). */
fun valoresBatem(total: Double?, litros: Double?, preco: Double?): Boolean? {
    if (total == null || litros == null || preco == null) return null
    return abs(litros * preco - total) / total < 0.015
}
