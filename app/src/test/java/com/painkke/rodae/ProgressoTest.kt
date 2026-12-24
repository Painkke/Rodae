package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** A foto do painel: um km só para a moto inteira, e a conta de cada peça desde o último serviço dela. */
class ProgressoTest {
    private val hoje = LocalDate.of(2026, 12, 24).toEpochDay()
    private val dia14 = LocalDate.of(2026, 12, 14).toEpochDay()
    private fun item(id: String, cada: Int, ultima: Int, dias: Int = 0, data: Long = 0L, saber: Saber = Saber.CERTO) = ItemRevisao(id, id, cada, ultima, dias, data, saber)
    private val corrente = item("corrente", 500, 6750)
    private val oleo = item("oleo", 1000, 6702)
    private val pneus = item("pneus", 12000, 0)

    @Test fun umaFotoAndaAContaDeTodasAsPecas() {
        val antes = listOf(corrente, oleo, pneus).map { it.andamento(7060, hoje, null) }
        val depois = listOf(corrente, oleo, pneus).map { it.andamento(7302, hoje, 7060) }
        assertEquals(listOf(310, 358, 7060), antes.map { it.rodou })
        assertEquals(listOf(552, 600, 7302), depois.map { it.rodou })
        assertEquals(listOf(-52, 400, 4698), depois.map { it.falta })
        assertEquals(listOf("passou 52 km", "faltam 400 km", "faltam 4.698 km"), depois.map { it.curto })
    }

    @Test fun aBarraSeparaOQueJaTinhaRodadoDoQueRodouAgora() {
        val a = oleo.andamento(7302, hoje, 7060)
        assertEquals(0.358f, a.antes, 0.001f); assertEquals(0.242f, a.novo, 0.001f)
        // Vencida, a barra enche e não passa da ponta
        val c = corrente.andamento(7302, hoje, 7060)
        assertEquals(1f, c.antes + c.novo, 0.001f); assertEquals(0.62f, c.antes, 0.001f)
        // Sem leitura de antes não tem pedaço laranja
        assertEquals(0f, oleo.andamento(7302, hoje, null).novo, 0f)
        // Serviço feito depois da última leitura: só conta o que rodou depois dele
        val nova = item("corrente", 500, 7200).andamento(7302, hoje, 7060)
        assertEquals(0f, nova.antes, 0f); assertEquals(102f / 500, nova.novo, 0.001f)
    }

    @Test fun fazerOServicoZeraSoAquelaPeca() {
        val (_, novos) = registrarServico(listOf(corrente, oleo), setOf("corrente"), 7302, 0.0, msDoDia(hoje))
        assertEquals(listOf(0, 600), novos.map { it.andamento(7302, hoje, 7060).rodou })
        assertEquals(listOf(500, 400), novos.map { it.andamento(7302, hoje, 7060).falta })
    }

    @Test fun oQueNaoContaPorKmNaoMostraKm() {
        val cal = item("calibragem", 0, 0, 15, msDoDia(hoje - 14)).andamento(7302, hoje, 7060)
        assertNull(cal.rodou); assertEquals("falta 1 dia", cal.curto); assertEquals(0f, cal.novo, 0f)
        assertEquals("contar", item("vela", 12000, 0, saber = Saber.FALTA).andamento(7302, hoje, 7060).curto)
        assertEquals("conferir", item("vela", 12000, -4698, saber = Saber.NAO_LEMBRA).andamento(7302, hoje, 7060).curto)
        // Óleo com o ano quase vencido: quem manda é o tempo
        assertNull(item("oleo", 6000, 7000, 365, msDoDia(hoje - 360)).andamento(7302, hoje, 7060).rodou)
    }

    @Test fun aLeituraDeAntes() {
        val l = listOf(dia14 - 20 to 6500, dia14 to 7060, hoje to 7302)
        assertEquals(dia14 to 7060, leituraAnterior(l, 7302, hoje))
        assertEquals(dia14 to 7060, leituraAnterior(l.dropLast(1) + (hoje - 2 to 7302), 7302, hoje))
        assertNull(leituraAnterior(listOf(hoje to 7302), 7302, hoje))
        assertNull(leituraAnterior(emptyList(), 0, hoje))
    }

    @Test fun corrigirParaMenosTiraORegistroErrado() {
        val l = comLeitura(listOf(dia14 to 7060, hoje - 1 to 73026), 7302, hoje)
        assertEquals(listOf(dia14 to 7060, hoje to 7302), l)
        // Duas leituras no mesmo dia: vale a última
        assertEquals(listOf(dia14 to 7060, hoje to 7310), comLeitura(l, 7310, hoje))
    }

    @Test fun oCaminhoDoOleo() {
        val ag = Agenda(7302, 25.0, hoje)
        val c = oleo.copy(ultimaData = msDoDia(dia14 - 11)).caminho(listOf(dia14 - 20 to 6500, dia14 to 7060, hoje to 7302), ag)
        assertEquals(listOf(6702, 7060, 7302, 7702), c.map { it.km })
        assertEquals(listOf("SERVICO", "LEITURA", "AGORA", "PROXIMO"), c.map { it.tipo.name })
        assertEquals(listOf(dia14 - 11, dia14, hoje, hoje + 16), c.map { it.dia })
        // Vencida: a hora de fazer aparece antes da leitura de agora
        assertEquals(listOf(6750, 7060, 7250, 7302), corrente.caminho(listOf(dia14 to 7060, hoje to 7302), ag).map { it.km })
        // Acabou de fazer: só o serviço e o próximo
        assertEquals(listOf(7302, 7802), item("corrente", 500, 7302).caminho(listOf(dia14 to 7060, hoje to 7302), ag).map { it.km })
        assertTrue(item("calibragem", 0, 0, 15).caminho(emptyList(), ag).isEmpty())
        assertTrue(oleo.copy(saber = Saber.FALTA).caminho(emptyList(), ag).isEmpty())
    }

    @Test fun osTextos() {
        assertEquals("rodou 600 de 1.000 km desde a última troca", oleo.fraseDoCaminho(oleo.andamento(7302, hoje, 7060)))
        assertEquals("rodou uns 552 de 500 km desde a última lubrificação", corrente.copy(saber = Saber.QUASE).let { it.fraseDoCaminho(it.andamento(7302, hoje, null)) })
        assertEquals("rodou 7.302 de 12.000 km desde 0 km", pneus.fraseDoCaminho(pneus.andamento(7302, hoje, null)))
        assertEquals(listOf("faltam 400 km", "falta 1 km", "chegou a hora", "passou 52 km"), listOf(400, 1, 0, -52).map(::textoDaFalta))
    }

    @Test fun avisaQuandoONumeroPareceErrado() {
        assertNull(avisoDoKm(7302, 7060)); assertNull(avisoDoKm(7302, 7302)); assertNull(avisoDoKm(7302, 0))
        assertTrue(avisoDoKm(6900, 7060)!!.contains("menos do que os 7.060"))
        assertTrue(avisoDoKm(73026, 7060)!!.contains("65.966 km a mais"))
        // O painel mecânico traz a casa decimal no fim
        assertEquals(7302, lerHodometro("073026", 7060))
        assertFalse(lerHodometro("073026", 7060) == 73026)
    }
}
