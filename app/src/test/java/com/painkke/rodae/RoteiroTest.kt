package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class RoteiroTest {
    private val zona = ZoneId.of("America/Belem")
    private val saida = LocalDateTime.of(2026, 12, 27, 5, 30).atZone(zona).toInstant().toEpochMilli()
    private fun cfg(maxH: Double = 8.0, autonomia: Double = 168.0) = ConfigViagem(
        saida = saida, velAsfalto = 70.0, velTerra = 35.0, maxHorasDia = maxH,
        autonomiaKm = autonomia, consumoKmL = 40.0, precoLitro = 6.44, zona = zona,
    )
    private fun posto(km: Double) = NaRota(km, "Posto $km", Ponto(0.0, km / 100))
    private fun cidade(km: Double, nome: String, tipo: String = "town") = NaRota(km, nome, Ponto(0.0, km / 100), tipo)
    private fun horaDe(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(zona).toLocalTime()

    @Test fun horasComTerra() {
        val c = cfg()
        assertEquals(1.5, horasAte(70.0, listOf(TrechoKm(35.0, 70.0)), c), 1e-9)
        assertEquals(70.0, kmComHoras(1.5, listOf(TrechoKm(35.0, 70.0)), c, 200.0), 1e-6)
    }

    @Test fun juntaTrechosVizinhos() {
        val j = juntarTrechos(listOf(TrechoKm(10.0, 20.0), TrechoKm(21.0, 30.0), TrechoKm(50.0, 60.0)))
        assertEquals(listOf(TrechoKm(10.0, 30.0), TrechoKm(50.0, 60.0)), j)
    }

    @Test fun tanqueEscolhePostoMaisLongeQueAlcanca() {
        // autonomia segura = 134,4 km
        val p = planoDoTanque(300.0, listOf(posto(60.0), posto(130.0), posto(200.0), posto(250.0)), cfg())
        assertEquals(listOf(130.0, 250.0), p.paradas.map { it.km })
        assertTrue(p.galao.isEmpty())
    }

    @Test fun trechoMaiorQueOTanquePedeGalao() {
        val p = planoDoTanque(600.0, listOf(posto(130.0), posto(372.0)), cfg())
        // 130 → 372 = 242 km (> 168): galão. 372 → 600 = 228 km, sem posto até o fim: galão também.
        assertEquals(2, p.galao.size)
        assertEquals(130.0, p.galao[0].de, 1e-9)
    }

    @Test fun diaTerminaNaCidadeMaiorAntesDoLimite() {
        // 8 h a 70 km/h = 560 km; viagem de 800 km
        val fins = finsDosDias(800.0, emptyList(), listOf(cidade(300.0, "Vila", "village"), cidade(500.0, "Cidade", "town"), cidade(540.0, "Vilinha", "village")), cfg())
        assertEquals(1, fins.size)
        assertEquals("Cidade", fins[0].second?.nome)
    }

    @Test fun viagemCurtaEUmDiaSo() {
        val r = montarRoteiro(140.0, emptyList(), listOf(posto(100.0)), emptyList(), emptyList(), cfg(), "A", "B") { null }
        assertEquals(1, r.dias.size)
        assertEquals(TipoParada.SAIDA, r.paradas.first().tipo)
        assertEquals(TipoParada.CHEGADA, r.paradas.last().tipo)
        // 140 km a 70 km/h = 2 h; com 1 abastecida (na 1ª metade, sem pausa: 10 min)
        val total = (r.chegada - saida) / 60_000
        assertTrue("levou $total min", total in 120..175)
    }

    @Test fun pausaACada1h30() {
        // 300 km a 70 = 4h17 pilotando, sem postos no caminho a considerar (autonomia grande)
        val r = montarRoteiro(300.0, emptyList(), emptyList(), emptyList(), emptyList(), cfg(autonomia = 1000.0), "A", "B") { null }
        val pausas = r.paradas.filter { it.tipo == TipoParada.PAUSA }
        assertEquals(2, pausas.size)
        assertEquals(105.0, pausas[0].km, 0.5) // 1h30 a 70 km/h
        assertEquals("07:00", horaDe(pausas[0].hora).toString())
    }

    @Test fun macapaOiapoqueEmDoisDias() {
        val terra = listOf(TrechoKm(380.0, 490.0))
        val postos = listOf(posto(137.0), posto(230.0), posto(300.0), posto(372.0))
        val cidades = listOf(
            cidade(137.0, "Ferreira Gomes"), cidade(230.0, "Tartarugalzinho"), cidade(300.0, "Amapá"),
            cidade(372.0, "Calçoene"), cidade(590.0, "Oiapoque"),
        )
        val r = montarRoteiro(590.0, terra, postos, cidades, emptyList(), cfg(maxH = 6.0), "Macapá", "Oiapoque") { null }
        assertEquals(2, r.dias.size)
        assertEquals("Calçoene", r.dias[0].termina)
        assertEquals(4, r.abastecidas)
        assertEquals(110.0, r.kmTerra, 1e-9)
        assertTrue(r.alertas.first().grave) // galão: 218 km sem posto
        assertTrue(r.paradas.any { it.tipo == TipoParada.TERRA })
        // Dia 2 começa às 05:30 do dia seguinte
        val inicio2 = r.paradas.first { it.tipo == TipoParada.INICIO_DIA }
        assertEquals("05:30", horaDe(inicio2.hora).toString())
        assertEquals(28, java.time.Instant.ofEpochMilli(inicio2.hora).atZone(zona).dayOfMonth)
        // Gasolina: 590 / 40 = 14,75 L
        assertEquals(14.75, r.litros, 1e-9)
    }

    @Test fun trocarSaidaMudaSoHorarios() {
        val r = montarRoteiro(300.0, emptyList(), emptyList(), emptyList(), emptyList(), cfg(autonomia = 1000.0), "A", "B") { null }
        val umaHoraAntes = r.comSaida(saida - 3_600_000)
        assertEquals(r.paradas.size, umaHoraAntes.paradas.size)
        assertEquals(r.chegada - 3_600_000, umaHoraAntes.chegada)
    }

    @Test fun pedacinhoDeTerraNaoViraParada() {
        val terra = listOf(TrechoKm(17.0, 18.2), TrechoKm(57.0, 57.4))
        val r = montarRoteiro(113.0, terra, emptyList(), emptyList(), emptyList(), cfg(), "Macapá", "Porto Grande") { null }
        assertFalse(r.paradas.any { it.tipo == TipoParada.TERRA })
        assertFalse(r.alertas.any { it.titulo.contains("terra") })
        assertEquals(1.6, r.kmTerra, 1e-9) // mas entra na conta do tempo
    }

    @Test fun dicaDeChuvaNuncaMandaSairDeMadrugada() {
        val r = montarRoteiro(113.0, emptyList(), emptyList(), emptyList(), emptyList(), cfg(), "Macapá", "Porto Grande") { null }
        // Chove forte a partir das 5h; de madrugada, nada. Saindo às 5h30, só dá para adiantar meia hora
        val inicio = saida / 1000 - 5 * 3600 - 1800 // meia-noite
        val clima = r.paradas.map { SerieClima(LongArray(24) { inicio + it * 3600L }, IntArray(24) { h -> if (h < 5) 0 else 90 }, DoubleArray(24)) }
        assertEquals(null, sugerirSaida(r, clima, zona))
        assertTrue(mudancaDeDia(r, -30, zona))
        assertFalse(mudancaDeDia(r, -60, zona))
        assertTrue(mudancaDeDia(r, 90, zona))
        // Quem sai às 16h não recebe dica de sair mais tarde e chegar de noite
        assertFalse(mudancaDeDia(r.comSaida(saida + 11 * 3_600_000L), 90, zona))
    }

    @Test fun dicaDeChuvaApareceQuandoEDeDia() {
        val r = montarRoteiro(113.0, emptyList(), emptyList(), emptyList(), emptyList(), cfg(), "Macapá", "Porto Grande") { null }.comSaida(saida + 3 * 3_600_000L)
        val inicio = saida / 1000 - 5 * 3600 - 1800
        // Saída às 8h30 com chuva a partir das 9h: saindo 2h antes, chega seco
        val clima = r.paradas.map { SerieClima(LongArray(24) { inicio + it * 3600L }, IntArray(24) { h -> if (h < 9) 10 else 80 }, DoubleArray(24)) }
        val (delta, chance) = sugerirSaida(r, clima, zona)!!
        assertEquals(10, chance)
        assertTrue(delta < 0)
    }

    @Test fun maiorTrechoSemBorracharia() {
        val t = maiorTrechoSem(500.0, listOf(posto(100.0), posto(150.0)))
        assertEquals(150.0, t.de, 1e-9)
        assertEquals(500.0, t.ate, 1e-9)
        assertFalse(t.km < 300)
    }
}
