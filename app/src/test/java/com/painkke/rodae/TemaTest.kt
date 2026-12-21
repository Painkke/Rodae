package com.painkke.rodae

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** Todas as cores do tema precisam funcionar nos dois modos (na v0.8.1 duas travavam o app no claro). */
class TemaTest {
    @After fun volta() { Tema.modo = "claro" }

    private fun todas() = listOf(Fundo, CartaoFundo, Tinta, Borda, Sombra, AvisoFundo, Apagado, Slate)

    @Test fun coresNoClaroENoEscuro() {
        Tema.modo = "claro"
        val claro = todas()
        Tema.modo = "escuro"
        val escuro = todas()
        assertEquals(8, claro.size)
        claro.zip(escuro).forEach { (c, e) -> assertNotEquals(c, e) }
    }

    @Test fun textoLegivelSobreOFundo() {
        assertEquals(Navy, textoSobre(Yellow))
        assertEquals(Navy, textoSobre(Orange))
        assertEquals(Cream, textoSobre(Navy))
        Tema.modo = "escuro"
        assertEquals(Cream, textoSobre(CartaoFundo))
        Tema.modo = "claro"
        assertEquals(Navy, textoSobre(CartaoFundo))
    }
}
