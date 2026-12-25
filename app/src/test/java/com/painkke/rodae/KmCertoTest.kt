package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A casa decimal do painel não pode virar dezenas de milhares de km. */
class KmCertoTest {
    private val dia = 86_400_000L
    private val t0 = 1_798_000_000_000L
    private fun ab(d: Int, km: Int, litros: Double = 3.0) = Abastecimento(t0 + d * dia, 0.0, litros, 7.0, km.toDouble())

    @Test fun entendeOKmDoJeitoQueFoiDigitado() {
        listOf("7700", "7.700", "7,700", "7700.0", "7700,5", "7.700,0", "7,700.0", " 7 700 ", "7700.", "7700.000").forEach { assertEquals(it, 7700, parseInt(it)) }
        assertEquals(112480, parseInt("112.480")); assertEquals(1012480, parseInt("1.012.480")); assertEquals(77000, parseInt("77000"))
        assertNull(parseInt("")); assertNull(parseInt("km")); assertNull(parseInt(",5")); assertNull(parseInt("77.a"))
    }

    @Test fun estranhaOPuloESugereSemACasaDecimal() {
        assertTrue(pulouDemais(77000, 7302, 1)); assertEquals(7700, semCasaDecimal(77000, 7302, 1))
        assertFalse(pulouDemais(7700, 7302, 1)); assertNull(semCasaDecimal(7700, 7302, 1))
        assertNull(semCasaDecimal(40000, 7302, 1)) // 4.000 também não combina
        assertFalse(pulouDemais(12000, 7302, 30)) // um mês sem anotar
        assertFalse(pulouDemais(50000, 0, 0)) // primeira vez
    }

    @Test fun achaOAbastecimentoErrado() {
        val lista = listOf(ab(0, 7302), ab(2, 7500), ab(4, 77000))
        val e = kmsEstranhos(lista, 7302, null, emptySet())
        assertEquals(listOf(KmEstranho(t0 + 4 * dia, 77000, 7500, 7700)), e)
        assertTrue(kmsEstranhos(lista, 7302, null, setOf(t0 + 4 * dia)).isEmpty())
        // Dois seguidos com o mesmo erro, e depois um certo
        val dois = kmsEstranhos(lista + ab(5, 77350) + ab(6, 7800), 7302, null, emptySet())
        assertEquals(listOf(7700, 7735), dois.map { it.sugestao })
        assertTrue(kmsEstranhos(listOf(ab(0, 7302), ab(2, 7500)), 7302, null, emptySet()).isEmpty())
    }

    @Test fun oConsertoDesceTudoQueFoiSomadoEmCima() {
        val c = Conserto(listOf(77000 to 7700))
        assertEquals(7700, c.novo(77000)); assertEquals(7730, c.novo(77030)); assertEquals(7302, c.novo(7302))
        // Correção pequena: só o mesmo número
        val p = Conserto(listOf(7700 to 7690))
        assertEquals(7690, p.novo(7700)); assertEquals(7750, p.novo(7750)); assertTrue(Conserto(listOf(5 to 5)).vazio)
    }

    @Test fun oKmConfiavelPulaOErrado() {
        assertEquals(7500, kmConfiavel(7302, listOf(1L to 7302, 3L to 7500, 5L to 77000)))
        assertEquals(7700, kmConfiavel(7302, listOf(1L to 7302, 3L to 7500, 5L to 77000, 5L to 7700)))
    }

    @Test fun asMedalhasDeKmSaemEAsOutrasFicam() {
        val salvas = setOf("primeira_gota", "medidor", "mil_grau", "estradeiro", "volta_brasil", "pe_leve", "madrugador")
        val certos = listOf(ab(0, 7302), ab(2, 7500, 4.9))
        val moto = Moto(consumoPadrao = 40.0, kmAtual = 7700)
        val d = DadosConquista(moto, 7302, certos, emptyList(), false, Documentos(), kmProvado = 7500)
        assertEquals(setOf("mil_grau", "estradeiro", "volta_brasil", "pe_leve"), medalhasSemBase(salvas, d, MEDALHAS_DE_KM + MEDALHAS_DE_TANQUE))
        assertEquals(198, d.kmComApp)
        // Só digitar o km não dá medalha; a foto ou a viagem dá
        assertEquals(0, DadosConquista(moto.copy(kmAtual = 99000), 7302, certos, emptyList(), false, Documentos(), kmProvado = 7302).kmComApp)
        assertTrue(medalhasSemBase(salvas, d.copy(kmProvado = 8400), setOf("mil_grau")).isEmpty())
        // Um tanque "de 14.000 km" não é pé leve
        val errado = d.copy(abastecimentos = certos + ab(4, 77000))
        assertTrue("pe_leve" in medalhasSemBase(salvas, errado, MEDALHAS_DE_TANQUE))
    }
}
