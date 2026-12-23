package com.painkke.rodae

/*
 * Monta a cena da garagem, pixel por pixel: o fundo (parede, ferramentas, piso), o mapa na parede,
 * a moto da pessoa e o que ela já conquistou (troféus, medalhas e fotos do diário).
 * Só conta, sem Android, para dar para testar no computador.
 */

/** Medidas da cena, em pixels do desenho. O fundo é mais largo que a tela: o miolo de [MIOLO] sempre aparece. */
object Cena {
    const val LARG = 264
    const val ALT = 276
    const val MIOLO = 196
    const val X0 = 34
    const val MAPA_X = X0 + 39
    const val MAPA_Y = 34
    const val MAPA_W = 119
    const val MAPA_H = 130
    const val MOTO_X = X0 + 34
    const val MOTO_Y = 161
    /** Tela da revisão: a moto na plataforma, sem o mapa. */
    const val OFICINA_ALT = 158
    const val OFICINA_MOTO_Y = 38
    /** Foto do diário pendurada: tamanho da imagem dentro da moldura branca. */
    const val FOTO_W = 11
    const val FOTO_H = 9
}

private fun c(hex: Int): Int = hex or (0xFF shl 24)

private val CORES_CENA = mapOf(
    'k' to c(0x141A28), 'y' to c(0xFFC94A), 'Y' to c(0xC9891F), 'w' to c(0xFFF4DC), 'M' to c(0xA66A3C),
    's' to c(0xDDE3EA), 'S' to c(0x98A3B3), 'o' to c(0xF2722B), 'B' to c(0x3F5B86), 'c' to c(0xCFE3F5), 'r' to c(0xD8402F),
)

private val TROFEU = listOf(
    "..kkkkkkkkkkkk..", ".kkyyyyyyyyyykk.", "k.kywyyyyyyYYk.k", "k.kywyyyyyyYYk.k", "k.kywyyyyyyYYk.k", ".kkywyyyyyyYYkk.",
    "..kyywyyyyYYYk..", "...kyyyyyYYYk...", "....kyyyYYYk....", ".....kyyYYk.....", "......kyYk......", "......kyYk......",
    ".....kyyYYk.....", "....kkkkkkkk....", "....kMMMMMMk....", "....kkkkkkkk....",
)
private val TROFEU_PRATA = TROFEU.map { it.replace('y', 's').replace('Y', 'S') }

private val CAMERA_CENA = listOf(
    "....kkkkkk......", "...kwwwwwwk.kkk.", ".kkkkkkkkkkkkrkk", "kwwwwwwwwwwwwwwk", "kwwwwkkkkkwwwyyk", "koookkBBBkkooook",
    "koookBcBBBkooook", "koookBBBBBkooook", "koookkBBBkkooook", "kwwwwkkkkkwwwwwk", "kwwwwwwwwwwwwwwk", ".kkkkkkkkkkkkkk.",
)

/** Medalha pendurada: a fita ('f') muda de cor. */
private val MEDALHA_CENA = listOf(
    ".fwff..", ".fwff..", ".fwff..", ".fwff..", ".fwff..", ".fwff..", ".kkkk..", "kyyyyk.", "kyyyyk.", "kYYYYk.", "kYYYYk.", ".kkkk..",
)
private val FITAS = intArrayOf(c(0xF2722B), c(0x2B6CB0), c(0x3FA06A), c(0xD8402F))

private fun prateleira(px: IntArray, w: Int, h: Int, x: Int, y: Int, larg: Int) {
    fun ret(x0: Int, y0: Int, l: Int, a: Int, cor: Int) { for (j in y0 until y0 + a) for (i in x0 until x0 + l) if (i in 0 until w && j in 0 until h) px[j * w + i] = cor }
    ret(x, y, larg, 1, c(0xC08A58)); ret(x, y + 1, larg, 3, c(0x9A6638)); ret(x, y + 4, larg, 1, c(0x5E3B20))
    ret(x + 4, y + 5, 2, 4, c(0x5E3B20)); ret(x + larg - 6, y + 5, 2, 4, c(0x5E3B20))
}

/** Foto do diário numa moldura branca, com alfinete. [foto] tem [Cena.FOTO_W] x [Cena.FOTO_H] pixels. */
private fun pendurarFoto(px: IntArray, w: Int, h: Int, x: Int, y: Int, foto: IntArray, alfinete: Boolean) {
    val fw = Cena.FOTO_W + 4
    val fh = Cena.FOTO_H + 6
    for (j in 0 until fh) for (i in 0 until fw) {
        val borda = i == 0 || j == 0 || i == fw - 1 || j == fh - 1
        val dentro = i in 2 until 2 + Cena.FOTO_W && j in 2 until 2 + Cena.FOTO_H
        val cor = when { borda -> c(0x141A28); dentro -> foto[(j - 2) * Cena.FOTO_W + i - 2]; else -> c(0xFFF9E8) }
        if (x + i in 0 until w && y + j in 0 until h) px[(y + j) * w + x + i] = cor
    }
    if (alfinete) for (j in -1..1) for (i in 0..2) px[(y + j) * w + x + fw / 2 - 1 + i] = c(0xD8402F)
}

/** Escurece e esfria a cor (garagem à noite). */
private fun penumbra(cor: Int, f: Float): Int {
    val r = (((cor shr 16) and 0xFF) * f * 0.96f).toInt()
    val g = (((cor shr 8) and 0xFF) * f).toInt()
    val b = ((cor and 0xFF) * f * 1.14f + 6).toInt()
    return c((r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255))
}

/** Escurece um desenho inteiro para o modo noturno. */
fun escurecer(px: IntArray, f: Float) { for (i in px.indices) px[i] = penumbra(px[i], f) }

/** Cola um desenho com transparência em cima do outro. */
fun colar(px: IntArray, w: Int, h: Int, fig: IntArray, fw: Int, fh: Int, x: Int, y: Int, luz: Float = 1f) {
    for (j in 0 until fh) for (i in 0 until fw) {
        val cor = fig[j * fw + i]
        if ((cor ushr 24) < 128 || x + i !in 0 until w || y + j !in 0 until h) continue
        px[(y + j) * w + x + i] = if (luz < 1f) penumbra(cor or (0xFF shl 24), luz) else cor or (0xFF shl 24)
    }
}

/**
 * A garagem pronta. [medalhas] é quantas conquistas a pessoa já tem: a prateleira começa vazia, ganha
 * medalhas, depois um troféu, e por fim uma prateleira nova só de troféus. [fotos] são as últimas do diário.
 */
fun montarGaragem(fundo: IntArray, mapa: DesenhoMapa, moto: IntArray, motoW: Int, motoH: Int, medalhas: Int, fotos: List<IntArray>, noite: Boolean): IntArray {
    val w = Cena.LARG
    val h = Cena.ALT
    val px = fundo.copyOf()
    colar(px, w, h, mapa.px, mapa.vista.w, mapa.vista.h, Cena.MAPA_X, Cena.MAPA_Y, if (noite) 0.74f else 1f)

    // Os enfeites são pintados numa folha à parte, para à noite escurecerem juntos
    val folha = IntArray(w * h)
    val x0 = Cena.X0
    fun medalha(i: Int, x: Int) = carimbar(folha, w, h, MEDALHA_CENA, CORES_CENA + mapOf('f' to FITAS[i % FITAS.size]), x, 60)
    when {
        medalhas >= 6 -> {
            prateleira(folha, w, h, x0 + 1, 47, 32)
            carimbar(folha, w, h, TROFEU, CORES_CENA, x0 + 1, 31)
            if (medalhas >= 9) carimbar(folha, w, h, TROFEU_PRATA, CORES_CENA, x0 + 17, 31)
            for (i in 0 until 4) medalha(i, x0 + 3 + i * 7)
        }
        medalhas >= 3 -> {
            carimbar(folha, w, h, TROFEU, CORES_CENA, x0 + 2, 56)
            for (i in 0 until minOf(2, medalhas - 2)) medalha(i, x0 + 19 + i * 7)
        }
        else -> for (i in 0 until medalhas) medalha(i, x0 + 9 + i * 9)
    }
    if (fotos.isEmpty()) carimbar(folha, w, h, CAMERA_CENA, CORES_CENA, x0 + 9, 110)
    else {
        carimbar(folha, w, h, CAMERA_CENA, CORES_CENA, x0 + 1, 110)
        pendurarFoto(folha, w, h, x0 + 18, 107, fotos[0], false)
        val lugares = listOf(Cena.MAPA_X + 4 to Cena.MAPA_Y + 6, Cena.MAPA_X + 21 to Cena.MAPA_Y + 26, Cena.MAPA_X + 3 to Cena.MAPA_Y + 28)
        fotos.drop(1).take(3).forEachIndexed { i, f -> pendurarFoto(folha, w, h, lugares[i].first, lugares[i].second, f, true) }
    }
    colar(px, w, h, folha, w, h, 0, 0, if (noite) 0.76f else 1f)
    colar(px, w, h, moto, motoW, motoH, Cena.MOTO_X, Cena.MOTO_Y, if (noite) 0.84f else 1f)
    return px
}

/** A moto na plataforma, com um alfinete numerado em cada peça. [pontos]: número, pixel na moto e se está vencendo. */
fun montarOficina(fundo: IntArray, moto: IntArray, motoW: Int, motoH: Int, pontos: List<Triple<Int, Pair<Int, Int>, Boolean>>, noite: Boolean): IntArray {
    val w = Cena.LARG
    val h = Cena.OFICINA_ALT
    val px = fundo.copyOf()
    colar(px, w, h, moto, motoW, motoH, Cena.MOTO_X, Cena.OFICINA_MOTO_Y, if (noite) 0.84f else 1f)
    val aviso = CORES_MAPA + mapOf('o' to c(0xFFC94A), 'O' to c(0xC9891F))
    pontos.forEach { (n, p, alerta) -> alfinete(px, w, h, n, Cena.MOTO_X + p.first, Cena.OFICINA_MOTO_Y + p.second, if (alerta) aviso else CORES_MAPA) }
    return px
}

/** Parede de tábuas com um quadro em volta do mapa (tela do plano). Devolve as cores e o tamanho total. */
fun montarQuadro(mapa: DesenhoMapa, topo: Int, lado: Int, base: Int, noite: Boolean): Triple<IntArray, Int, Int> {
    val e = 4
    val w = mapa.vista.w + 2 * (lado + e)
    val h = mapa.vista.h + topo + 2 * e + base
    val px = IntArray(w * h)
    for (y in 0 until h) for (x in 0 until w) {
        val t = x % 15
        var cor = when (t) { 0 -> c(0x202E42); 1 -> c(0x37495F); else -> c(0x2C3D55) }
        if ((1f - y / 14f) * 0.8f > pontilhado(x, y)) cor = c(0x121A29)
        px[y * w + x] = if (noite) penumbra(cor, 0.62f) else cor
    }
    fun ret(x0: Int, y0: Int, l: Int, a: Int, cor: Int) { for (j in y0 until y0 + a) for (i in x0 until x0 + l) if (i in 0 until w && j in 0 until h) px[j * w + i] = if (noite) penumbra(cor, 0.72f) else cor }
    val qw = mapa.vista.w + 2 * e
    val qh = mapa.vista.h + 2 * e
    ret(lado + 2, topo + 3, qw, qh, c(0x151E2D))
    ret(lado, topo, qw, qh, c(0x141A28)); ret(lado + 1, topo + 1, qw - 2, qh - 2, c(0x8A5A34))
    ret(lado + 1, topo + 1, qw - 2, 1, c(0xB67C4C)); ret(lado + 1, topo + 1, 1, qh - 2, c(0xB67C4C))
    ret(lado + 1, topo + qh - 2, qw - 2, 1, c(0x5E3B20)); ret(lado + qw - 2, topo + 1, 1, qh - 2, c(0x5E3B20))
    ret(lado + 3, topo + 3, qw - 6, qh - 6, c(0x4A2E18))
    colar(px, w, h, mapa.px, mapa.vista.w, mapa.vista.h, lado + e, topo + e, if (noite) 0.8f else 1f)
    return Triple(px, w, h)
}
