package com.painkke.rodae

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A selfie de prova só vale na frente da prefeitura. */
class PrefeituraTest {
    private val macapa = lugarNoApp("Macapá", "AP")!!
    private val naPorta = Ponto(0.04080, -51.05760)
    private val bairro = Ponto(0.0349, -51.0794)
    private fun prova(cidade: String, v: Veredito, detectada: String? = "Macapá/AP", quando: Long = 1000, m: Int? = 2300) =
        Prova(cidade, "x.jpg", quando, 0.0, 0.0, detectada, 10, v, m)

    @Test fun oCasoDoColega() {
        val c = conferirLugar(bairro, 12, macapa, true)
        assertEquals(Veredito.NAO_VALEU, c.veredito)
        assertTrue("${c.metros}", c.metros!! in 1500..3000)
        assertFalse(c.veredito.vale)
        assertEquals("A foto foi tirada a 2,3 km da prefeitura. Não conta no desafio.", prova("Macapá", Veredito.NAO_VALEU).motivo())
    }

    @Test fun naFrenteVale() {
        val c = conferirLugar(naPorta, 8, macapa)
        assertEquals(Veredito.PREFEITURA, c.veredito)
        assertEquals("Avenida FAB", c.rua)
        // O nome da cidade errado no mapa não tira a prova de quem está na porta
        assertEquals(Veredito.PREFEITURA, conferirLugar(naPorta, 8, macapa, false).veredito)
    }

    @Test fun oErroDoGpsContaSoAteCemMetros() {
        val lugar = LugarDaCidade(listOf(Prefeitura(Ponto(0.0, 0.0))), null)
        val a280 = Ponto(0.0, 0.00252)
        assertEquals(Veredito.NAO_VALEU, conferirLugar(a280, 10, lugar).veredito)
        assertEquals(Veredito.PREFEITURA, conferirLugar(a280, 90, lugar).veredito)
        assertEquals(Veredito.NAO_VALEU, conferirLugar(Ponto(0.0, 0.0040), 2000, lugar).veredito)
    }

    @Test fun semAPrefeituraNoMapaValeOCentro() {
        val mazagao = lugarNoApp("Mazagão", "AP")!!
        assertTrue(mazagao.prefeituras.isEmpty())
        assertEquals(Veredito.CIDADE, conferirLugar(Ponto(-0.1150, -51.2850), 10, mazagao).veredito)
        val longe = conferirLugar(bairro, 10, mazagao, false)
        assertEquals(Veredito.NAO_VALEU, longe.veredito)
        assertTrue(longe.peloCentro)
        val nada = LugarDaCidade(emptyList(), null)
        assertEquals(Veredito.CIDADE, conferirLugar(bairro, 10, nada, true).veredito)
        assertEquals(Veredito.NAO_VALEU, conferirLugar(bairro, 10, nada, false).veredito)
        assertEquals(Veredito.CONFERIR, conferirLugar(bairro, 10, nada, null).veredito)
        assertEquals(Veredito.CONFERIR, conferirLugar(bairro, 10, null, true).veredito)
    }

    @Test fun asDezesseisCidadesTemCentroEAsPrefeiturasFicamPertoDele() {
        MUNICIPIOS_AP.forEach { m ->
            val l = lugarNoApp(m, "AP")
            assertTrue(m, l?.centro != null)
            l!!.prefeituras.forEach { assertTrue(m, distanciaKm(it.ponto, l.centro!!) < 3.0) }
        }
        assertNull(lugarNoApp("Macapá", "PA"))
        // Nenhuma prefeitura vale pela cidade vizinha
        assertEquals(Veredito.NAO_VALEU, conferirLugar(PREFEITURAS_AP.getValue("Santana")[0].ponto, 10, macapa).veredito)
    }

    @Test fun leOMapaSemConfundirComACamara() {
        val j = JSONObject(
            """{"elements":[
            {"type":"node","lat":-0.03,"lon":-51.17,"tags":{"place":"city","name":"Santana"}},
            {"type":"way","center":{"lat":-0.0307,"lon":-51.1782},"tags":{"amenity":"townhall","name":"Prefeitura Municipal","addr:street":"Rua Um"}},
            {"type":"way","center":{"lat":-0.0418,"lon":-51.1753},"tags":{"amenity":"townhall","name":"Câmara Municipal"}},
            {"type":"node","lat":-0.05,"lon":-51.18,"tags":{"office":"government","name":"Prefeitura - Secretaria de Obras"}},
            {"type":"node","lat":-0.0310,"lon":-51.1780,"tags":{"amenity":"townhall"}}]}""",
        )
        val l = lerPrefeituras(j, "Santana")
        assertEquals(2, l.prefeituras.size)
        assertEquals("Rua Um", l.prefeituras[0].rua)
        assertEquals(-0.03, l.centro!!.lat, 1e-9)
        assertEquals(l, lugarDoJson(lugarEmJson(l, 5)))
        assertNull(lerPrefeituras(j, "Outra").centro)
    }

    @Test fun oQueDaParaSaberSemInternetNaoEspera() {
        val oiapoque = lugarNoApp("Oiapoque", "AP")!!
        // Longe demais: nem precisa saber a rua da prefeitura
        assertEquals(Veredito.NAO_VALEU, conferirLugar(bairro, 10, lugarNaHora(null, oiapoque, bairro), false).veredito)
        // Na cidade: a prefeitura pode estar no mapa, então pergunta antes
        assertNull(lugarNaHora(null, oiapoque, Ponto(3.8430, -51.8350)))
        assertEquals(macapa, lugarNaHora(macapa, null, bairro))
        assertNull(lugarNaHora(null, null, bairro))
    }

    @Test fun carimboDeCidadeVisitadaFica() {
        // Estava em Macapá, só longe da prefeitura
        val p = prova("Macapá", Veredito.NAO_VALEU)
        val r = acertarCarimbos("AP", listOf(p), listOf(p.copy(veredito = Veredito.CONFERIR)), mapOf("Macapá/AP" to 1000L), emptyMap())
        assertEquals(mapOf("Macapá/AP" to 1000L), r.carimbos)
        assertEquals(listOf("Macapá"), r.sairam.map { it.cidade })
        assertTrue(r.carimbosTirados.isEmpty())
    }

    @Test fun carimboDeOutraCidadeSaiEEntraOCerto() {
        val p = prova("Oiapoque", Veredito.NAO_VALEU)
        val antes = listOf(p.copy(veredito = Veredito.CONFERIR))
        val r = acertarCarimbos("AP", listOf(p), antes, mapOf("Oiapoque/AP" to 1000L, "Santana/AP" to 5L), emptyMap())
        assertEquals(mapOf("Santana/AP" to 5L, "Macapá/AP" to 1000L), r.carimbos)
        assertEquals(listOf("Oiapoque/AP"), r.carimbosTirados)
        assertEquals(listOf("Macapá/AP"), r.carimbosNovos)
        // Já tinha passado lá antes da foto: o carimbo não veio dela
        assertEquals(mapOf("Oiapoque/AP" to 7L), acertarCarimbos("AP", listOf(p), antes, mapOf("Oiapoque/AP" to 7L), emptyMap()).carimbos)
        // Uma viagem gravada passou lá: fica, com a data da viagem
        assertEquals(2000L, acertarCarimbos("AP", listOf(p), antes, mapOf("Oiapoque/AP" to 1000L), mapOf(2000L to listOf("Oiapoque/AP"))).carimbos["Oiapoque/AP"])
    }

    @Test fun oAvisoDeProblemaNaoViraAtalho() {
        // Em reforma: continua precisando estar na frente
        assertEquals(Veredito.NAO_VALEU, conferirLugar(bairro, 10, macapa, true, Problema.REFORMA).veredito)
        assertEquals(Veredito.PREFEITURA, conferirLugar(naPorta, 10, macapa, true, Problema.REFORMA).veredito)
        // Mudou de endereço: vai no dossiê com aviso, carimba a cidade, mas não conta sozinho
        val v = conferirLugar(bairro, 10, macapa, true, Problema.MUDOU).veredito
        assertEquals(Veredito.AVISO, v)
        assertFalse(v.vale); assertTrue(v.naCidade)
        // Longe demais, nem com aviso, mesmo sendo a cidade certa
        assertEquals(Veredito.NAO_VALEU, conferirLugar(Ponto(0.0850, -51.0750), 100, macapa, true, Problema.MUDOU).veredito)
        // Onde o mapa não tem a prefeitura, avisar não piora nada
        assertEquals(Veredito.CIDADE, conferirLugar(Ponto(-0.1150, -51.2850), 10, lugarNoApp("Mazagão", "AP"), true, Problema.NAO_EXISTE).veredito)
        // De outra cidade não vale, com aviso ou sem
        val santana = PREFEITURAS_AP.getValue("Santana")[0].ponto
        assertEquals(Veredito.NAO_VALEU, conferirLugar(santana, 10, macapa, false, Problema.NAO_EXISTE).veredito)
        assertEquals(Veredito.CONFERIR, conferirLugar(bairro, 10, null, null, Problema.MAPA).veredito)
        // Tem que explicar
        assertFalse(Problema.MUDOU.explicado("  sim "))
        assertTrue(Problema.MUDOU.explicado("Agora fica na praça"))
        assertTrue(Problema.REFORMA.explicado(""))
        val p = prova("Macapá", Veredito.AVISO).copy(problema = Problema.MUDOU, explicacao = "Agora fica na praça.")
        assertEquals("Mudou de endereço: Agora fica na praça. Vai no dossiê, e quem homologa decide. O app não conta sozinho.", p.motivo())
        assertEquals(setOf("Macapá"), mapOf("Macapá" to p).paraODossie(desafioAmapa()).keys)
        assertTrue(mapOf("Macapá" to p).valendo(desafioAmapa()).isEmpty())
        assertEquals("A 38 m da prefeitura. Em reforma ou interditada.", prova("Macapá", Veredito.PREFEITURA, m = 38).copy(problema = Problema.REFORMA).motivo())
        assertEquals(listOf("um dois", "tres"), "um dois tres".chunkedPorPalavra(8))
    }

    @Test fun soContaOQueVale() {
        val d = desafioAmapa()
        val provas = listOf(prova("Macapá", Veredito.NAO_VALEU), prova("Santana", Veredito.PREFEITURA), prova("Mazagão", Veredito.CONFERIR), prova("Porto Grande", Veredito.CIDADE), prova("Belém", Veredito.PREFEITURA)).associateBy { it.cidade }
        assertEquals(setOf("Santana", "Porto Grande"), provas.valendo(d).keys)
    }

    @Test fun oAvisoExplicaOQueMudou() {
        assertNull(avisoDaRevisao(emptyList(), emptyList(), emptyList(), emptyList()))
        val t = avisoDaRevisao(listOf(prova("Oiapoque", Veredito.NAO_VALEU, m = 420_000)), listOf("Oiapoque/AP"), listOf("Macapá/AP"), listOf("Turista"))!!
        assertTrue(t, "Oiapoque: a foto foi tirada a 420 km da prefeitura.\nEla não conta mais no desafio." in t)
        assertTrue(t, "Saiu do passaporte: Oiapoque. Entrou: Macapá." in t)
        assertTrue(t, "A medalha Turista contava" in t)
    }
}
