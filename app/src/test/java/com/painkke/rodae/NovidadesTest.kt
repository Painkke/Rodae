package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** Testes da v0.8: animação, diário, retrospectiva e bagagem. */
class NovidadesTest {
    private val zona = ZoneId.of("America/Belem")
    private fun t(ano: Int, mes: Int, dia: Int, h: Int = 12) =
        LocalDateTime.of(ano, mes, dia, h, 0).atZone(zona).toInstant().toEpochMilli()

    // ---------- Animação ----------

    @Test fun suavizarComecaETerminaCerto() {
        assertEquals(0.0, suavizar(-1.0), 1e-9)
        assertEquals(0.0, suavizar(0.0), 1e-9)
        assertEquals(0.5, suavizar(0.5), 1e-9)
        assertEquals(1.0, suavizar(1.0), 1e-9)
        assertEquals(1.0, suavizar(3.0), 1e-9)
        assertTrue(suavizar(0.1) < 0.1)
    }

    @Test fun indiceAteKmAchaOTrechoCerto() {
        val ac = doubleArrayOf(0.0, 1.0, 2.5, 4.0)
        assertEquals(0, indiceAteKm(ac, 0.0))
        assertEquals(0, indiceAteKm(ac, 0.99))
        assertEquals(1, indiceAteKm(ac, 1.0))
        assertEquals(2, indiceAteKm(ac, 3.9))
        assertEquals(3, indiceAteKm(ac, 10.0))
        assertEquals(-1, indiceAteKm(DoubleArray(0), 1.0))
    }

    @Test fun pontoInterpoladoFicaNoMeio() {
        val linha = listOf(Ponto(0.0, 0.0), Ponto(0.0, 0.02))
        val ac = kmAcumulado(linha)
        val meio = pontoInterpolado(linha, ac, ac.last() / 2)
        assertEquals(0.01, meio.lon, 1e-6)
        assertEquals(linha.last(), pontoInterpolado(linha, ac, 999.0))
    }

    // ---------- Diário ----------

    @Test fun notasDaViagemPeloHorario() {
        val v = Viagem("v1", t(2026, 5, 1, 8), t(2026, 5, 1, 12), 100.0)
        val notas = listOf(
            Nota("a", t(2026, 5, 1, 7), null, null, "antes"),
            Nota("b", t(2026, 5, 1, 10), 0.0, -51.0, "durante"),
            Nota("c", t(2026, 5, 1, 12) + 5 * 60_000, null, null, "logo depois"),
            Nota("d", t(2026, 5, 2, 10), null, null, "outro dia"),
        )
        assertEquals(listOf("b", "c"), notasDaViagem(v, notas).map { it.id })
    }

    // ---------- Retrospectiva ----------

    @Test fun retrospectivaSomaSoOAnoPedido() {
        val viagens = listOf(
            Viagem("1", t(2026, 3, 10), t(2026, 3, 10, 14), 120.0, 90.0),
            Viagem("2", t(2026, 3, 20), t(2026, 3, 20, 13), 80.0),
            Viagem("3", t(2026, 7, 5), t(2026, 7, 5, 18), 300.0, 100.0),
            Viagem("x", t(2025, 12, 30), t(2025, 12, 30, 14), 999.0),
        )
        val abast = listOf(
            Abastecimento(t(2026, 3, 1), 0.0, 4.0, 6.5, odometro = 7300.0),
            Abastecimento(t(2026, 8, 1), 0.0, 5.0, 6.0, odometro = 7900.0, valorPago = 30.0),
            Abastecimento(t(2025, 1, 1), 0.0, 9.0, 6.0, odometro = 1000.0),
        )
        val manut = listOf(Manutencao(t(2026, 4, 1), 7400, listOf("oleo"), 45.0))
        val conq = mapOf("a" to t(2026, 1, 2), "b" to t(2025, 6, 1))
        val carimbos = mapOf("Santana/AP" to t(2026, 3, 10), "Macapá/AP" to t(2025, 1, 1))
        val r = resumoDoAno(2026, viagens, abast, manut, conq, carimbos, emptyList(), zona)

        assertEquals(3, r.viagens)
        // Hodômetro diz 600 km, viagens dizem 500: vale o maior.
        assertEquals(600.0, r.km, 0.01)
        assertEquals(300.0, r.maiorViagemKm, 0.01)
        assertEquals(100.0, r.velMax, 0.01)
        assertEquals(9.0, r.litros, 0.01)
        // Consumo só entre tanques cheios: 600 km com os 5 L do segundo abastecimento
        assertEquals(120.0, r.consumo, 0.01)
        assertEquals(26.0 + 30.0, r.gastoCombustivel, 0.01)
        assertEquals(1, r.manutencoes)
        assertEquals(1, r.conquistas)
        assertEquals(listOf("Santana/AP"), r.cidadesNovas)
        assertEquals(7 to 300.0, r.melhorMes)
    }

    @Test fun anoSemNadaFicaVazio() {
        val r = resumoDoAno(2020, emptyList(), emptyList(), emptyList(), emptyMap(), emptyMap(), emptyList(), zona)
        assertTrue(r.vazio)
        assertEquals(null, r.melhorMes)
    }

    @Test fun anosComDadosIncluiOAtual() {
        val anos = anosComDados(listOf(Viagem("1", t(2024, 1, 1), t(2024, 1, 1, 13), 10.0)), emptyList(), t(2026, 12, 21))
        assertEquals(listOf(2026, 2024), anos)
    }

    @Test fun fraseMudaComOsKm() {
        assertTrue(fraseDoAno(0.0).contains("garagem"))
        assertTrue(fraseDoAno(20_000.0).contains("volta na Terra"))
    }

    // ---------- Bagagem ----------

    @Test fun bagagemTemTiposSemItemRepetidoDentro() {
        assertTrue(BAGAGEM.size >= 4)
        BAGAGEM.forEach { (tipo, itens) -> assertEquals("repetido em $tipo", itens.size, itens.distinct().size) }
    }
}
