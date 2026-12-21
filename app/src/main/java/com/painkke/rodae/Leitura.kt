package com.painkke.rodae

import kotlin.math.abs
import kotlin.math.pow

/** O que o app conseguiu ler da foto da bomba. Qualquer campo pode faltar. */
data class LeituraBomba(val total: Double?, val litros: Double?, val preco: Double?)

/**
 * Corrige letras que o leitor costuma confundir com números em displays de LED
 * e hodômetros (O→0, I→1, S→5, B→8...). Só mexe em "palavras" que já têm algum dígito.
 */
fun normalizar(texto: String): String =
    texto.split(Regex("""(?<=\s)|(?=\s)""")).joinToString("") { tok ->
        if (tok.any(Char::isDigit) && tok.length <= 12) {
            tok.map {
                when (it) {
                    'O', 'o', 'D', 'Q' -> '0'
                    'I', 'l', '|', 'i', '!' -> '1'
                    'S', 's' -> '5'
                    'B' -> '8'
                    'Z', 'z' -> '2'
                    'G' -> '6'
                    else -> it
                }
            }.joinToString("")
        } else tok
    }

/** Um número lido e as formas possíveis dele (o ponto decimal some com frequência no LED). */
private data class Candidato(val token: Int, val valor: Double, val casas: Int, val explicito: Boolean)

private fun candidatos(texto: String): List<Candidato> {
    val out = mutableListOf<Candidato>()
    Regex("""\d+(?:[.,]\d+)?""").findAll(normalizar(texto)).forEachIndexed { i, m ->
        val s = m.value
        val sep = s.indexOfFirst { it == '.' || it == ',' }
        if (sep >= 0) {
            s.replace(',', '.').toDoubleOrNull()?.let { out += Candidato(i, it, s.length - sep - 1, true) }
        }
        val d = s.filter(Char::isDigit)
        if (d.length in 2..6) {
            val n = d.toLong().toDouble()
            for (k in 0..3) {
                if (k >= d.length) break
                out += Candidato(i, n / 10.0.pow(k), k, false)
            }
        }
    }
    return out.filter { it.valor > 0 }
}

/**
 * Lê o display da bomba: procura três números diferentes em que total ≈ litros × preço.
 * Funciona mesmo se o leitor perder o ponto decimal ("2500", "3883", "644").
 */
fun lerBomba(texto: String): LeituraBomba {
    val c = candidatos(texto)
    val precos = c.filter { it.valor in 2.0..20.0 && it.casas in 2..3 }
    val litros = c.filter { it.valor in 0.05..120.0 && it.casas in 1..3 }
    val totais = c.filter { it.valor in 1.0..3000.0 && it.casas in 0..2 }
    var melhor: Triple<Candidato, Candidato, Candidato>? = null
    var melhorNota = Double.MAX_VALUE
    for (p in precos) for (l in litros) {
        if (l.token == p.token) continue
        val esperado = l.valor * p.valor
        for (t in totais) {
            if (t.token == p.token || t.token == l.token) continue
            val erro = abs(esperado - t.valor) / t.valor
            if (erro > 0.015) continue
            // Prefere números com ponto lido de verdade e o formato comum (R$ 2 casas, litros 3).
            var nota = erro
            listOf(t, l, p).forEach { if (!it.explicito) nota += 0.002 }
            if (t.casas != 2) nota += 0.001
            if (l.casas != 3) nota += 0.001
            if (nota < melhorNota) {
                melhorNota = nota
                melhor = Triple(t, l, p)
            }
        }
    }
    melhor?.let { return LeituraBomba(it.first.valor, it.second.valor, it.third.valor) }

    // Sem trio que feche: devolve só o preço, se houver um com ponto e cara de preço.
    val preco = c.firstOrNull { it.explicito && it.valor in 2.0..20.0 && it.casas == 2 }?.valor
    return LeituraBomba(null, null, preco)
}

/**
 * Lê o hodômetro. Hodômetros mecânicos mostram a casa decimal no último dígito
 * (ex.: "073026" = 7.302,6 km). Usa o último km conhecido para decidir.
 */
fun lerHodometro(texto: String, ultimoKm: Int): Int? {
    val norm = normalizar(texto)
    val grupos = Regex("""\d[\d .,]{2,10}\d""").findAll(norm)
        .map { it.value.filter(Char::isDigit) }
        .filter { it.length in 4..7 }
        .toList()
    if (grupos.isEmpty()) return null
    val opcoes = grupos.flatMap { d -> val n = d.toLong(); listOf(n, n / 10) }
        .map { it.toInt() }.filter { it > 0 }
    if (ultimoKm <= 0) return opcoes.maxOrNull()
    // A moto só anda pra frente: prefere o menor valor acima do último km, até 3.000 km depois.
    val validas = opcoes.filter { it >= ultimoKm && it - ultimoKm <= 3000 }
    return validas.minOrNull() ?: opcoes.minByOrNull { abs(it - ultimoKm) }
}

/** Confere se total, litros e preço batem entre si (tolerância de 1,5%). */
fun valoresBatem(total: Double?, litros: Double?, preco: Double?): Boolean? {
    if (total == null || litros == null || preco == null) return null
    return abs(litros * preco - total) / total < 0.015
}
