package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotoArteTest {
    private val laranja = 0xFFF2722B.toInt()
    private val contorno = 0xFF1B2238.toInt()
    private val pneu = 0xFF111111.toInt()
    private val transparente = 0x00F2722B

    @Test fun reconhecePintura() {
        assertTrue(ehPintura(laranja))
        assertFalse(ehPintura(contorno))
        assertFalse(ehPintura(pneu))
        assertFalse(ehPintura(transparente))
    }

    @Test fun laranjaFicaIgual() {
        val px = intArrayOf(laranja, contorno, pneu)
        assertEquals(px.toList(), recolorir(px, laranja).toList())
    }

    @Test fun azulMudaSoAPintura() {
        val out = recolorir(intArrayOf(laranja, contorno, pneu, transparente), 0xFF2A4BA8.toInt())
        assertNotEquals(laranja, out[0])
        val r = (out[0] shr 16) and 0xFF
        val b = out[0] and 0xFF
        assertTrue("ficou azul? r=$r b=$b", b > r)
        assertEquals(contorno, out[1])
        assertEquals(pneu, out[2])
        assertEquals(transparente, out[3])
    }

    @Test fun tipoDesconhecidoViraStreet() {
        assertEquals(TipoMoto.STREET, tipoMoto(null))
        assertEquals(TipoMoto.CUSTOM, tipoMoto("custom"))
    }
}
