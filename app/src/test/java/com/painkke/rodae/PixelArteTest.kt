package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PixelArteTest {
    /** Fundo branco 20x12 com um retângulo vermelho 10x4 no meio. */
    private fun imagem(): IntArray {
        val w = 20
        return IntArray(w * 12) { i ->
            val x = i % w; val y = i / w
            if (x in 5..14 && y in 4..7) 0xFFCC2222.toInt() else 0xFFFFFFFF.toInt()
        }
    }

    @Test fun recortaFundoEContorna() {
        val s = pixelizar(imagem(), 20, 12)
        assertEquals(6, s.rows.size)            // 4 linhas + contorno em cima e embaixo
        assertEquals(12, s.rows[0].length)      // 10 colunas + contorno dos lados
        val meio = s.rows[2]
        assertTrue(meio.first() == 'K' && meio.last() == 'K')
        val letra = meio[1]
        assertTrue(meio.substring(1, 11).all { it == letra })
        val cor = s.cores[letra]!!
        assertTrue("deveria ser vermelho", (cor shr 16 and 0xFF) > 150 && (cor and 0xFF) < 100)
    }

    @Test fun semFundoUsaTudo() {
        val px = IntArray(16 * 10) { i -> if (i % 2 == 0) 0xFF2B6CB0.toInt() else 0xFFF2722B.toInt() }
        assertTrue(pixelizar(px, 16, 10).rows.isNotEmpty())
    }

    @Test fun guardaCorDiferente() {
        // Moto escura com um tanque azul: o azul não pode sumir no meio dos pretos.
        val w = 24; val h = 14
        val px = IntArray(w * h) { i ->
            val x = i % w; val y = i / w
            when {
                x in 4..19 && y in 3..10 && x in 9..13 && y in 4..6 -> 0xFF2040C0.toInt()
                x in 4..19 && y in 3..10 -> if ((x + y) % 3 == 0) 0xFF333333.toInt() else 0xFF151515.toInt()
                else -> 0xFFFFFFFF.toInt()
            }
        }
        val s = pixelizar(px, w, h)
        assertTrue(s.cores.values.any { c -> (c and 0xFF) > (c shr 16 and 0xFF) + 60 })
    }
}
