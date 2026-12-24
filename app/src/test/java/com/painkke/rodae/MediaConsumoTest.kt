package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** O quadro "Seu consumo": média, estimativa ou o que falta. */
class MediaConsumoTest {
    private val hoje = LocalDate.of(2026, 12, 24).toEpochDay()
    private fun ab(dia: Int, odo: Double, litros: Double, valor: Double, cheio: Boolean) =
        Abastecimento(msDoDia(LocalDate.of(2026, 12, dia).toEpochDay()), 0.0, litros, valor / litros, odo, cheio, valor)
    private val parcial = ab(20, 7302.0, 3.883, 25.0, false)
    private val cheio = ab(24, 7512.0, 3.809, 27.0, true)

    @Test fun parcialQuaseCheioDaUmaEstimativa() {
        val q = quadroSalvo(listOf(parcial, cheio), 4.2, hoje)!!
        assertEquals("Estimativa", q.titulo); assertEquals("55 a 60 km/L", q.texto)
        assertEquals("R$ 0,12 a 0,13", q.custo(27 / 3.809).replace('\u00A0', ' '))
        assertEquals(231.6, q.autonomia(4.2), 0.1)
        assertTrue(q.explica.startsWith("Em 20/dez entraram 3,88 L num tanque de 4,2 L."))
    }

    @Test fun parcialPequenoNaoDaEstimativa() {
        assertNull(quadroSalvo(listOf(ab(20, 7302.0, 1.5, 10.0, false), cheio), 4.2, hoje))
        // Num tanque grande não se sabe quanto já tinha
        assertNull(quadroSalvo(listOf(parcial, cheio), 14.0, hoje))
        assertNull(quadroSalvo(listOf(parcial), 4.2, hoje)); assertNull(quadroSalvo(emptyList(), 4.2, hoje))
    }

    @Test fun aMediaFicaNoQuadroDepoisDeSalvar() {
        val q = quadroSalvo(listOf(parcial.copy(cheio = true), cheio), 4.2, hoje)!!
        assertEquals("Sua média", q.titulo); assertEquals("55,1 km/L", q.texto); assertTrue(q.exato)
        assertEquals("No último tanque: 210 km com 3,81 L.", q.explica)
        // Um parcial depois não apaga a média
        assertEquals("55,1 km/L", quadroSalvo(listOf(parcial.copy(cheio = true), cheio, ab(26, 7600.0, 1.0, 7.0, false)), 4.2, hoje)!!.texto)
        // Com a média exata, a estimativa sai de cena
        assertEquals("Sua média", quadroSalvo(listOf(parcial, cheio, ab(28, 7700.0, 3.5, 25.0, true)), 4.2, hoje)!!.titulo)
    }

    @Test fun oQueFaltaParaSairAMedia() {
        assertTrue(oQueFalta(listOf(parcial), hoje).startsWith("A média sai entre dois tanques cheios"))
        assertTrue(oQueFalta(listOf(cheio), hoje).startsWith("Tanque cheio em 24/dez, com 7.512 km."))
    }

    @Test fun aContaEnquantoPreenche() {
        val novo = cheio.copy(data = Long.MAX_VALUE)
        assertEquals("55 a 60 km/L", quadroDoNovo(listOf(parcial), novo, 4.2)!!.texto)
        assertEquals("Neste tanque", quadroDoNovo(listOf(parcial.copy(cheio = true)), novo, 4.2)!!.titulo)
        assertNull(quadroDoNovo(listOf(parcial), novo.copy(cheio = false), 4.2)); assertNull(quadroDoNovo(emptyList(), novo, 4.2))
    }

    @Test fun oUltimoPrecoDoLitro() {
        assertEquals(7.088, ultimoPreco(listOf(cheio, parcial))!!, 0.001)
        assertNull(ultimoPreco(emptyList()))
    }
}
