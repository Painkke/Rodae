package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RegrasTest {
    private fun ab(odo: Double, litros: Double, cheio: Boolean, data: Long) =
        Abastecimento(data = data, km = 0.0, litros = litros, preco = 6.0, odometro = odo, cheio = cheio)

    @Test fun trechoSomaParciais() {
        val l = listOf(ab(1000.0, 4.0, true, 1), ab(1080.0, 2.0, false, 2), ab(1200.0, 3.0, true, 3))
        val t = trechos(l)
        assertEquals(1, t.size)
        assertEquals(200.0, t[0].km, 0.001)
        assertEquals(5.0, t[0].litros, 0.001)
    }

    @Test fun avisaPioraNoConsumo() {
        val l = listOf(
            ab(1000.0, 4.0, true, 1), ab(1200.0, 5.0, true, 2), // 40
            ab(1400.0, 5.0, true, 3),                            // 40
            ab(1560.0, 5.0, true, 4),                            // 32 -> queda de 20%
        )
        assertNotNull(pioraNoConsumo(l))
    }

    @Test fun semPioraQuandoEstavel() {
        val l = listOf(ab(1000.0, 4.0, true, 1), ab(1200.0, 5.0, true, 2), ab(1400.0, 5.0, true, 3), ab(1595.0, 5.0, true, 4))
        assertNull(pioraNoConsumo(l))
    }

    @Test fun itemRevisaoRestante() {
        val i = ItemRevisao("oleo", "Óleo", 1000, 7302)
        assertEquals(1000, i.restante(7302))
        assertEquals(-50, i.restante(8352))
    }
}
