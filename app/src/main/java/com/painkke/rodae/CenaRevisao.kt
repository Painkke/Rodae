package com.painkke.rodae

import kotlin.math.abs
import kotlin.math.hypot

/*
 * Os desenhos da revisão, pixel por pixel: a moto no holofote com as peças em volta, uma peça de perto
 * e a conferência antes da viagem. Só conta, sem Android, para dar para testar no computador.
 */

private fun c(hex: Int): Int = hex or (0xFF shl 24)

/** A ordem dos desenhos na folha pecas.png: 8 por linha, cada um com 24 x 24 pontos. */
val ARTES_DAS_PECAS = listOf(
    "oleo", "corrente", "relacao", "correia", "oleo_trans", "freio", "pastilha", "fluido",
    "radiador", "pneu", "calibrador", "vela", "filtro", "filtro_oleo", "valvula", "bateria",
    "mecanico", "loja", "ferramentas", "farol", "gasolina", "manete",
)
const val ARTE_LADO = 24
private const val ARTES_POR_LINHA = 8

/** O desenho de cada peça. O dos freios muda com a moto: pastilha no disco, lona no tambor. */
fun arteDaPeca(id: String, perfil: PerfilMoto): String = when (id) {
    "freio", "freio_ok" -> if (perfil.discoFrente) "pastilha" else "freio"
    "pneus", "rodas" -> "pneu"
    "calibragem" -> "calibrador"
    "oleo_carda" -> "oleo_trans"
    "comandos" -> "manete"
    in ARTES_DAS_PECAS -> id
    else -> "ferramentas"
}

/** Onde fica cada peça no desenho de cada tipo de moto (pontos da arte de 128 x 96). */
fun pontosDaMoto(tipo: String): Map<String, Pair<Int, Int>> {
    fun p(
        motor: Pair<Int, Int>, corrente: Pair<Int, Int>, atras: Pair<Int, Int>, frente: Pair<Int, Int>, pneu: Pair<Int, Int>, vela: Pair<Int, Int>,
        filtro: Pair<Int, Int>, guidao: Pair<Int, Int>, radiador: Pair<Int, Int>, filtroOleo: Pair<Int, Int>, bateria: Pair<Int, Int>, farol: Pair<Int, Int>, tanque: Pair<Int, Int>,
    ) = mapOf(
        "oleo" to motor, "corrente" to corrente, "correia" to corrente, "relacao" to atras, "oleo_trans" to atras, "oleo_carda" to atras,
        "freio" to frente, "pneus" to pneu, "calibragem" to (frente.first to 90), "vela" to vela, "valvula" to (vela.first + 1 to vela.second - 5),
        "filtro" to filtro, "fluido" to guidao, "comandos" to guidao, "radiador" to radiador, "filtro_oleo" to filtroOleo, "bateria" to bateria,
        "farol" to farol, "gasolina" to tanque,
    )
    return when (tipo) {
        "scooter" -> p(52 to 81, 37 to 76, 20 to 83, 109 to 81, 122 to 67, 65 to 71, 28 to 59, 70 to 23, 88 to 53, 44 to 79, 40 to 38, 93 to 18, 20 to 52)
        "trail" -> p(57 to 67, 38 to 71, 20 to 75, 106 to 75, 123 to 64, 63 to 51, 46 to 45, 70 to 13, 82 to 44, 54 to 60, 44 to 32, 91 to 25, 72 to 36)
        "bigtrail" -> p(58 to 72, 40 to 75, 23 to 83, 106 to 79, 122 to 68, 73 to 61, 46 to 57, 72 to 25, 90 to 62, 66 to 68, 44 to 43, 103 to 38, 66 to 36)
        "esportiva" -> p(56 to 65, 37 to 69, 18 to 72, 104 to 75, 122 to 62, 71 to 55, 58 to 41, 80 to 26, 90 to 60, 62 to 72, 40 to 31, 106 to 37, 66 to 27)
        "custom" -> p(62 to 73, 38 to 75, 18 to 75, 106 to 75, 122 to 62, 60 to 55, 42 to 59, 70 to 14, 80 to 60, 68 to 68, 38 to 44, 97 to 29, 66 to 37)
        else -> p(61 to 69, 38 to 72, 17 to 70, 103 to 73, 120 to 60, 70 to 46, 45 to 45, 73 to 13, 82 to 50, 55 to 62, 30 to 30, 101 to 26, 66 to 28)
    }
}

/** Recorta o desenho [nome] da folha de peças. */
fun recortarArte(folha: IntArray, folhaW: Int, nome: String): IntArray {
    val i = ARTES_DAS_PECAS.indexOf(nome).coerceAtLeast(0)
    val x0 = i % ARTES_POR_LINHA * ARTE_LADO
    val y0 = i / ARTES_POR_LINHA * ARTE_LADO
    return IntArray(ARTE_LADO * ARTE_LADO) { folha[(y0 + it / ARTE_LADO) * folhaW + x0 + it % ARTE_LADO] }
}

/** Uma vaga em volta da moto: a peça, quantos gomos da barrinha estão acesos (0 a 8) e o estado. */
class Vaga(val arte: String, val gomos: Int, val estado: Estado)

/** Os gomos da barrinha. Quem ainda não venceu mostra pelo menos um. */
fun gomos(vida: Float, estado: Estado): Int = when (estado) {
    Estado.AGORA, Estado.FALTA_CONTAR -> 0
    else -> kotlin.math.ceil(vida * 8).toInt().coerceIn(1, 8)
}

/** Medidas da cena das peças, em pontos do desenho. As vagas ficam sempre dentro do miolo da tela. */
object CenaPecas {
    const val ESQ = Cena.X0 + 2
    const val DIR = Cena.X0 + 164
    const val TOPO = 30
    const val PASSO = 42
    const val VAGA_W = 30
    const val VAGA_H = 33
    fun alt(linhas: Int): Int = if (linhas <= 4) 206 else 248
    fun motoY(linhas: Int): Int = if (linhas <= 4) 70 else 91
}

private class Tela(val px: IntArray, val w: Int, val h: Int) {
    fun ret(x: Int, y: Int, l: Int, a: Int, cor: Int) {
        for (j in maxOf(0, y) until minOf(h, y + a)) for (i in maxOf(0, x) until minOf(w, x + l)) px[j * w + i] = cor
    }
}

private val PRETO = c(0x141A28)
private val CREME = c(0xFFF4DC)

/** Escurece a cena e deixa a luz só em volta dos [focos] (x, y e raio). */
fun holofote(px: IntArray, w: Int, h: Int, focos: List<Triple<Int, Int, Int>>) {
    for (y in 0 until h) for (x in 0 until w) {
        var f = 0f
        for ((fx, fy, r) in focos) f = maxOf(f, (1.55f - hypot((x - fx).toFloat(), (y - fy).toFloat()) / r).coerceIn(0f, 1f))
        val q = f * 3
        val i = (q.toInt() + if (q - q.toInt() > pontilhado(x, y)) 1 else 0).coerceAtMost(3)
        val p = px[y * w + x]
        fun k(s: Int): Int {
            val v = ((p shr s) and 0xFF).toFloat()
            val n = ((0x0E1524 shr s) and 0xFF).toFloat()
            val r = when (i) {
                0 -> v * .50f + n * .42f
                1 -> v * .68f + n * .26f
                2 -> v * .90f + n * .07f
                else -> v * 1.12f + when (s) { 16 -> 12f; 8 -> 9f; else -> 2f }
            }
            return r.toInt().coerceIn(0, 255) shl s
        }
        px[y * w + x] = (0xFF shl 24) or k(16) or k(8) or k(0)
    }
}

private fun Tela.luminaria(cx: Int, y0: Int) {
    ret(cx - 1, 0, 2, y0, c(0x0C121E))
    for (j in 0 until 11) {
        val l = 5 + j
        ret(cx - l, y0 + j, 2 * l, 1, PRETO); ret(cx - l + 1, y0 + j, 2 * l - 2, 1, c(0xF2722B))
        ret(cx - l + 1, y0 + j, 3, 1, c(0xFF9A55)); ret(cx + l - 4, y0 + j, 3, 1, c(0xB94A16))
    }
    ret(cx - 16, y0 + 11, 32, 1, PRETO); ret(cx - 10, y0 + 12, 20, 2, c(0xFFF3C4))
}

private val INTERROGACAO = listOf(".####.", "##..##", "....##", "...##.", "..##..", "......", "..##..")

private fun Tela.vaga(x: Int, y: Int, v: Vaga, arte: IntArray) {
    val (borda, brilho) = when (v.estado) {
        Estado.PERTO, Estado.OLHAR -> c(0xC9891F) to c(0xFFC94A)
        Estado.AGORA -> c(0xB94A16) to c(0xF2722B)
        else -> c(0x3A4C68) to c(0x4E6485)
    }
    ret(x + 1, y, 28, 33, PRETO); ret(x, y + 1, 30, 31, PRETO)
    ret(x + 1, y + 1, 28, 31, borda); ret(x + 1, y + 1, 28, 1, brilho); ret(x + 1, y + 1, 1, 31, brilho)
    ret(x + 3, y + 3, 24, 27, c(0x1A2538))
    if (v.estado == Estado.AGORA) {
        ret(x + 2, y + 2, 26, 1, brilho); ret(x + 2, y + 2, 1, 29, brilho); ret(x + 3, y + 3, 24, 27, c(0x3A2430))
    }
    colar(px, w, h, arte, ARTE_LADO, ARTE_LADO, x + 3, y + 2)
    ret(x + 3, y + 26, 24, 5, PRETO)
    val cheio = when (v.estado) { Estado.PERTO, Estado.OLHAR -> c(0xFFC94A); Estado.AGORA -> c(0xF2722B); else -> c(0x4FB57C) }
    for (i in 0 until 8) ret(x + 3 + i * 3, y + 27, 2, 3, if (i < v.gomos) cheio else c(0x34415A))
    if (v.estado == Estado.FALTA_CONTAR) {
        ret(x + 18, y + 3, 9, 9, PRETO)
        carimbar(px, w, h, INTERROGACAO, mapOf('#' to c(0xFFC94A)), x + 20, y + 4)
    }
}

/** A moto na plataforma, com a luz em volta dela. É o fundo da cena das peças, que muda pouco. */
fun montarHolofote(fundo: IntArray, linhas: Int, moto: IntArray, motoW: Int, motoH: Int): IntArray {
    val h = CenaPecas.alt(linhas)
    val y = CenaPecas.motoY(linhas)
    val px = fundo.copyOf()
    colar(px, Cena.LARG, h, moto, motoW, motoH, Cena.MOTO_X, y)
    holofote(px, Cena.LARG, h, listOf(Triple(Cena.X0 + 98, y + 40, 62), Triple(Cena.X0 + 98, 20, 30)))
    Tela(px, Cena.LARG, h).luminaria(Cena.X0 + 96, 3)
    return px
}

/**
 * As vagas em volta da moto e o fio que liga a escolhida ao lugar dela. [escolhida]: lado (0 esquerda,
 * 1 direita) e linha; [alvo]: o ponto da peça no desenho da moto.
 */
fun montarPecas(
    base: IntArray, linhas: Int, esq: List<Vaga>, dir: List<Vaga>, escolhida: Pair<Int, Int>?, alvo: Pair<Int, Int>?, arte: (String) -> IntArray,
): IntArray {
    val w = Cena.LARG
    val h = CenaPecas.alt(linhas)
    val px = base.copyOf()
    val t = Tela(px, w, h)
    if (escolhida != null && alvo != null) {
        val (lado, linha) = escolhida
        val ax = Cena.MOTO_X + alvo.first
        val ay = CenaPecas.motoY(linhas) + alvo.second
        val cy = CenaPecas.TOPO + linha * CenaPecas.PASSO + 15
        val vx = if (lado == 0) ax - 4 else ax + 4
        val x0 = if (lado == 0) CenaPecas.ESQ + 31 else vx
        val x1 = if (lado == 0) vx else CenaPecas.DIR - 1
        for ((esp, cor) in listOf(1 to PRETO, 0 to CREME)) {
            t.ret(x0, cy - esp, x1 - x0, 2 * esp + 1, cor)
            t.ret(vx - esp, minOf(cy, ay), 2 * esp + 1, abs(ay - cy), cor)
        }
        for (y in ay - 10..ay + 10) for (x in ax - 10..ax + 10) {
            if (x !in 0 until w || y !in 0 until h) continue
            val q = hypot((x - ax).toFloat(), (y - ay).toFloat())
            if (q >= 7.4f && q < 8.6f) px[y * w + x] = CREME else if (q >= 6.4f && q < 9.6f) px[y * w + x] = PRETO
        }
    }
    listOf(esq to CenaPecas.ESQ, dir to CenaPecas.DIR).forEachIndexed { lado, (lista, x) ->
        lista.forEachIndexed { i, v ->
            val y = CenaPecas.TOPO + i * CenaPecas.PASSO
            t.vaga(x, y, v, arte(v.arte))
            if (escolhida == lado to i) {
                t.ret(x + 1, y + 1, 28, 2, CREME); t.ret(x + 1, y + 1, 2, 31, CREME)
                t.ret(x + 1, y + 30, 28, 2, CREME); t.ret(x + 27, y + 1, 2, 31, CREME)
            }
        }
    }
    return px
}

/** Medidas da peça vista de perto: metade dos pontos, cada um do dobro do tamanho. */
object CenaPerto {
    const val W = Cena.LARG / 2
    const val H = 74
    const val ALT = H * 2
}

/** A moto na oficina de perto, com a luz na peça que fica em [ponto]. */
fun montarPerto(fundo: IntArray, moto: IntArray, motoW: Int, motoH: Int, ponto: Pair<Int, Int>): IntArray {
    val w = Cena.LARG
    val h = Cena.OFICINA_ALT
    val px = fundo.copyOf()
    colar(px, w, h, moto, motoW, motoH, Cena.MOTO_X, Cena.OFICINA_MOTO_Y)
    val fx = Cena.MOTO_X + ponto.first
    val fy = Cena.OFICINA_MOTO_Y + ponto.second
    holofote(px, w, h, listOf(Triple(fx, fy, 34)))
    val x0 = (fx - CenaPerto.W / 2).coerceIn(0, w - CenaPerto.W)
    val y0 = (fy - CenaPerto.H / 2 - 5).coerceIn(0, h - CenaPerto.H)
    return IntArray(CenaPerto.W * 2 * CenaPerto.ALT) { i ->
        val x = i % w
        val y = i / w
        val cor = px[(y0 + y / 2) * w + x0 + x / 2]
        // O alto escurece para o título dar para ler
        val f = (1.25f - y / 44f).coerceIn(0f, 1f)
        val p = pontilhado(x, y)
        if (f * .95f > p) c(0x121A29) else if (f * 1.6f > p) misturar(cor, c(0x121A29), .58f) else cor
    }
}

/** A moto na oficina, com a luz nos lugares que se conferem neste passo. */
fun montarConferencia(fundo: IntArray, moto: IntArray, motoW: Int, motoH: Int, pontos: List<Pair<Int, Int>>): IntArray {
    val px = fundo.copyOf()
    colar(px, Cena.LARG, Cena.OFICINA_ALT, moto, motoW, motoH, Cena.MOTO_X, Cena.OFICINA_MOTO_Y)
    holofote(px, Cena.LARG, Cena.OFICINA_ALT, pontos.map { Triple(Cena.MOTO_X + it.first, Cena.OFICINA_MOTO_Y + it.second, 24) })
    return px
}

/** A moto inteira na oficina, com a luz em cima dela. */
fun montarRetrato(fundo: IntArray, moto: IntArray, motoW: Int, motoH: Int): IntArray {
    val px = fundo.copyOf()
    colar(px, Cena.LARG, Cena.OFICINA_ALT, moto, motoW, motoH, Cena.MOTO_X, Cena.OFICINA_MOTO_Y)
    holofote(px, Cena.LARG, Cena.OFICINA_ALT, listOf(Triple(Cena.X0 + 98, Cena.OFICINA_MOTO_Y + 50, 74)))
    return px
}

/** Medidas da estrada com o sol nascendo, de quando a moto está pronta. */
object CenaNascer {
    const val ALT = 128
    const val MOTO_Y = 24
}

/** A moto na estrada, com a sombra no asfalto. */
fun montarPronta(fundo: IntArray, moto: IntArray, motoW: Int, motoH: Int): IntArray {
    val w = Cena.LARG
    val px = fundo.copyOf()
    val cx = Cena.MOTO_X + 62
    val cy = CenaNascer.MOTO_Y + 93
    for (y in cy - 5..cy + 5) for (x in cx - 60..cx + 60) {
        if (y in 0 until CenaNascer.ALT && hypot((x - cx) / 60f, (y - cy) / 5f) < 1f && pontilhado(x, y) < .8f) px[y * w + x] = c(0x1C2130)
    }
    colar(px, w, CenaNascer.ALT, moto, motoW, motoH, Cena.MOTO_X, CenaNascer.MOTO_Y)
    return px
}

/** A moto vista de cima, no começo da estrada da revisão. */
val MOTO_DE_CIMA = listOf(
    "...kkk...", "...krk...", "...kGk...", "..kbbbk..", "..kbbbk..", ".kkoookk.", "kBkooookk", "kBowoooBk",
    "kBooooOBk", ".kkoOOkk.", "kSSkkkSSk", ".kkbbbkk.", "...kyk...", "...kGk...", "...kGk...", "....k....",
)
