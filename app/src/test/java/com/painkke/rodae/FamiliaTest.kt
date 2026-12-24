package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class FamiliaTest {
    private val zona = ZoneId.systemDefault()
    private val saida = LocalDateTime.of(2026, 12, 25, 6, 0).atZone(zona).toInstant().toEpochMilli()

    private fun plano(km: Double, maxHoras: Double = 8.0, origem: String = "Macapá", destino: String = "Serra do Navio", terra: List<TrechoKm> = emptyList(), meio: List<Ponto> = emptyList()): PlanoCompleto {
        val t = Trajeto(List(101) { Ponto(0.034567 + it * km / 11_120, -51.066789) }, km)
        fun n(k: Double, nome: String, tipo: String = "town") = NaRota(k, nome, t.ponto(k), tipo)
        val cidades = (1..(km / 100).toInt()).map { n(it * 100.0, "Cidade $it") }
        val d = DadosRota(t, (0..(km / 100).toInt()).map { n(it * 100.0 + 1, "Posto $it") }, cidades, emptyList(), terra, emptyList())
        val cfg = ConfigViagem(saida, autonomiaKm = 168.0, consumoKmL = 40.0, maxHorasDia = maxHoras, zona = zona)
        return PlanoCompleto("p", origem, destino, t.pontos.first(), t.pontos.last(), meio, d, cfg, montarRoteiroDe(d, cfg, origem, destino), emptyList(), null, emptyList())
    }

    @Test
    fun `conta a viagem na primeira pessoa`() {
        val p = plano(197.0, terra = listOf(TrechoKm(103.0, 197.0)))
        val l = linhasParaFamilia(p)
        assertEquals("Vou para Serra do Navio", tituloParaFamilia(p))
        assertEquals("Saio de Macapá", l.first().titulo)
        assertEquals("Chego em Serra do Navio", l.last().titulo)
        assertEquals("94 km, mais devagar", l.first { it.tipo == TipoParada.TERRA }.detalhe)
        assertTrue(l.any { it.titulo == "Cidade 1" && it.detalhe.startsWith("gasolina") })
    }

    @Test
    fun `sem nome da cidade e na volta para casa o texto continua certo`() {
        assertEquals("Pego a estrada", linhasParaFamilia(plano(60.0, origem = AQUI)).first().titulo)
        val volta = plano(150.0, destino = "Macapá", meio = listOf(Ponto(0.7, -51.41)))
        assertEquals("Vou dar uma volta de moto", tituloParaFamilia(volta))
        assertEquals("Chego de volta", linhasParaFamilia(volta).last().titulo)
        assertTrue(linkDaRota(volta).endsWith("&waypoints=0.70000,-51.41000"))
    }

    @Test
    fun `viagem comprida perde as paradas rapidas e guarda onde dorme`() {
        val p = plano(1500.0, maxHoras = 6.0, destino = "Longe")
        val todas = linhasParaFamilia(p)
        val curta = resumir(todas, 10)
        assertTrue(todas.size > 10)
        assertEquals(todas.filter { it.forte }, curta.filter { it.forte })
        assertEquals(curta, curta.sortedBy { it.hora })
        assertTrue(curta.none { it.tipo == TipoParada.PAUSA })
        assertEquals(todas, resumir(todas, 99))
    }

    @Test
    fun `o texto tem os horarios e nao entrega o endereco de casa`() {
        val um = textoParaFamilia(plano(197.0))
        assertTrue(um.startsWith("*Vou para Serra do Navio*\nSaio sexta, 25/12, às 06:00.\nDevo chegar lá pelas "))
        assertTrue("origin=0.03,-51.07&" in um)
        assertFalse("0.0345" in um)
        val dois = textoParaFamilia(plano(700.0, maxHoras = 6.0, destino = "Longe"))
        assertTrue("No caminho, durmo em Cidade" in dois)
        assertTrue("Devo chegar sábado, 26/12, lá pelas" in dois)
    }

    @Test
    fun `mapa de papel cobre qualquer lugar do pais`() {
        val d = DadosMapa.ler(java.io.File("src/main/res/raw/mapa_ap.json").let { if (it.exists()) it else java.io.File("app/src/main/res/raw/mapa_ap.json") }.takeIf { it.exists() }?.readText() ?: return)
        val pontos = listOf(Ponto(-1.45, -48.5), Ponto(-30.0, -51.2))
        val v = Vista.enquadrar(pontos, 198, 160, 24, 20, 24, 18, escMin = 0.5)
        assertTrue(pontos.all { v.dentro(it) })
        assertTrue(mapaDePapel(d, v).px.all { it ushr 24 == 0xFF })
    }
}
