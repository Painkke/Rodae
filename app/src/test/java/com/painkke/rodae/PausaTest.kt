package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Pausar a viagem: o tempo e o percurso da pausa não entram. */
class PausaTest {
    private val min = 60_000L

    @Test fun aPausaNaoContaNoTempo() {
        assertEquals(60 * min, tempoRodando(0, 60 * min, 0, 0))
        // Pausou aos 60 minutos; já passaram mais 35
        assertEquals(60 * min, tempoRodando(0, 95 * min, 0, 60 * min))
        assertEquals(35 * min, tempoParado(95 * min, 0, 60 * min))
        // Continuou por mais 20
        assertEquals(80 * min, tempoRodando(0, 115 * min, 35 * min, 0))
        assertEquals(35 * min, tempoParado(115 * min, 35 * min, 0))
    }

    @Test fun aViagemSalvaMostraSoOTempoRodando() {
        val v = Viagem("1", 0, 115 * min, 94.0, 80.0, 35 * min)
        assertEquals(80 / 60.0, v.horas, 1e-9)
        assertEquals(1.0, Viagem("1", 0, 60 * min, 50.0).horas, 1e-9)
    }

    @Test fun oPercursoSeSeparaNaPausa() {
        val p = (0..6).map { Ponto(it.toDouble(), 0.0) }
        assertEquals(listOf(7), trechosDoPercurso(p, emptyList()).map { it.size })
        assertEquals(listOf(3, 4), trechosDoPercurso(p, listOf(3)).map { it.size })
        // Um ponto sozinho não vira linha, e um corte fora do percurso não atrapalha
        assertEquals(listOf(6), trechosDoPercurso(p, listOf(6, 99, 0)).map { it.size })
        assertEquals(0, trechosDoPercurso(emptyList(), listOf(1)).size)
    }

    @Test fun aViagemAbertaVoltaIgual() {
        val a = Aberta("123", 123, 94.25, 78.0, 5 * min, 9000, 9500, listOf(10, 44))
        assertEquals(a, abertaDoJson(a.emJson()))
        assertEquals(a.copy(quebras = emptyList()), abertaDoJson(a.copy(quebras = emptyList()).emJson()))
        assertNull(abertaDoJson("{"))
        assertNull(abertaDoJson("{}"))
    }
}
