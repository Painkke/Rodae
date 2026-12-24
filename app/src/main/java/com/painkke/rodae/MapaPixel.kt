package com.painkke.rodae

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/*
 * O mapa em pixel do Rodaê: desenha o estado (mata, cerrado, serras, rio barrento e mar), acende os
 * municípios já visitados e risca a rota da viagem. É só conta, sem Android, para dar para testar no
 * computador. Os dados (IBGE e Natural Earth) vêm de res/raw/mapa_ap.txt.
 *
 * As texturas ficam presas ao chão, e não à tela: quando o mapa anda junto com a moto, as árvores
 * andam com ele em vez de "ferver".
 */

class MunicipioMapa(val nome: String, val sede: Ponto, val aneis: List<IntArray>)

/** Dados de um estado. As coordenadas dos anéis e linhas são lon,lat,lon,lat… em milésimos de grau. */
class DadosMapa(
    val nome: String,
    val uf: String,
    val capital: String,
    private val lon0: Double,
    private val lat0: Double,
    private val lon1: Double,
    private val lat1: Double,
    val costa: List<IntArray>,
    val municipios: List<MunicipioMapa>,
    val rios: List<IntArray>,
    val serras: List<Ponto>,
    val vias: List<IntArray>,
) {
    /** O mapa em pixel serve para esses pontos? (Fora da região dele, o app usa o mapa de ruas.) */
    fun cobre(pontos: List<Ponto>): Boolean = pontos.isNotEmpty() && pontos.all { it.lon in lon0..lon1 && it.lat in lat0..lat1 }

    /** Os cantos do estado (para enquadrar o mapa inteiro). */
    val cantos: List<Ponto> by lazy {
        var x0 = Int.MAX_VALUE; var x1 = Int.MIN_VALUE; var y0 = Int.MAX_VALUE; var y1 = Int.MIN_VALUE
        municipios.forEach { m -> m.aneis.forEach { a -> for (i in a.indices step 2) { x0 = min(x0, a[i]); x1 = max(x1, a[i]); y0 = min(y0, a[i + 1]); y1 = max(y1, a[i + 1]) } } }
        listOf(Ponto(y0 / 1000.0, x0 / 1000.0), Ponto(y1 / 1000.0, x1 / 1000.0))
    }

    fun municipio(nome: String): MunicipioMapa? = semAcento(nome).let { n -> municipios.firstOrNull { semAcento(it.nome) == n } }

    companion object {
        private fun linha(s: String): IntArray {
            val t = s.trim().split(' ')
            val out = IntArray(t.size)
            var x = 0
            var y = 0
            for (i in t.indices step 2) {
                x += t[i].toInt()
                y += t[i + 1].toInt()
                out[i] = x
                out[i + 1] = y
            }
            return out
        }

        fun ler(texto: String): DadosMapa {
            var estado = emptyList<String>()
            val costa = mutableListOf<IntArray>()
            val municipios = mutableListOf<MunicipioMapa>()
            val rios = mutableListOf<IntArray>()
            val serras = mutableListOf<Ponto>()
            val vias = mutableListOf<IntArray>()
            texto.lineSequence().forEach { l ->
                val c = l.split('|')
                when (c[0]) {
                    "E" -> estado = c
                    "T" -> costa += linha(c[1])
                    "M" -> municipios += MunicipioMapa(c[1], Ponto(c[3].toDouble(), c[2].toDouble()), c[4].split(';').map { linha(it) })
                    "R" -> rios += linha(c[2])
                    "S" -> serras += Ponto(c[2].toDouble(), c[1].toDouble())
                    "V" -> vias += linha(c[2])
                }
            }
            return DadosMapa(
                estado[1], estado[2], estado[7], estado[3].toDouble(), estado[4].toDouble(), estado[5].toDouble(), estado[6].toDouble(),
                costa, municipios, rios, serras, vias,
            )
        }
    }
}

/**
 * A janela do mapa: [esc] é quantos pixels do desenho cabem em 1 grau; [ox] e [oy] são o canto de
 * cima à esquerda, em pixels do "mundo" (assim as texturas ficam presas ao lugar).
 */
data class Vista(val ox: Int, val oy: Int, val esc: Double, val w: Int, val h: Int) {
    fun x(lon: Double): Double = lon * esc - ox
    fun y(lat: Double): Double = -lat * esc - oy
    fun x(p: Ponto): Int = floor(x(p.lon)).toInt()
    fun y(p: Ponto): Int = floor(y(p.lat)).toInt()
    fun ponto(x: Double, y: Double) = Ponto(-(y + oy) / esc, (x + ox) / esc)
    fun dentro(p: Ponto, folga: Int = 0): Boolean = x(p) in -folga until w + folga && y(p) in -folga until h + folga

    companion object {
        /** Janela com o canto de cima à esquerda em (lon0, lat1). */
        fun canto(lon0: Double, lat1: Double, esc: Double, w: Int, h: Int) = Vista(floor(lon0 * esc).toInt(), floor(-lat1 * esc).toInt(), esc, w, h)

        /** Janela com [p] no pixel (x, y). */
        fun centrada(p: Ponto, x: Int, y: Int, esc: Double, w: Int, h: Int) =
            Vista(floor(p.lon * esc).toInt() - x, floor(-p.lat * esc).toInt() - y, esc, w, h)

        /** A maior escala em que todos os [pontos] cabem dentro das margens. */
        fun enquadrar(
            pontos: List<Ponto>, w: Int, h: Int, esq: Int, topo: Int, dir: Int, base: Int, escMin: Double = 14.0, escMax: Double = 150.0,
        ): Vista {
            val x0 = pontos.minOf { it.lon }
            val x1 = pontos.maxOf { it.lon }
            val y0 = pontos.minOf { it.lat }
            val y1 = pontos.maxOf { it.lat }
            val larg = (w - esq - dir).coerceAtLeast(8)
            val alt = (h - topo - base).coerceAtLeast(8)
            val esc = min(larg / (x1 - x0).coerceAtLeast(0.001), alt / (y1 - y0).coerceAtLeast(0.001)).coerceIn(escMin, escMax)
            val cx = esq + larg / 2
            val cy = topo + alt / 2
            return centrada(Ponto((y0 + y1) / 2, (x0 + x1) / 2), cx, cy, esc, w, h)
        }
    }
}

/** Um mapa já desenhado: as cores de cada pixel e de qual município ele é. */
class DesenhoMapa(val vista: Vista, val px: IntArray, private val rotulo: ByteArray, val dados: DadosMapa) {
    /** Município no pixel (x, y), ou nulo fora do estado. */
    fun municipioEm(x: Int, y: Int): MunicipioMapa? =
        if (x !in 0 until vista.w || y !in 0 until vista.h) null else dados.municipios.getOrNull(rotulo[y * vista.w + x] - 1)

    /** Qual município a pessoa quis tocar: a cidade mais perto do dedo; longe de todas, o que está embaixo dele. */
    fun municipioTocado(x: Int, y: Int, perto: Int = 5): MunicipioMapa? =
        dados.municipios.map { it to hypot((vista.x(it.sede) - x).toDouble(), (vista.y(it.sede) - y).toDouble()) }
            .filter { it.second <= perto }.minByOrNull { it.second }?.first ?: municipioEm(x, y)
}

// ---------- Cores ----------

private fun c(hex: Int): Int = hex or (0xFF shl 24)
private val MAR = intArrayOf(c(0x1D5F80), c(0x27759A), c(0x3A92B0), c(0x62B4C4))
private val ESPUMA_MAR = c(0xA5D8D6)
private val RIO = intArrayOf(c(0x7E6547), c(0x94785A), c(0xAE9070), c(0xC6AA88))
private val ESPUMA_RIO = c(0xDCC7A6)
private val MATA = intArrayOf(c(0x1E6B49), c(0x28805A), c(0x38986A))
private val COPA = c(0x56B27C)
private val COPA_SOMBRA = c(0x175A3E)
private val CERRADO = intArrayOf(c(0x8DAE4A), c(0xA5C25A), c(0xBFD672))
private val FORA = intArrayOf(c(0x24363F), c(0x2A3F48), c(0x314952))
val MAPA_TINTA = c(0x15202E)
val MAPA_LARANJA = c(0xF2722B)
val MAPA_CREME = c(0xFFE9BF)
private val OURO = c(0xFFD15C)
private val CHAO = c(0x6B4327)

private val BAYER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)

/** Pontilhado: o limite (0 a 1) de cada pixel do mundo. */
fun pontilhado(x: Int, y: Int): Float = (BAYER[(y and 3) * 4 + (x and 3)] + 0.5f) / 16f

private fun rampa(v: Float, cores: IntArray, t: Float): Int {
    val q = v.coerceIn(0f, 1f) * (cores.size - 1)
    val i = q.toInt()
    return cores[min(cores.size - 1, if (q - i > t) i + 1 else i)]
}

/** Mistura a cor [a] com a [b]: 0 fica a, 1 fica b. */
fun misturar(a: Int, b: Int, f: Float): Int {
    fun k(s: Int) = (((a shr s) and 0xFF) * (1 - f) + ((b shr s) and 0xFF) * f).toInt().coerceIn(0, 255) shl s
    return (0xFF shl 24) or k(16) or k(8) or k(0)
}

private fun hash(x: Int, y: Int, s: Int): Int {
    var h = x * 374761393 + y * 668265263 + s * 974634213
    h = (h xor (h ushr 13)) * 1274126177
    return h xor (h ushr 16)
}

private fun sorte(x: Int, y: Int, s: Int): Float = (hash(x, y, s) and 0xFFFFFF) / 16777216f

/** Manchas suaves, sempre iguais no mesmo lugar do mundo. */
private fun mancha(x: Int, y: Int, k: Int, s: Int): Float {
    val gx = Math.floorDiv(x, k)
    val gy = Math.floorDiv(y, k)
    fun suave(t: Float) = t * t * (3 - 2 * t)
    val fx = suave((x - gx * k) / k.toFloat())
    val fy = suave((y - gy * k) / k.toFloat())
    val a = sorte(gx, gy, s) * (1 - fx) + sorte(gx + 1, gy, s) * fx
    val b = sorte(gx, gy + 1, s) * (1 - fx) + sorte(gx + 1, gy + 1, s) * fx
    return ((a * (1 - fy) + b * fy - 0.5f) * 1.5f + 0.5f).coerceIn(0f, 1f)
}

// ---------- Contas de polígono e distância ----------

private const val SUB = 4

/** Quanto de cada pixel os polígonos cobrem (0 a 1). Buracos e ilhas saem certos (regra par-ímpar). */
internal fun cobertura(aneis: List<IntArray>, v: Vista): FloatArray {
    val n = v.h * SUB
    val cruza = arrayOfNulls<FloatArray>(n)
    val quantos = IntArray(n)
    for (a in aneis) {
        val m = a.size / 2
        if (m < 3) continue
        var xa = v.x(a[2 * m - 2] / 1000.0)
        var ya = v.y(a[2 * m - 1] / 1000.0) * SUB
        for (i in 0 until m) {
            val xb = v.x(a[2 * i] / 1000.0)
            val yb = v.y(a[2 * i + 1] / 1000.0) * SUB
            if (ya != yb) {
                val sobe = ya < yb
                val x0 = if (sobe) xa else xb
                val y0 = if (sobe) ya else yb
                val x1 = if (sobe) xb else xa
                val y1 = if (sobe) yb else ya
                val s0 = max(0, ceil(y0 - 0.5).toInt())
                val s1 = min(n - 1, ceil(y1 - 0.5).toInt() - 1)
                val dx = (x1 - x0) / (y1 - y0)
                for (s in s0..s1) {
                    var l = cruza[s]
                    if (l == null) { l = FloatArray(8); cruza[s] = l }
                    if (quantos[s] == l.size) { l = l.copyOf(l.size * 2); cruza[s] = l }
                    l[quantos[s]++] = (x0 + (s + 0.5 - y0) * dx).toFloat()
                }
            }
            xa = xb
            ya = yb
        }
    }
    val out = FloatArray(v.w * v.h)
    for (s in 0 until n) {
        val l = cruza[s] ?: continue
        java.util.Arrays.sort(l, 0, quantos[s])
        val base = (s / SUB) * v.w
        var i = 0
        while (i + 1 < quantos[s]) {
            val a = l[i].coerceIn(0f, v.w.toFloat())
            val b = l[i + 1].coerceIn(0f, v.w.toFloat())
            if (b > a) {
                val ia = a.toInt().coerceAtMost(v.w - 1)
                val ib = b.toInt().coerceAtMost(v.w - 1)
                if (ia == ib) out[base + ia] += (b - a) / SUB
                else {
                    out[base + ia] += (ia + 1 - a) / SUB
                    for (k in ia + 1 until ib) out[base + k] += 1f / SUB
                    out[base + ib] += (b - ib) / SUB
                }
            }
            i += 2
        }
    }
    return out
}

/** Distância (em pixels) de cada pixel marcado até o mais próximo que não está marcado. */
private fun distancia(marcado: BooleanArray, w: Int, h: Int): FloatArray {
    val inf = 1e9
    val g = DoubleArray(w * h) { if (marcado[it]) inf else 0.0 }
    val m = max(w, h)
    val f = DoubleArray(m)
    val v = IntArray(m)
    val z = DoubleArray(m + 1)
    fun passo(n: Int, ini: Int, salto: Int) {
        for (i in 0 until n) f[i] = g[ini + i * salto]
        var k = 0
        v[0] = 0
        z[0] = -inf
        z[1] = inf
        for (q in 1 until n) {
            var s = ((f[q] + q.toDouble() * q) - (f[v[k]] + v[k].toDouble() * v[k])) / (2.0 * q - 2.0 * v[k])
            while (s <= z[k]) {
                k--
                s = ((f[q] + q.toDouble() * q) - (f[v[k]] + v[k].toDouble() * v[k])) / (2.0 * q - 2.0 * v[k])
            }
            k++
            v[k] = q
            z[k] = s
            z[k + 1] = inf
        }
        k = 0
        for (q in 0 until n) {
            while (z[k + 1] < q) k++
            g[ini + q * salto] = (q - v[k]).toDouble() * (q - v[k]) + f[v[k]]
        }
    }
    for (x in 0 until w) passo(h, x, w)
    for (y in 0 until h) passo(w, y * w, 1)
    return FloatArray(w * h) { sqrt(min(g[it], 1e8)).toFloat() }
}

// ---------- O desenho ----------

private val SERRA = listOf("....w....", "...wLs...", "..wLLss..", ".LLLLsss.", "LLLLsssss")
private val COR_SERRA = mapOf('w' to c(0xF1F4EE), 'L' to c(0x9AAE9E), 's' to c(0x5E7A72))

/**
 * Desenha o mapa na janela [v]. Os [visitados] ficam acesos, com contorno dourado; os outros ficam com
 * uma névoa de força [nevoa] (0 = sem névoa, todos acesos).
 */
fun desenharMapa(d: DadosMapa, v: Vista, visitados: Set<String> = emptySet(), nevoa: Float = 0.72f): DesenhoMapa {
    val w = v.w
    val h = v.h
    val n = w * h
    val terra = cobertura(d.costa, v)
    val melhor = FloatArray(n)
    val soma = FloatArray(n)
    val rot = ByteArray(n)
    d.municipios.forEachIndexed { i, m ->
        val cob = cobertura(m.aneis, v)
        for (p in 0 until n) if (cob[p] > 0f) {
            soma[p] += cob[p]
            if (cob[p] > melhor[p]) { melhor[p] = cob[p]; rot[p] = (i + 1).toByte() }
        }
    }
    val chao = BooleanArray(n) { terra[it] > 0.5f }
    for (p in 0 until n) if (soma[p] <= 0.5f || !chao[p]) rot[p] = 0
    val acesos = visitados.map { semAcento(it) }.toSet()
    val visto = BooleanArray(d.municipios.size + 1) { it > 0 && semAcento(d.municipios[it - 1].nome) in acesos }
    val dist = distancia(BooleanArray(n) { !chao[it] }, w, h)
    val out = IntArray(n)
    val esc = v.esc.toFloat()
    val lama = FloatArray(n)
    val cerrado = BooleanArray(n)

    for (y in 0 until h) for (x in 0 until w) {
        val p = y * w + x
        val wx = v.ox + x
        val wy = v.oy + y
        val t = pontilhado(wx, wy)
        val m9 = mancha(wx, wy, 9, 2)
        val lon = (wx / v.esc).toFloat()
        val lat = (-wy / v.esc).toFloat()
        if (!chao[p]) {
            // Mar azul e, perto da foz, a água barrenta do Amazonas
            var prof = 1f - ((dist[p] - 1) / (esc * 0.55f)).coerceIn(0f, 1f).pow(0.8f)
            prof = (prof * 0.9f + (m9 - 0.5f) * 0.18f).coerceIn(0f, 1f)
            var l = (1.15f - hypot((lon + 50.9f) * 0.8f, (lat + 0.35f) * 0.75f) / 1.55f).coerceIn(0f, 1f)
            l = if (lat < 0.35f && lon < -50.15f) 1f else if (l > 0.05f) (l * 1.6f + (m9 - 0.5f) * 0.35f).coerceIn(0f, 1f) else 0f
            lama[p] = l
            out[p] = when {
                dist[p] <= 1.01f -> if (l > 0.5f) ESPUMA_RIO else ESPUMA_MAR
                l > t -> rampa(0.25f + (m9 - 0.5f) * 0.9f, RIO, t)
                else -> rampa(prof * 0.8f, MAR, t)
            }
        } else if (rot[p].toInt() == 0) {
            out[p] = rampa(0.4f + (m9 - 0.5f) * 1.3f, FORA, t)
        } else {
            val k = (lon + 51.02f - (lat - 0.9f) * 0.02f) / 0.24f
            val campo = exp(-k * k) * ((lat + 0.05f) / 0.25f).coerceIn(0f, 1f) * ((2.35f - lat) / 0.5f).coerceIn(0f, 1f) + (mancha(wx, wy, 7, 9) - 0.5f) * 0.5f
            cerrado[p] = campo > 0.45f
            out[p] = if (cerrado[p]) rampa(0.35f + (mancha(wx, wy, 6, 5) - 0.5f) * 1.1f, CERRADO, t) else rampa(0.38f + (m9 - 0.5f) * 1.1f, MATA, t)
        }
    }

    // Ondinhas: uma por bloco de 14 x 15 pixels
    for (gy in Math.floorDiv(v.oy, 15)..Math.floorDiv(v.oy + h, 15)) for (gx in Math.floorDiv(v.ox, 14)..Math.floorDiv(v.ox + w, 14)) {
        val x = gx * 14 + (sorte(gx, gy, 21) * 10).toInt() - v.ox
        val y = gy * 15 + (sorte(gx, gy, 22) * 13).toInt() - v.oy
        if (x < 1 || y < 1 || x + 4 >= w || y + 1 >= h) continue
        val p = y * w + x
        if (chao[p] || dist[p] <= 4f || dist[p + 4] <= 4f) continue
        val cor = if (lama[p] > 0.5f) RIO[3] else if (dist[p] > esc * 0.4f) MAR[2] else MAR[3]
        out[p + w] = cor; out[p + 1] = cor; out[p + 2] = cor; out[p + w + 3] = cor
    }

    // Copas das árvores
    for (gy in Math.floorDiv(v.oy, 4)..Math.floorDiv(v.oy + h, 4)) for (gx in Math.floorDiv(v.ox, 5) - 1..Math.floorDiv(v.ox + w, 5)) {
        val x = gx * 5 + (if (gy and 1 == 1) 3 else 0) + (sorte(gx, gy, 31) * 3).toInt() - 1 - v.ox
        val y = gy * 4 + (sorte(gx, gy, 32) * 3).toInt() - 1 - v.oy
        if (x < 0 || y < 0 || x + 3 >= w || y + 2 >= h) continue
        val p = y * w + x
        val meio = p + w + 1
        if (!chao[p] || !chao[p + 3] || !chao[p + 2 * w] || !chao[p + 2 * w + 3]) continue
        val s = sorte(gx, gy, 33)
        if (rot[meio].toInt() != 0 && !cerrado[meio]) {
            if (s >= 0.8f) continue
            out[p + 1] = COPA; out[p + 2] = COPA
            out[p + w] = MATA[2]; out[p + w + 1] = COPA; out[p + w + 2] = MATA[2]; out[p + w + 3] = COPA_SOMBRA
            out[p + 2 * w + 1] = COPA_SOMBRA; out[p + 2 * w + 2] = COPA_SOMBRA
        } else if (cerrado[meio]) {
            if (s >= 0.34f) continue
            out[p + 1] = c(0x5F9A48); out[p + w + 1] = c(0x5F9A48); out[p + w] = c(0x5F9A48); out[p + 2 * w + 1] = c(0x6E8A3A)
        } else {
            if (s >= 0.45f) continue
            out[p + 1] = c(0x3B5660); out[p + 2] = c(0x3B5660); out[p + w] = c(0x3B5660); out[p + w + 3] = c(0x1D2D35)
        }
    }

    d.serras.forEach { s -> carimbar(out, w, h, SERRA, COR_SERRA, v.x(s) - 4, v.y(s) - 3) }
    d.rios.forEach { r -> linhaDePixels(r, v) { x, y ->
        val p = y * w + x
        if (chao[p]) out[p] = if (rot[p].toInt() == 0) c(0x34596B) else c(0x4FA6C4)
    } }

    // Névoa: município ainda não visitado
    if (nevoa > 0f) for (p in 0 until n) {
        val r = rot[p].toInt()
        if (r == 0 || visto[r]) continue
        val a = out[p]
        val cinza = (((a shr 16) and 0xFF) + ((a shr 8) and 0xFF) + (a and 0xFF)) / 3
        out[p] = misturar(misturar(a, c((cinza shl 16) or (cinza shl 8) or cinza), nevoa * 0.42f), c(0x1F4652), nevoa * 0.34f)
    }

    // Divisas tracejadas, contorno do estado e contorno dourado dos visitados
    fun r(x: Int, y: Int, fora: Int) = if (x in 0 until w && y in 0 until h) rot[y * w + x].toInt() else fora
    val fim = out.copyOf()
    for (y in 0 until h) for (x in 0 until w) {
        val p = y * w + x
        val a = rot[p].toInt()
        if (a == 0) {
            if (!chao[p]) continue
            var encosta = false
            for (dy in -1..1) for (dx in -1..1) if (r(x + dx, y + dy, 0) != 0) encosta = true
            if (encosta) fim[p] = c(0x132B36)
            continue
        }
        var borda = false
        var limite = false
        for (dy in -1..1) for (dx in -1..1) {
            val b = r(x + dx, y + dy, a)
            if (b == 0) borda = true
            if (visto[a] && !visto[b]) limite = true
        }
        val dir = r(x + 1, y, a)
        val baixo = r(x, y + 1, a)
        fim[p] = when {
            limite && nevoa > 0f -> OURO
            borda -> c(0xF2E6BE)
            ((dir != a && dir != 0) || (baixo != a && baixo != 0)) && Math.floorMod(v.ox + x + v.oy + y, 3) != 0 ->
                if (nevoa > 0f) misturar(out[p], c(0xA9C4BF), 0.45f) else misturar(out[p], c(0xD9E6CF), 0.65f)
            else -> out[p]
        }
    }
    return DesenhoMapa(v, fim, rot, d)
}

/** Percorre os pixels de uma linha geográfica (lon,lat… em milésimos de grau). */
private inline fun linhaDePixels(l: IntArray, v: Vista, faz: (Int, Int) -> Unit) {
    for (i in 2 until l.size step 2) {
        bresenham(
            floor(v.x(l[i - 2] / 1000.0)).toInt(), floor(v.y(l[i - 1] / 1000.0)).toInt(),
            floor(v.x(l[i] / 1000.0)).toInt(), floor(v.y(l[i + 1] / 1000.0)).toInt(),
        ) { x, y -> if (x in 0 until v.w && y in 0 until v.h) faz(x, y) }
    }
}

private inline fun bresenham(xa: Int, ya: Int, xb: Int, yb: Int, faz: (Int, Int) -> Unit) {
    var x = xa
    var y = ya
    val dx = abs(xb - xa)
    val dy = -abs(yb - ya)
    val sx = if (xa < xb) 1 else -1
    val sy = if (ya < yb) 1 else -1
    var e = dx + dy
    while (true) {
        faz(x, y)
        if (x == xb && y == yb) break
        val e2 = 2 * e
        if (e2 >= dy) { e += dy; x += sx }
        if (e2 <= dx) { e += dx; y += sy }
    }
}

/** Um mapa de papel, só com as dobras: para a rota que sai do estado desenhado. */
fun mapaDePapel(d: DadosMapa, v: Vista): DesenhoMapa {
    val px = IntArray(v.w * v.h) { i ->
        val x = i % v.w
        val y = i / v.w
        val mancha = (kotlin.math.sin((x + v.ox) / 17.0) + kotlin.math.cos((y + v.oy) / 13.0) + 2) / 8
        val base = if (pontilhado(x, y) < mancha) c(0xD9CB9C) else c(0xE9DDB8)
        if (x % 33 == 16 || y % 33 == 16) misturar(base, c(0xB9A878), 0.45f) else base
    }
    return DesenhoMapa(v, px, ByteArray(v.w * v.h), d)
}

/** Estradas do estado, finas e discretas (para o mapa não ficar vazio sem viagem marcada). */
fun riscarVias(m: DesenhoMapa) {
    val v = m.vista
    m.dados.vias.forEach { l ->
        linhaDePixels(l, v) { x, y -> m.px[y * v.w + x] = misturar(m.px[y * v.w + x], c(0xE9CF9A), 0.75f) }
    }
}

/**
 * Risca uma rota: contorno escuro e miolo colorido. Nos trechos de [terra] (em km da rota), o miolo
 * vira tracejado amarelo e marrom. [kms] é o km de cada ponto.
 */
fun riscarRota(m: DesenhoMapa, pontos: List<Ponto>, kms: DoubleArray, terra: List<TrechoKm> = emptyList(), cor: Int = MAPA_LARANJA) {
    if (pontos.size < 2) return
    val v = m.vista
    val w = v.w
    val h = v.h
    val xs = ArrayList<Int>()
    val ys = ArrayList<Int>()
    val ehTerra = ArrayList<Boolean>()
    var ux = v.x(pontos[0])
    var uy = v.y(pontos[0])
    for (i in 1 until pontos.size) {
        val x = v.x(pontos[i])
        val y = v.y(pontos[i])
        if (x == ux && y == uy) continue
        val naTerra = terra.any { kms[i] > it.de && kms[i] <= it.ate + 0.001 }
        bresenham(ux, uy, x, y) { a, b ->
            if (xs.isEmpty() || xs.last() != a || ys.last() != b) { xs += a; ys += b; ehTerra += naTerra }
        }
        ux = x
        uy = y
    }
    fun pinta(x: Int, y: Int, c: Int) { if (x in 0 until w && y in 0 until h) m.px[y * w + x] = c }
    for (i in xs.indices) for (dy in -1..2) for (dx in -1..2) pinta(xs[i] + dx, ys[i] + dy, MAPA_TINTA)
    var passo = 0
    for (i in xs.indices) {
        val k = if (!ehTerra[i]) cor else if ((passo++ / 3) % 2 == 0) OURO else CHAO
        for (dy in 0..1) for (dx in 0..1) pinta(xs[i] + dx, ys[i] + dy, k)
    }
}

// ---------- Figuras em cima do mapa ----------

/** Pinta um desenho feito de letras num vetor de pixels. */
fun carimbar(px: IntArray, w: Int, h: Int, linhas: List<String>, cores: Map<Char, Int>, x: Int, y: Int) {
    linhas.forEachIndexed { j, l ->
        l.forEachIndexed { i, ch ->
            val cor = cores[ch]
            if (cor != null && x + i in 0 until w && y + j in 0 until h) px[(y + j) * w + x + i] = cor
        }
    }
}

val CORES_MAPA: Map<Char, Int> = mapOf(
    'k' to MAPA_TINTA, 'w' to c(0xFFF9E8), 'o' to MAPA_LARANJA, 'O' to c(0xB94A16), 'y' to OURO, 'Y' to c(0xF5B93F),
    'r' to c(0xD8402F), 'n' to c(0x8FA3AA), 'p' to c(0xE9DDB6), 'P' to c(0xC4B589), 'b' to c(0x3F68D6), 'B' to c(0x23408F),
    'g' to c(0xA9B4C2), 'G' to c(0x5F6B7E), 'a' to c(0x2B56A8), 'l' to c(0xFFF3C4),
)

val FIG_CIDADE = listOf(".kkk.", "kwwwk", "kwwwk", "kwwwk", ".kkk.")
val FIG_VILA = FIG_CIDADE.map { it.replace('w', 'n') }
val FIG_PINO = listOf(
    "..kkkkkkk..", ".koooooooOk", "kooooooooOk", "kooooooooOk", "kooooooooOk", "kooooooooOk",
    "kooooooooOk", ".kooooooOk.", "..koooOOk..", "...kooOk...", "....kOk....", ".....k.....",
)
val FIG_CAMA = listOf(
    "..kkkkkkk..", ".kaaaaaaak.", "kaaaaaaaaak", "kawaaaaaaak", "kawwwaaaaak", "kawwwwwwwak",
    "kawaaaaawak", ".kaaaaaaak.", "..kaaaaak..", "...kaaak...", "....kak....", ".....k.....",
)
val FIG_CHEGADA = listOf(
    "kkkkkkkkkkk.", "kwrkwwkkwwkk", "kwrkwwkkwwkk", "kwrwkkwwkkwk", "kwrwkkwwkkwk", "kwrkwwkkwwkk", "kwrkwwkkwwkk",
    "kwkkkkkkkkk.", "kwk.........", "kwk.........", "kwk.........", "kwk.........", "kwk.........", ".k..........",
)
val FIG_GARAGEM = listOf(
    "..........kkkk..........", "........kkOOOOkk........", "......kkOOooooOOkk......", "....kkOOooooooooOOkk....",
    "..kkOOooooooooooooOOkk..", "kkOOooooooooooooooooOOkk", "kOOkkkkkkkkkkkkkkkkkkOOk", "kkkpppppppppppppppppPkkk",
    "..kpkkkkkkkkkkkkkkkpPk..", "..kpkyyyyyyyyyyyyykpPk..", "..kpkyyyyyyyyyykyykpPk..", "..kpkyyyyybbbbkkyykpPk..",
    "..kpkyykkbbbbbkyyykpPk..", "..kpkYkgkkkkkkgkYYkpPk..", "..kpkYkgkYYYYkgkYYkpPk..", "..kkkkkkkkkkkkkkkkkkkk..",
)

private val DIGITO = listOf(
    "###|#.#|#.#|#.#|###", ".#.|##.|.#.|.#.|###", "###|..#|###|#..|###", "###|..#|.##|..#|###", "#.#|#.#|###|..#|..#",
    "###|#..|###|..#|###", "###|#..|###|#.#|###", "###|..#|..#|.#.|.#.", "###|#.#|###|#.#|###", "###|#.#|###|..#|###",
).map { it.split('|') }

/** Põe uma figura com a ponta em (x, y). [ax] e [ay] dizem qual pixel da figura é a ponta. */
fun DesenhoMapa.figura(f: List<String>, x: Int, y: Int, ax: Int, ay: Int, cores: Map<Char, Int> = CORES_MAPA) =
    carimbar(px, vista.w, vista.h, f, cores, x - ax, y - ay)

/** Figura com contorno creme em volta, para se destacar do mapa. */
fun DesenhoMapa.figuraDestacada(f: List<String>, x: Int, y: Int, ax: Int, ay: Int, cores: Map<Char, Int> = CORES_MAPA) {
    val halo = f.map { l -> l.map { if (it == '.') '.' else 'w' }.joinToString("") }
    for (dy in -1..1) for (dx in -1..1) carimbar(px, vista.w, vista.h, halo, mapOf('w' to c(0xFFF9E8)), x - ax + dx, y - ay + dy)
    figura(f, x, y, ax, ay, cores)
}

/** Alfinete com número (a ponta fica em x, y). Números de dois algarismos cabem também. */
fun alfinete(px: IntArray, w: Int, h: Int, numero: Int, x: Int, y: Int, cores: Map<Char, Int> = CORES_MAPA) {
    carimbar(px, w, h, FIG_PINO, cores, x - 5, y - 11)
    val s = numero.toString()
    val larg = s.length * 4 - 1
    s.forEachIndexed { i, ch -> carimbar(px, w, h, DIGITO[ch - '0'], mapOf('#' to MAPA_TINTA), x - larg / 2 + i * 4, y - 8) }
}

fun DesenhoMapa.alfinete(numero: Int, x: Int, y: Int, cores: Map<Char, Int> = CORES_MAPA) = alfinete(px, vista.w, vista.h, numero, x, y, cores)

/** A motinho do mapa, na cor da moto da pessoa. */
fun DesenhoMapa.motinho(p: Ponto, cor: Int, sombra: Int) {
    val fig = MOTO_MAPA
    figuraDestacada(fig, vista.x(p), vista.y(p), 11, 14, CORES_MAPA + mapOf('o' to cor, 'O' to sombra))
}

val MOTO_MAPA = listOf(
    "..............kkk.......", ".............kGGk.......", "..............kk........", "........kkkkkkokk.......",
    ".......koooooooOolk.....", "..kkkkkoooooooooOkk.....", ".kGGGGkkOOOOOOOkkGk.....", "..kkkkk.kkGGGkk.kk......",
    "...kkkk...kGk...kkkk....", "..kgggk...kkk..kgggk....", ".kg.k.gk......kg.k.gk...", ".kgkGkgk......kgkGkgk...",
    ".kg.k.gk......kg.k.gk...", "..kgggk........kgggk....", "...kkk..........kkk.....",
)

// ---------- Etiquetas (nomes em cima do mapa) ----------

/** Um retângulo em pixels do desenho. */
data class Caixa(val x: Int, val y: Int, val w: Int, val h: Int) {
    /** Área em comum com a outra caixa. */
    fun cruza(o: Caixa): Int = (min(x + w, o.x + o.w) - max(x, o.x)).coerceAtLeast(0) * (min(y + h, o.y + o.h) - max(y, o.y)).coerceAtLeast(0)
}

/** Um nome que quer ficar perto do pixel (x, y). [w] e [h] são o tamanho dele; [longe], quanto se afasta do ponto. */
data class PedidoEtiqueta(val id: String, val x: Int, val y: Int, val w: Int, val h: Int, val longe: Int = 8)

/**
 * Escolhe onde pôr cada nome: ao lado, em cima ou embaixo do ponto, sem sair do mapa, sem cobrir outro
 * nome, tapando o mínimo possível do que está em [ocupado] e da [rota]. Nada fica em cima do que está em
 * [proibido] (botões e títulos da tela). Na ordem de importância: o que não couber fica de fora.
 */
fun colocarEtiquetas(
    pedidos: List<PedidoEtiqueta>, w: Int, h: Int, ocupado: List<Caixa> = emptyList(), rota: List<Pair<Int, Int>> = emptyList(), margem: Int = 3,
    proibido: List<Caixa> = emptyList(),
): Map<String, Caixa> {
    val postas = LinkedHashMap<String, Caixa>()
    for (e in pedidos) {
        val lados = buildList {
            for (dy in intArrayOf(0, -e.h / 2, e.h / 2)) {
                add(Caixa(e.x + e.longe, e.y - e.h / 2 + dy, e.w, e.h))
                add(Caixa(e.x - e.longe - e.w, e.y - e.h / 2 + dy, e.w, e.h))
            }
            for (dx in intArrayOf(0, -e.w / 3, e.w / 3)) {
                add(Caixa(e.x - e.w / 2 + dx, e.y + e.longe, e.w, e.h))
                add(Caixa(e.x - e.w / 2 + dx, e.y - e.longe * 2 - e.h, e.w, e.h))
            }
        }
        var melhor: Caixa? = null
        var menor = Int.MAX_VALUE
        lados.forEachIndexed { i, c ->
            if (c.x < margem || c.y < margem || c.x + c.w > w - margem || c.y + c.h > h - margem) return@forEachIndexed
            if (proibido.any { it.cruza(c) > 0 }) return@forEachIndexed
            if (postas.values.any { it.cruza(Caixa(c.x - 2, c.y - 2, c.w + 4, c.h + 4)) > 0 }) return@forEachIndexed
            val tapa = ocupado.sumOf { it.cruza(c) }
            val risco = rota.count { (x, y) -> x in c.x - 1..c.x + c.w && y in c.y - 1..c.y + c.h }
            val custo = tapa * 4 + risco * 6 + i
            if (custo < menor) { menor = custo; melhor = c }
        }
        melhor?.let { postas[e.id] = it }
    }
    return postas
}

/** Os pixels da rota no mapa (para as etiquetas desviarem dela). */
fun pixelsDaRota(v: Vista, pontos: List<Ponto>): List<Pair<Int, Int>> = pontos.map { v.x(it) to v.y(it) }.distinct().filter { it.first in 0 until v.w && it.second in 0 until v.h }
