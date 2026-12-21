package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelArteTest {
    /** Fundo branco 20x12 com um retângulo vermelho 10x4 no meio. */
    private fun imagem(): IntArray {
        val w = 20; val h = 12
        return IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            if (x in 5..14 && y in 4..7) 0xFFCC2222.toInt() else 0xFFFFFFFF.toInt()
        }
    }

    @Test fun recortaFundoEContorna() {
        val rows = pixelizar(imagem(), 20, 12)
        assertEquals(6, rows.size)            // 4 linhas + contorno em cima e embaixo
        assertEquals(12, rows[0].length)      // 10 colunas + contorno dos lados
        assertTrue(rows[2].first() == 'k' && rows[2].last() == 'k')
        assertTrue(rows[2].substring(1, 11).all { it == 'x' || it == 'R' })
    }

    @Test fun semFundoUsaTudo() {
        // Imagem toda colorida e ruidosa: não pode sumir.
        val px = IntArray(16 * 10) { i -> if (i % 2 == 0) 0xFF2B6CB0.toInt() else 0xFFF2722B.toInt() }
        val rows = pixelizar(px, 16, 10)
        assertTrue(rows.isNotEmpty())
    }

    @Test fun corMaisProximaDaPaleta() {
        assertEquals('W', corMaisProxima(0xFFFEFEFE.toInt()))
        assertEquals('K', corMaisProxima(0xFF101010.toInt()))
    }
}
