package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MontagemTest {
    @Test
    fun `as partes cobrem de zero a cem sem buraco`() {
        val e = Etapa.values()
        assertEquals(0, e.first().de)
        for (i in 1 until e.size) assertEquals(e[i - 1].ate, e[i].de)
        assertTrue(e.last().ate < 100)
    }

    @Test
    fun `a barra so anda para a frente e nunca passa da parte`() {
        var antes = -1.0
        Etapa.values().forEach { e ->
            for (s in 0..300) {
                val p = porcentagem(e, s.toDouble())
                assertTrue("$e aos $s s", p >= antes && p < e.ate)
                antes = p
            }
        }
        // Relógio do celular mexido no meio: não vai para trás do começo da parte
        assertEquals(Etapa.TERRA.de.toDouble(), porcentagem(Etapa.TERRA, -50.0), 0.001)
    }

    @Test
    fun `cada parte passa a vez e cancelar ignora o que chega depois`() {
        val n = Montagem.comecar("Macapá", " Serra do Navio ", 1000)
        assertEquals("Macapá até Serra do Navio", Montagem.titulo)
        assertEquals(0.0, Montagem.quanto(1000), 0.001)
        Montagem.acabou(Etapa.LUGARES, Achado("Macapá e Serra do Navio"), 5000)
        assertEquals(Etapa.ROTA, Montagem.etapa)
        assertEquals(8.0, Montagem.quanto(5000), 0.001)
        Montagem.acabou(Etapa.CLIMA, Achado("x", ok = false), 6000)
        assertTrue(Montagem.quanto(6000) < 100)
        Montagem.terminar()
        assertEquals(100.0, Montagem.quanto(6000), 0.001)
        assertTrue(Montagem.vale(n))
        Montagem.cancelar()
        assertFalse(Montagem.vale(n))
        Montagem.comecar("", "Oiapoque", 0)
        assertEquals("Daqui até Oiapoque", Montagem.titulo)
        assertTrue(Montagem.achados.isEmpty())
    }

    @Test
    fun `lista com virgula e e`() {
        assertEquals("Macapá", emLista(listOf("Macapá")))
        assertEquals("Macapá e Oiapoque", emLista(listOf("Macapá", "Oiapoque")))
        assertEquals("Macapá, Calçoene e Oiapoque", emLista(listOf("Macapá", "Calçoene", "Oiapoque")))
    }

    @Test
    fun `o achado do apoio fala das cidades do meio`() {
        val t = Trajeto(listOf(Ponto(0.0, -51.0), Ponto(1.0, -51.0)), 200.0)
        fun c(km: Double, nome: String, tipo: String = "town") = NaRota(km, nome, Ponto(0.0, -51.0), tipo)
        fun d(cidades: List<NaRota>, postos: Int) = DadosRota(t, List(postos) { c(50.0, "Posto $it") }, cidades, emptyList(), emptyList(), emptyList())
        assertEquals("Porto Grande", achadoDoApoio(d(listOf(c(1.0, "Macapá", "city"), c(100.0, "Porto Grande"), c(199.0, "Serra do Navio")), 3)))
        assertEquals("A, B e mais 1", achadoDoApoio(d(listOf(c(40.0, "A"), c(80.0, "B"), c(120.0, "C")), 3)))
        assertEquals("3 postos no caminho", achadoDoApoio(d(listOf(c(90.0, "Vila", "village")), 3)))
        assertEquals("nada marcado no mapa", achadoDoApoio(d(emptyList(), 0)))
    }

    @Test
    fun `a motinho sai da garagem e para antes da bandeira`() {
        assertEquals(CenaMontando.DE, CenaMontando.motoX(0.0))
        assertTrue(CenaMontando.motoX(100.0) + 12 <= CenaMontando.BANDEIRA_X)
        // Tudo dentro do meio do desenho, que aparece em qualquer celular
        assertTrue(CenaMontando.CASA_X >= Cena.X0 && CenaMontando.BANDEIRA_X + 21 <= Cena.X0 + Cena.MIOLO)
    }
}
