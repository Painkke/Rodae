package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {
    private val macapa = Ponto(0.0349, -51.0694)
    private val santana = Ponto(-0.0583, -51.1817)

    @Test fun distanciaMacapaSantana() {
        val d = distanciaKm(macapa, santana)
        assertTrue("deu $d", d in 14.0..17.0)
    }

    @Test fun etapasIguais() {
        val e = dividirEtapas(600.0, 250.0)
        assertEquals(3, e.size)
        assertEquals(200.0, e[0], 0.01)
        assertEquals(600.0, e.last(), 0.01)
    }

    @Test fun combustivelEscolhePostoMaisLonge() {
        val postos = listOf(
            ParadaPosto(50.0, "A", macapa), ParadaPosto(120.0, "B", macapa),
            ParadaPosto(200.0, "C", macapa), ParadaPosto(290.0, "D", macapa),
        )
        val p = planejarCombustivel(400.0, 130.0, postos)
        assertEquals(listOf("B", "C", "D"), p.paradas.map { it.nome })
        assertTrue(p.trechosSemPosto.isEmpty())
    }

    @Test fun combustivelAvisaBuraco() {
        val postos = listOf(ParadaPosto(100.0, "A", macapa), ParadaPosto(400.0, "B", macapa))
        val p = planejarCombustivel(450.0, 130.0, postos)
        assertEquals(1, p.trechosSemPosto.size)
        assertEquals(100.0, p.trechosSemPosto[0].first, 0.01)
    }

    @Test fun semParadaQuandoAlcanca() {
        val p = planejarCombustivel(90.0, 130.0, emptyList())
        assertTrue(p.paradas.isEmpty() && p.trechosSemPosto.isEmpty())
    }

    @Test fun amostraMantemPontas() {
        val linha = (0 until 1000).map { Ponto(it / 1000.0, 0.0) }
        val a = amostrar(linha, 70)
        assertEquals(70, a.size)
        assertEquals(linha.first(), a.first())
        assertEquals(linha.last(), a.last())
    }

    @Test fun duracao() {
        assertEquals("5h40", duracaoTexto(5 + 40 / 60.0))
        assertEquals("45 min", duracaoTexto(0.75))
    }
}
