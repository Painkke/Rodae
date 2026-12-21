package com.painkke.rodae

import java.util.ArrayDeque

/**
 * Converte uma imagem pequena (já recortada na moto e reduzida) em pixel art
 * com as cores do app. Puro Kotlin, sem Android, para dar para testar.
 */

/** Cores que a moto pode usar (letra -> RGB). Mesmas letras da paleta dos sprites. */
val PALETA_FOTO: Map<Char, Int> = mapOf(
    'K' to 0x111111, 'W' to 0xFFFFFF, 'L' to 0xC9CED8, 'g' to 0x8A93A6, 'G' to 0x4A5468,
    'k' to 0x1B2238, 'B' to 0x1E3A6E, 'b' to 0x2B6CB0, 'c' to 0x3FA7C9, 'x' to 0xC0392B,
    'R' to 0xB23A1E, 'o' to 0xF2722B, 'O' to 0xC9521A, 'y' to 0xFFC94A, 'p' to 0xE8B931,
    'M' to 0x6B4A2B, 'e' to 0x2E9E6A, 'E' to 0x1E7A50, 'v' to 0x7A2E8E, 'w' to 0xFFF4DC,
)

private fun r(c: Int) = (c shr 16) and 0xFF
private fun g(c: Int) = (c shr 8) and 0xFF
private fun b(c: Int) = c and 0xFF

/** Distância entre cores, com pesos parecidos com o olho humano. */
fun distCor(a: Int, c: Int): Double {
    val dr = (r(a) - r(c)).toDouble()
    val dg = (g(a) - g(c)).toDouble()
    val db = (b(a) - b(c)).toDouble()
    return Math.sqrt(2 * dr * dr + 4 * dg * dg + 3 * db * db) / 3.0
}

fun corMaisProxima(cor: Int): Char = PALETA_FOTO.minByOrNull { distCor(cor and 0xFFFFFF, it.value) }!!.key

/**
 * pixels: cores ARGB, linha por linha, w × h.
 * 1. Descobre o fundo a partir das bordas (preenchendo por cores parecidas).
 * 2. Troca cada cor da moto pela cor mais próxima da paleta.
 * 3. Tira pontinhos soltos, contorna de azul-escuro e corta as sobras.
 */
fun pixelizar(pixels: IntArray, w: Int, h: Int): List<String> {
    require(pixels.size == w * h)
    val rgb = IntArray(pixels.size) { pixels[it] and 0xFFFFFF }

    // Cor média da borda
    val borda = mutableListOf<Int>()
    for (x in 0 until w) { borda += 0 * w + x; borda += (h - 1) * w + x }
    for (y in 0 until h) { borda += y * w; borda += y * w + w - 1 }
    val media = run {
        var sr = 0L; var sg = 0L; var sb = 0L
        borda.forEach { sr += r(rgb[it]); sg += g(rgb[it]); sb += b(rgb[it]) }
        val n = borda.size
        ((sr / n).toInt() shl 16) or ((sg / n).toInt() shl 8) or (sb / n).toInt()
    }

    // Preenche o fundo a partir das bordas
    val fundo = BooleanArray(pixels.size)
    val fila = ArrayDeque<Int>()
    borda.distinct().forEach { i ->
        if (distCor(rgb[i], media) < 60) { fundo[i] = true; fila.add(i) }
    }
    while (fila.isNotEmpty()) {
        val i = fila.poll()!!
        val x = i % w; val y = i / w
        for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
            val nx = x + dx; val ny = y + dy
            if (nx !in 0 until w || ny !in 0 until h) continue
            val j = ny * w + nx
            if (fundo[j]) continue
            if (distCor(rgb[j], rgb[i]) < 22 && distCor(rgb[j], media) < 95) {
                fundo[j] = true
                fila.add(j)
            }
        }
    }
    // Se o "fundo" engoliu quase tudo (ou nada sobrou), desiste de recortar.
    val frente = fundo.count { !it }
    if (frente < pixels.size * 0.08) fundo.fill(false)

    // Pontinhos soltos viram fundo
    val limpo = fundo.copyOf()
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        if (fundo[i]) continue
        val vizinhos = listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1)
            .count { (a, c) -> a in 0 until w && c in 0 until h && !fundo[c * w + a] }
        if (vizinhos == 0) limpo[i] = true
    }

    // Grade com 1 pixel de folga em volta para o contorno
    val W = w + 2; val H = h + 2
    val grade = Array(H) { CharArray(W) { '.' } }
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        if (!limpo[i]) grade[y + 1][x + 1] = corMaisProxima(rgb[i])
    }
    // Contorno azul-escuro
    val contorno = mutableListOf<Pair<Int, Int>>()
    for (y in 0 until H) for (x in 0 until W) {
        if (grade[y][x] != '.') continue
        val encosta = listOf(x - 1 to y, x + 1 to y, x to y - 1, x to y + 1)
            .any { (a, c) -> a in 0 until W && c in 0 until H && grade[c][a] != '.' }
        if (encosta) contorno += x to y
    }
    contorno.forEach { (x, y) -> grade[y][x] = 'k' }

    // Corta linhas e colunas vazias
    val linhas = grade.map { String(it) }
    val usadas = linhas.indices.filter { linhas[it].any { c -> c != '.' } }
    if (usadas.isEmpty()) return emptyList()
    val cortadas = linhas.subList(usadas.first(), usadas.last() + 1)
    val ini = cortadas.minOf { l -> l.indexOfFirst { it != '.' }.let { if (it < 0) W else it } }
    val fim = cortadas.maxOf { l -> l.indexOfLast { it != '.' } }
    return cortadas.map { it.substring(ini, fim + 1) }
}
