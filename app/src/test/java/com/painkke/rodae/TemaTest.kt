package com.painkke.rodae

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Todas as cores do tema precisam funcionar nos dois modos (na v0.8.1 duas travavam o app no claro). */
class TemaTest {
    @After fun volta() { Tema.modo = "claro" }

    private fun fundos() = mapOf("Fundo" to Fundo, "CartaoFundo" to CartaoFundo, "Areia" to Areia, "Papel" to Papel, "AvisoFundo" to AvisoFundo, "Apagado" to Apagado)
    private fun letras() = mapOf("Tinta" to Tinta, "Slate" to Slate, "DarkOrange" to DarkOrange, "Green" to Green)
    private fun todas() = fundos().values + letras().values + listOf(Borda, Sombra, Madeira)

    @Test fun coresNoClaroENoEscuro() {
        Tema.modo = "claro"
        val claro = todas()
        Tema.modo = "escuro"
        val escuro = todas()
        assertEquals(13, claro.size)
        claro.zip(escuro).forEach { (c, e) -> assertNotEquals(c, e) }
    }

    private fun contraste(a: Color, b: Color): Float {
        val (claro, escuro) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (claro + 0.05f) / (escuro + 0.05f)
    }

    /** Letra em cima de qualquer fundo do app: contraste mínimo de 4,5 (a recomendação para leitura). */
    @Test fun todaLetraDaParaLer() {
        listOf("claro", "escuro").forEach { modo ->
            Tema.modo = modo
            fundos().forEach { (f, fundo) ->
                letras().forEach { (l, letra) -> assertTrue("$l em $f no modo $modo: ${contraste(letra, fundo)}", contraste(letra, fundo) >= 4.5f) }
            }
        }
    }

    @Test fun textoLegivelSobreOFundo() {
        assertEquals(Navy, textoSobre(Yellow))
        assertEquals(Navy, textoSobre(Orange))
        assertEquals(Cream, textoSobre(Navy))
        Tema.modo = "escuro"
        assertEquals(Cream, textoSobre(CartaoFundo))
        assertEquals(Cream, textoSobre(Areia))
        Tema.modo = "claro"
        assertEquals(Navy, textoSobre(CartaoFundo))
        assertEquals(Navy, textoSobre(Areia))
    }
}
