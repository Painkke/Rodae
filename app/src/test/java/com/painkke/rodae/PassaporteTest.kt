package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PassaporteTest {
    @Test fun dezesseisMunicipios() = assertEquals(16, MUNICIPIOS_AP.distinct().size)

    @Test fun semAcentoCompara() {
        assertEquals("pracuuba", semAcento("Pracuúba"))
        assertEquals("macapa", semAcento(" MACAPÁ "))
    }

    @Test fun contaSoOsDoAmapa() {
        val carimbos = mapOf("Macapá/AP" to 1L, "Porto Grande/AP" to 2L, "Belém/PA" to 3L, "Amapá/AP" to 4L)
        val v = municipiosApVisitados(carimbos)
        assertEquals(setOf("Macapá", "Porto Grande", "Amapá"), v)
    }

    @Test fun nomeSemAcentoNoMapaTambemConta() {
        assertTrue("Calçoene" in municipiosApVisitados(mapOf("Calcoene/AP" to 1L)))
    }
}
