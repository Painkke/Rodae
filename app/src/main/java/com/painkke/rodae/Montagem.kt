package com.painkke.rodae

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.exp

/*
 * O andamento enquanto o plano da viagem é montado: em que parte está, o que já achou e a porcentagem.
 * As partes são as de verdade (cada uma é uma pergunta a um serviço), então o que aparece é o que aconteceu.
 */

/** Uma parte da montagem: de [de]% a [ate]%. [dura] é quantos segundos ela costuma levar. */
enum class Etapa(val titulo: String, val icone: List<String>, val de: Int, val ate: Int, val dura: Double) {
    LUGARES("Achando os lugares", IC_MAPA, 0, 8, 4.0),
    ROTA("Traçando a rota", IC_SETA, 8, 16, 4.0),
    APOIO("Postos, cidades e apoio", IC_BOMBA, 16, 52, 25.0),
    TERRA("Estrada de terra", IC_TERRA, 52, 88, 25.0),
    CLIMA("Previsão do tempo", IC_CHUVA, 88, 99, 4.0),
}

/** O que uma parte achou. [ok] falso: o serviço não respondeu, e o plano sai sem isso. */
data class Achado(val texto: String, val ok: Boolean = true)

/** A pessoa desistiu: quem está buscando para na próxima parte. */
class MontagemCancelada : Exception("cancelado")

/**
 * Quantos por cento, com a parte [e] começada há [segundos]. Anda rápido no começo de cada parte e vai
 * freando: nunca passa do fim dela antes da hora, então a barra não mente nem anda para trás.
 */
fun porcentagem(e: Etapa, segundos: Double): Double =
    e.de + (e.ate - e.de) * 0.95 * (1 - exp(-segundos.coerceAtLeast(0.0) / e.dura))

/** A frase ao lado da porcentagem. */
fun quantoFalta(p: Double): String = when {
    p >= 100 -> "pronto!"
    p >= 88 -> "quase pronto"
    p >= 52 -> "falta pouco"
    else -> "costuma levar 1 a 2 minutos"
}

/** "Macapá e Serra do Navio", "Macapá, Porto Grande e Oiapoque". */
fun emLista(nomes: List<String>): String =
    if (nomes.size < 2) nomes.firstOrNull() ?: "" else nomes.dropLast(1).joinToString(", ") + " e " + nomes.last()

/** O que dizer dos postos e cidades achados: as cidades do meio do caminho valem mais que a contagem. */
fun achadoDoApoio(d: DadosRota): String {
    val fim = d.trajeto.kmTotal
    val doMeio = d.cidades.filter { it.tipo != "village" && it.km > fim * 0.05 && it.km < fim * 0.95 }.map { it.nome }.distinct()
    val postos = d.postos.size
    return when {
        doMeio.isNotEmpty() -> doMeio.take(2).joinToString(", ") + if (doMeio.size > 2) " e mais ${doMeio.size - 2}" else ""
        postos > 0 -> plural(postos.toLong(), "posto no caminho", "postos no caminho")
        else -> "nada marcado no mapa"
    }
}

/** O andamento da montagem que está na tela. */
object Montagem {
    var etapa by mutableStateOf(Etapa.LUGARES)
        private set
    private var desde by mutableLongStateOf(0L)
    val achados = mutableStateMapOf<Etapa, Achado>()
    var pronto by mutableStateOf(false)
        private set
    /** De onde até onde, como a pessoa escreveu. */
    var titulo by mutableStateOf("")
        private set

    /** O número do pedido que vale. Cancelar troca o número, e o que chegar do antigo é ignorado. */
    @Volatile private var pedido = 0

    fun comecar(origem: String, destino: String, agora: Long): Int {
        achados.clear()
        etapa = Etapa.LUGARES
        desde = agora
        pronto = false
        titulo = if (origem.isBlank()) "Daqui até ${destino.trim()}" else "${origem.trim()} até ${destino.trim()}"
        return ++pedido
    }

    fun cancelar() { pedido++ }
    fun vale(n: Int): Boolean = n == pedido

    /** A parte [e] acabou: começa a seguinte. */
    fun acabou(e: Etapa, a: Achado, agora: Long) {
        achados[e] = a
        Etapa.values().getOrNull(e.ordinal + 1)?.let { etapa = it; desde = agora }
    }

    fun terminar() { pronto = true }

    fun quanto(agora: Long): Double = if (pronto) 100.0 else porcentagem(etapa, (agora - desde) / 1000.0)
}
