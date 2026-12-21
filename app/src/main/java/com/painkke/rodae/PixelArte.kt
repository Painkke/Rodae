package com.painkke.rodae

import java.util.ArrayDeque

/**
 * Converte uma imagem pequena (já recortada na moto e reduzida) em pixel art.
 * Puro Kotlin, sem Android, para dar para testar.
 *
 * Resultado: linhas de letras. 'K' é o contorno; '0'..'9' são as cores tiradas da própria foto
 * (guardadas em [SpriteMoto.cores]), deixadas um pouco mais vivas para ficar com cara de jogo.
 */
data class SpriteMoto(val rows: List<String>, val cores: Map<Char, Int>)

private fun r(c: Int) = (c shr 16) and 0xFF
private fun g(c: Int) = (c shr 8) and 0xFF
private fun b(c: Int) = c and 0xFF
private fun rgb(r: Int, g: Int, b: Int) = (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)

/** Distância entre cores, com pesos parecidos com o olho humano. */
fun distCor(a: Int, c: Int): Double {
    val dr = (r(a) - r(c)).toDouble()
    val dg = (g(a) - g(c)).toDouble()
    val db = (b(a) - b(c)).toDouble()
    return Math.sqrt(2 * dr * dr + 4 * dg * dg + 3 * db * db) / 3.0
}

private fun luminancia(c: Int) = 0.3 * r(c) + 0.59 * g(c) + 0.11 * b(c)

/** Deixa a cor mais saturada e um pouco mais clara (pixel art costuma ser mais viva que foto). */
fun avivar(c: Int): Int {
    val rf = r(c) / 255.0; val gf = g(c) / 255.0; val bf = b(c) / 255.0
    val max = maxOf(rf, gf, bf); val min = minOf(rf, gf, bf)
    var l = (max + min) / 2
    var s = if (max == min) 0.0 else if (l > 0.5) (max - min) / (2 - max - min) else (max - min) / (max + min)
    val h = when {
        max == min -> 0.0
        max == rf -> ((gf - bf) / (max - min) + (if (gf < bf) 6 else 0)) / 6
        max == gf -> ((bf - rf) / (max - min) + 2) / 6
        else -> ((rf - gf) / (max - min) + 4) / 6
    }
    s = (s * 1.6).coerceAtMost(1.0)
    l = ((l - 0.5) * 1.15 + 0.5 + 0.05).coerceIn(0.0, 1.0)
    if (s == 0.0) { val v = (l * 255).toInt(); return rgb(v, v, v) }
    val q = if (l < 0.5) l * (1 + s) else l + s - l * s
    val p = 2 * l - q
    fun canal(t0: Double): Int {
        var t = t0
        if (t < 0) t += 1.0
        if (t > 1) t -= 1.0
        val v = when {
            t < 1.0 / 6 -> p + (q - p) * 6 * t
            t < 1.0 / 2 -> q
            t < 2.0 / 3 -> p + (q - p) * (2.0 / 3 - t) * 6
            else -> p
        }
        return (v * 255).toInt()
    }
    return rgb(canal(h + 1.0 / 3), canal(h), canal(h - 1.0 / 3))
}

/**
 * pixels: cores ARGB, linha por linha, w × h.
 * 1. Descobre o fundo a partir das bordas (e buracos da mesma cor, como dentro das rodas).
 * 2. Agrupa as cores da moto em até [nCores] cores (k-médias) e suaviza pontinhos.
 * 3. Contorna de preto e corta as sobras.
 */
fun pixelizar(pixels: IntArray, w: Int, h: Int, nCores: Int = 6): SpriteMoto {
    require(pixels.size == w * h)
    val cor = IntArray(pixels.size) { pixels[it] and 0xFFFFFF }

    // Cor média da borda
    val borda = LinkedHashSet<Int>()
    for (x in 0 until w) { borda += x; borda += (h - 1) * w + x }
    for (y in 0 until h) { borda += y * w; borda += y * w + w - 1 }
    val media = run {
        var sr = 0L; var sg = 0L; var sb = 0L
        borda.forEach { sr += r(cor[it]); sg += g(cor[it]); sb += b(cor[it]) }
        val n = borda.size
        rgb((sr / n).toInt(), (sg / n).toInt(), (sb / n).toInt())
    }

    // Preenche o fundo a partir das bordas
    val fundo = BooleanArray(pixels.size)
    val fila = ArrayDeque<Int>()
    borda.forEach { i -> if (distCor(cor[i], media) < 60) { fundo[i] = true; fila.add(i) } }
    while (fila.isNotEmpty()) {
        val i = fila.poll()!!
        val x = i % w; val y = i / w
        for ((dx, dy) in VIZ4) {
            val nx = x + dx; val ny = y + dy
            if (nx !in 0 until w || ny !in 0 until h) continue
            val j = ny * w + nx
            if (!fundo[j] && distCor(cor[j], cor[i]) < 22 && distCor(cor[j], media) < 95) {
                fundo[j] = true
                fila.add(j)
            }
        }
    }
    // Buracos com a cor do fundo (dentro das rodas, entre peças)
    for (i in cor.indices) if (!fundo[i] && distCor(cor[i], media) < 30) fundo[i] = true
    // Se o "fundo" engoliu quase tudo, desiste de recortar.
    if (fundo.count { !it } < pixels.size * 0.08) fundo.fill(false)
    // Pontinhos soltos viram fundo
    for (y in 0 until h) for (x in 0 until w) {
        val i = y * w + x
        if (fundo[i]) continue
        val vizinhos = VIZ4.count { (dx, dy) ->
            val nx = x + dx; val ny = y + dy
            nx in 0 until w && ny in 0 until h && !fundo[ny * w + nx]
        }
        if (vizinhos == 0) fundo[i] = true
    }

    val frente = cor.indices.filter { !fundo[it] }
    if (frente.isEmpty()) return SpriteMoto(emptyList(), emptyMap())

    // k-médias: começa pela cor do meio e vai pegando as mais diferentes (assim não perde o azul, o vermelho...)
    val cores = frente.map { cor[it] }
    val centros = mutableListOf(cores.sortedBy { luminancia(it) }[cores.size / 2])
    while (centros.size < nCores.coerceAtMost(cores.distinct().size)) {
        centros += cores.maxByOrNull { c -> centros.minOf { distCor(c, it) } }!!
    }
    val grupo = IntArray(pixels.size) { -1 }
    repeat(8) {
        frente.forEach { i -> grupo[i] = centros.indices.minByOrNull { distCor(cor[i], centros[it]) }!! }
        for (k in centros.indices) {
            var sr = 0L; var sg = 0L; var sb = 0L; var n = 0
            frente.forEach { i -> if (grupo[i] == k) { sr += r(cor[i]); sg += g(cor[i]); sb += b(cor[i]); n++ } }
            if (n > 0) centros[k] = rgb((sr / n).toInt(), (sg / n).toInt(), (sb / n).toInt())
        }
    }

    // Suaviza: se a maioria em volta (5 de 9) é de outra cor, troca. Duas passadas.
    repeat(2) {
        val novo = grupo.copyOf()
        frente.forEach { i ->
            val x = i % w; val y = i / w
            val conta = IntArray(centros.size)
            for (dy in -1..1) for (dx in -1..1) {
                val nx = x + dx; val ny = y + dy
                if (nx in 0 until w && ny in 0 until h) {
                    val gj = grupo[ny * w + nx]
                    if (gj >= 0) conta[gj]++
                }
            }
            val maior = conta.indices.maxByOrNull { conta[it] }!!
            if (conta[maior] >= 5 && maior != grupo[i]) novo[i] = maior
        }
        novo.copyInto(grupo)
    }

    // Grade com 1 pixel de folga para o contorno
    val W = w + 2; val H = h + 2
    val grade = Array(H) { CharArray(W) { '.' } }
    frente.forEach { i -> grade[i / w + 1][i % w + 1] = '0' + grupo[i] }
    val contorno = mutableListOf<Pair<Int, Int>>()
    for (y in 0 until H) for (x in 0 until W) {
        if (grade[y][x] != '.') continue
        val encosta = VIZ4.any { (dx, dy) ->
            val a = x + dx; val c = y + dy
            a in 0 until W && c in 0 until H && grade[c][a] != '.' && grade[c][a] != 'K'
        }
        if (encosta) contorno += x to y
    }
    contorno.forEach { (x, y) -> grade[y][x] = 'K' }

    // Corta linhas e colunas vazias
    val linhas = grade.map { String(it) }.filter { l -> l.any { it != '.' } }
    val ini = linhas.minOf { l -> l.indexOfFirst { it != '.' } }
    val fim = linhas.maxOf { l -> l.indexOfLast { it != '.' } }
    val paleta = centros.indices.associate { ('0' + it) to avivar(centros[it]) } + ('K' to 0x111111)
    return SpriteMoto(linhas.map { it.substring(ini, fim + 1) }, paleta)
}

private val VIZ4 = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
