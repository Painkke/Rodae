package com.painkke.rodae

import java.time.LocalDate
import kotlin.math.max

/*
 * As contas do km. O hodômetro de muita moto mostra a casa decimal colada no número: 7.700,0 no painel parece
 * 77000. Aqui o app entende o que foi digitado, estranha um pulo grande e conserta o que já entrou errado.
 */

/**
 * Km inteiros do que foi digitado. "12.480", "12480" e "12.480,5" dão 12480; "7700.0" dá 7700.
 * Ponto ou vírgula só separa milhar quando vêm três números depois; senão é a casa decimal, e ela sai.
 */
fun parseInt(s: String): Int? {
    val t = s.filterNot(Char::isWhitespace)
    val i = t.indexOfLast { it == '.' || it == ',' }
    if (i < 0) return t.toIntOrNull()
    val antes = t.substring(0, i)
    val depois = t.substring(i + 1)
    if (!depois.all(Char::isDigit)) return null
    val milhar = depois.length == 3 && Regex("\\d{1,3}([.,]\\d{3})*").matches(antes)
    return (if (milhar) antes + depois else antes).replace(".", "").replace(",", "").toIntOrNull()
}

/** Quantos km cabem entre duas leituras: 3.000, ou 1.000 por dia quando faz tempo que a pessoa não anota. */
fun puloMaximo(dias: Long): Int = max(3000L, 1000L * dias.coerceIn(0, 900)).toInt()

fun pulouDemais(novo: Int, ultimo: Int, dias: Long): Boolean = ultimo > 0 && novo - ultimo > puloMaximo(dias)

/** O que o número devia ser, se o que sobrou foi a casa decimal. Null quando não é isso. */
fun semCasaDecimal(novo: Int, ultimo: Int, dias: Long): Int? =
    (novo / 10).takeIf { pulouDemais(novo, ultimo, dias) && it >= ultimo && !pulouDemais(it, ultimo, dias) }

/** Um abastecimento já salvo com um km que não combina com os outros. */
data class KmEstranho(val data: Long, val km: Int, val antes: Int, val sugestao: Int?)

/** Procura em ordem de data. Os que a pessoa já conferiu ficam de fora ([conferidos], pela data). */
fun kmsEstranhos(lista: List<Abastecimento>, kmInicial: Int, diaInicial: Long?, conferidos: Set<Long>): List<KmEstranho> {
    val out = mutableListOf<KmEstranho>()
    var ultimo = kmInicial
    var dia = diaInicial
    for (a in lista.filter { it.odometro > 0 }.sortedBy { it.data }) {
        val km = a.odometro.toInt()
        val hoje = diaDe(a.data)
        val dias = dia?.let { hoje - it } ?: 0
        if (a.data !in conferidos && pulouDemais(km, ultimo, dias)) {
            val s = semCasaDecimal(km, ultimo, dias)
            out += KmEstranho(a.data, km, ultimo, s)
            if (s == null) continue
            ultimo = s
        } else ultimo = max(ultimo, km)
        dia = hoje
    }
    return out
}

/** O maior km em que dá para confiar, seguindo as leituras dia a dia e pulando as que não combinam. */
fun kmConfiavel(kmInicial: Int, leituras: List<Pair<Long, Int>>): Int {
    var ultimo = kmInicial
    var dia: Long? = null
    for ((d, km) in leituras.filter { it.second > 0 }.sortedWith(compareBy({ it.first }, { it.second }))) {
        if (pulouDemais(km, ultimo, dia?.let { d - it } ?: 0)) continue
        ultimo = max(ultimo, km)
        dia = d
    }
    return ultimo
}

/**
 * Troca o km errado pelo certo em tudo que veio depois dele. Quando ele tinha pulado longe, o que foi somado
 * por cima (uma viagem, um serviço) desce junto. Numa correção pequena, só muda quem tinha o mesmo número.
 */
class Conserto(trocas: List<Pair<Int, Int>>) {
    private val pares = trocas.filter { it.first != it.second }.sortedByDescending { it.first }
    val vazio: Boolean get() = pares.isEmpty()

    fun novo(km: Int): Int {
        pares.firstOrNull { it.first == km }?.let { return it.second }
        val (errado, certo) = pares.firstOrNull { it.first <= km && it.first - it.second > 3000 } ?: return km
        return certo + (km - errado)
    }
}

/** Medalhas que dependem do km e as que dependem da conta entre dois tanques. */
val MEDALHAS_DE_KM = setOf("mil_grau", "estradeiro", "volta_brasil")
val MEDALHAS_DE_TANQUE = setOf("medidor", "pe_leve")

/** Dependem dos carimbos do passaporte. */
val MEDALHAS_DE_CIDADE = setOf("turista", "desbravador_ap")

/** As que foram ganhas com um km errado: estão guardadas, mas a conta certa não chega nelas. */
fun medalhasSemBase(salvas: Set<String>, dados: DadosConquista, quais: Set<String>): Set<String> =
    CONQUISTAS.filter { it.id in quais && it.id in salvas && it.progresso(dados).let { (atual, meta) -> atual < meta } }.map { it.id }.toSet()

// ---------- Guardado ----------

/** Até onde o km está provado por foto do painel ou viagem gravada. É ele que conta para as medalhas. */
fun Store.loadKmProvado(): Int? = prefsTexto("kmProvado")?.toIntOrNull()
fun Store.saveKmProvado(km: Int) = salvarTexto("kmProvado", km.toString())

/** Abastecimentos que já passaram pela conferência do km, pela data. */
fun Store.loadKmConferidos(): Set<Long> = prefsTexto("kmConferidos")?.split(",").orEmpty().mapNotNull { it.toLongOrNull() }.toSet()
fun Store.conferiuKm(datas: Collection<Long>) = salvarTexto("kmConferidos", (loadKmConferidos() + datas).sorted().takeLast(400).joinToString(","))

fun Store.saveKms(l: List<Pair<Long, Int>>) = salvarTexto("kmDosDias", l.joinToString(",") { "${it.first}:${it.second}" })

fun Store.kmsEstranhos(lista: List<Abastecimento>): List<KmEstranho> =
    kmsEstranhos(lista, loadKmInicial(), loadKms().minOfOrNull { it.first }, loadKmConferidos())

/** Há quantos dias o km não é anotado. */
fun Store.diasSemKm(): Long = loadKms().maxOfOrNull { it.first }?.let { LocalDate.now().toEpochDay() - it } ?: 0
