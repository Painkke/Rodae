package com.painkke.rodae

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/*
 * O que a família fica sabendo da viagem, em palavras de quem não pilota: para onde, a que horas sai e
 * chega e onde para. É só texto e conta; o desenho da imagem fica no CartaoFamilia.
 */

private val BRASIL = Locale("pt", "BR")

/** "sexta, 25 de dezembro" */
fun diaPorExtenso(ms: Long): String = SimpleDateFormat("EEEE, d 'de' MMMM", BRASIL).format(Date(ms)).replace("-feira", "")

/** "sexta, 25/12" */
fun diaDaSemana(ms: Long): String = SimpleDateFormat("EEEE, dd/MM", BRASIL).format(Date(ms)).replace("-feira", "")

/** Uma linha da lista de paradas. [forte]: a saída, a chegada e onde dorme. */
data class LinhaDaFamilia(val icone: List<String>, val hora: Long, val titulo: String, val detalhe: String, val dia: Int, val tipo: TipoParada, val forte: Boolean = false)

/** Vai e volta para o mesmo lugar? */
fun ehVolta(p: PlanoCompleto): Boolean = p.origemNome == p.destinoNome && p.origemNome != AQUI

/** O título da imagem e da mensagem. */
fun tituloParaFamilia(p: PlanoCompleto): String = if (ehVolta(p)) "Vou dar uma volta de moto" else "Vou para ${p.destinoNome}"

/** As paradas, contadas por quem vai viajar. */
fun linhasParaFamilia(p: PlanoCompleto): List<LinhaDaFamilia> {
    fun naEstrada(nome: String) = nome.startsWith("km ")
    return p.roteiro.paradas.map { x ->
        fun linha(icone: List<String>, titulo: String, detalhe: String, forte: Boolean = false) = LinhaDaFamilia(icone, x.hora, titulo, detalhe, x.dia, x.tipo, forte)
        when (x.tipo) {
            TipoParada.SAIDA -> linha(IC_CASA, if (x.nome == AQUI) "Pego a estrada" else "Saio de ${x.nome}", "de tanque cheio", true)
            TipoParada.ABASTECER -> linha(IC_BOMBA, x.nome, if (", com pausa de" in x.detalhe) "gasolina e pausa de ${x.minutosParado} min" else "parada rápida para gasolina")
            TipoParada.GALAO -> linha(IC_GALAO, if (naEstrada(x.nome)) "Pausa no ${x.nome}" else "Pausa perto de ${x.nome}", "para pôr a gasolina do galão")
            TipoParada.PAUSA -> if (naEstrada(x.nome)) linha(IC_CAFE, "Pausa no ${x.nome}", "para descansar") else linha(IC_CAFE, x.nome, "pausa para descansar")
            TipoParada.TERRA -> {
                val km = p.dados.terra.minByOrNull { abs(it.de - x.km) }?.takeIf { abs(it.de - x.km) < 1 }?.km?.toInt()
                linha(IC_TERRA, "Começa a estrada de terra", if (km != null) "$km km, mais devagar" else "vou mais devagar")
            }
            TipoParada.FIM_DIA -> linha(IC_CAMA, if (naEstrada(x.nome)) "Paro para dormir" else "Durmo em ${x.nome}", if (naEstrada(x.nome)) "perto do ${x.nome} da viagem" else "e sigo no outro dia", true)
            TipoParada.INICIO_DIA -> linha(IC_CASA, if (naEstrada(x.nome)) "Volto para a estrada" else "Saio de ${x.nome}", "mais um dia de viagem", true)
            TipoParada.CHEGADA -> linha(IC_CHEGADA, if (ehVolta(p)) "Chego de volta" else "Chego em ${x.nome}", "e aviso vocês", true)
        }
    }
}

/**
 * No máximo [max] linhas, para a imagem não ficar comprida demais. Saem primeiro as pausas e depois as
 * abastecidas, começando pelo meio da viagem; a saída, a chegada e onde dorme ficam sempre.
 */
fun resumir(linhas: List<LinhaDaFamilia>, max: Int): List<LinhaDaFamilia> {
    val fica = linhas.toMutableList()
    for (t in listOf(TipoParada.PAUSA, TipoParada.GALAO, TipoParada.ABASTECER, TipoParada.TERRA)) {
        while (fica.size > max) {
            val meio = fica.size / 2.0
            val sai = fica.indices.filter { fica[it].tipo == t }.minByOrNull { abs(it - meio) } ?: break
            fica.removeAt(sai)
        }
    }
    return fica
}

/** Um ponto no link do mapa. A saída vai arredondada (uns 500 m): num grupo, ninguém recebe o endereço da casa. */
private fun coordenada(p: Ponto, casas: Int) = String.format(Locale.US, "%.${casas}f,%.${casas}f", p.lat, p.lon)

fun linkDaRota(p: PlanoCompleto): String =
    "https://www.google.com/maps/dir/?api=1&origin=${coordenada(p.origem, 2)}&destination=${coordenada(p.destino, if (ehVolta(p)) 2 else 5)}&travelmode=driving" +
        if (p.meio.isEmpty()) "" else "&waypoints=" + p.meio.joinToString("%7C") { coordenada(it, 5) }

/** O texto que vai junto com a imagem (e sozinho, se a imagem não puder ir). */
fun textoParaFamilia(p: PlanoCompleto): String = buildString {
    val r = p.roteiro
    val saida = r.paradas.first().hora
    appendLine("*${tituloParaFamilia(p)}*")
    appendLine("Saio ${diaDaSemana(saida)}, às ${fmtHora(saida)}.")
    val dormidas = r.paradas.filter { it.tipo == TipoParada.FIM_DIA && !it.nome.startsWith("km ") }.map { it.nome }
    if (dormidas.isNotEmpty()) appendLine("No caminho, durmo em ${emLista(dormidas)}.")
    appendLine(if (r.dias.size > 1) "Devo chegar ${diaDaSemana(r.chegada)}, lá pelas ${fmtHora(r.chegada)}." else "Devo chegar lá pelas ${fmtHora(r.chegada)}.")
    appendLine("Aviso quando chegar.")
    appendLine()
    appendLine("Veja o caminho no mapa:")
    append(linkDaRota(p))
}
