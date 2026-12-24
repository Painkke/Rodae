package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MapaPixelTest {
    private val dados = DadosMapa.ler(File("src/main/res/raw/mapa_ap.txt").readText())
    private fun sede(nome: String) = dados.municipio(nome)!!.sede

    @Test fun osDezesseisMunicipiosEstaoNoMapa() {
        assertEquals(MUNICIPIOS_AP.map { semAcento(it) }.toSet(), dados.municipios.map { semAcento(it.nome) }.toSet())
        assertEquals("Macapá", dados.capital)
    }

    /** Cidade na beira do rio pode cair no pixel vizinho, mas nunca longe do próprio município. */
    @Test fun cadaCidadeEstaNoProprioMunicipio() {
        val m = desenharMapa(dados, Vista.enquadrar(dados.cantos, 216, 250, 7, 16, 7, 16))
        dados.municipios.forEach { mu ->
            val x = m.vista.x(mu.sede)
            val y = m.vista.y(mu.sede)
            val emVolta = (-2..2).flatMap { dy -> (-2..2).map { dx -> m.municipioEm(x + dx, y + dy)?.nome } }
            assertTrue("${mu.nome}: $emVolta", mu.nome in emVolta)
        }
    }

    @Test fun tocarNaCidadeEscolheEla() {
        val m = desenharMapa(dados, Vista.enquadrar(dados.cantos, 216, 250, 7, 16, 7, 16))
        dados.municipios.forEach { assertEquals(it.nome, m.municipioTocado(m.vista.x(it.sede), m.vista.y(it.sede))?.nome) }
        val mata = Ponto(2.1, -53.6) // no meio do mato, longe de qualquer sede
        assertEquals("Laranjal do Jari", m.municipioTocado(m.vista.x(mata), m.vista.y(mata))?.nome)
        assertEquals(null, m.municipioTocado(2, 2))
        assertEquals(null, m.municipioEm(-1, 500))
    }

    @Test fun soCobreOQueEstaDesenhado() {
        assertTrue(dados.cobre(listOf(sede("Macapá"), sede("Oiapoque"), sede("Laranjal do Jari"))))
        assertFalse(dados.cobre(listOf(sede("Macapá"), Ponto(-1.4558, -48.4902)))) // Belém
        assertFalse(dados.cobre(emptyList()))
    }

    @Test fun enquadrarDeixaTudoDentroDasMargens() {
        val rota = listOf(sede("Macapá"), sede("Ferreira Gomes"), sede("Calçoene"), sede("Oiapoque"))
        val v = Vista.enquadrar(rota, 190, 160, 16, 20, 60, 30)
        rota.forEach { p ->
            assertTrue("${v.x(p)}", v.x(p) in 15..131)
            assertTrue("${v.y(p)}", v.y(p) in 19..131)
        }
        // Ida e volta pela conta da janela
        val p = v.ponto(v.x(rota[0].lon), v.y(rota[0].lat))
        assertEquals(rota[0].lat, p.lat, 1e-9)
        assertEquals(rota[0].lon, p.lon, 1e-9)
    }

    @Test fun rotaDeUmLugarSoNaoQuebra() {
        val v = Vista.enquadrar(listOf(sede("Macapá"), sede("Macapá")), 120, 100, 5, 5, 5, 5)
        assertTrue(v.dentro(sede("Macapá")))
        riscarRota(desenharMapa(dados, v), listOf(sede("Macapá")), doubleArrayOf(0.0))
    }

    @Test fun municipioVisitadoFicaAceso() {
        val v = Vista.canto(-55.02, 4.66, 22.6, 119, 130)
        val apagado = desenharMapa(dados, v, emptySet())
        val aceso = desenharMapa(dados, v, setOf("Oiapoque"))
        fun mudou(nome: String) = apagado.px.indices.count { i -> apagado.municipioEm(i % v.w, i / v.w)?.nome == nome && apagado.px[i] != aceso.px[i] }
        assertTrue(mudou("Oiapoque") > 300)
        assertEquals(0, mudou("Laranjal do Jari"))
    }

    /** O chão não pode "ferver" quando o mapa anda com a moto: o mesmo lugar tem sempre a mesma cor. */
    @Test fun texturaFicaPresaAoLugar() {
        val a = desenharMapa(dados, Vista(-4550, -160, 88.0, 120, 100))
        val b = desenharMapa(dados, Vista(-4547, -158, 88.0, 120, 100))
        var iguais = 0
        var total = 0
        for (y in 10 until 85) for (x in 10 until 105) {
            if (a.municipioEm(x, y) == null) continue
            total++
            if (a.px[y * 120 + x] == b.px[(y - 2) * 120 + x - 3]) iguais++
        }
        assertTrue("$iguais de $total", total > 1000 && iguais >= total * 0.98)
    }

    @Test fun etiquetasNaoSeCobremNemSaemDoMapa() {
        val pedidos = (0 until 6).map { PedidoEtiqueta("n$it", 40 + it * 14, 50 + (it % 2) * 6, 34, 11, 6) }
        val postas = colocarEtiquetas(pedidos, 160, 120, listOf(Caixa(0, 0, 50, 20)), (0 until 120).map { 80 to it })
        assertTrue(postas.isNotEmpty())
        val l = postas.values.toList()
        l.forEach { assertTrue(it.x >= 3 && it.y >= 3 && it.x + it.w <= 157 && it.y + it.h <= 117) }
        for (i in l.indices) for (j in i + 1 until l.size) assertEquals(0, l[i].cruza(l[j]))
    }

    @Test fun etiquetaNuncaFicaEmCimaDoProibido() {
        val botao = Caixa(60, 0, 40, 30)
        val pedido = listOf(PedidoEtiqueta("a", 64, 24, 30, 10))
        assertTrue(colocarEtiquetas(pedido, 140, 100)["a"]!!.cruza(botao) > 0)
        assertEquals(0, colocarEtiquetas(pedido, 140, 100, proibido = listOf(botao))["a"]!!.cruza(botao))
    }

    @Test fun etiquetaQueNaoCabeFicaDeFora() =
        assertTrue(colocarEtiquetas(listOf(PedidoEtiqueta("grande", 20, 20, 90, 12)), 60, 60).isEmpty())
}

class CenaGaragemTest {
    private val fundo = IntArray(Cena.LARG * Cena.ALT) { 0xFF202E42.toInt() }
    private val moto = IntArray(128 * 96) { if (it % 7 == 0) 0 else 0xFFF2722B.toInt() }
    private val mapa = DadosMapa.ler(File("src/main/res/raw/mapa_ap.txt").readText()).let { desenharMapa(it, Vista.canto(-55.02, 4.66, 22.6, Cena.MAPA_W, Cena.MAPA_H)) }
    private fun foto() = IntArray(Cena.FOTO_W * Cena.FOTO_H) { 0xFF4BA067.toInt() }

    @Test fun montaComQualquerQuantidadeDeMedalhasEFotos() {
        val cenas = (0..17).map { n -> montarGaragem(fundo, mapa, moto, 128, 96, n, List(n % 6) { foto() }, n % 2 == 1) }
        cenas.forEach { assertEquals(Cena.LARG * Cena.ALT, it.size) }
        // A prateleira enche: cada etapa muda o desenho
        val dia = listOf(0, 1, 3, 6, 9).map { montarGaragem(fundo, mapa, moto, 128, 96, it, emptyList(), false).toList() }
        dia.zipWithNext().forEach { (a, b) -> assertNotEquals(a, b) }
    }

    @Test fun todaPecaDaRevisaoTemLugarNaMoto() {
        val pecas = PECAS.map { it.id }.toSet() + setOf("comandos", "farol", "gasolina")
        TipoMoto.values().forEach { t ->
            val p = pontosDaMoto(t.id)
            assertEquals(t.nome, pecas, p.keys)
            p.values.forEach { (x, y) -> assertTrue("${t.nome} $x,$y", x in 0 until 128 && y in 11 until 96) }
        }
    }

    @Test fun quadroTemOTamanhoPedido() {
        val (px, w, h) = montarQuadro(mapa, 33, 5, 4, false)
        assertEquals(Cena.MAPA_W + 18, w)
        assertEquals(Cena.MAPA_H + 33 + 8 + 4, h)
        assertEquals(w * h, px.size)
    }
}

class KmNaViagemTest {
    private val reta = (0..100).map { Ponto(0.0, it / 111.19) } // um ponto por km
    private val kms = kmAcumulado(reta)

    @Test fun achaOKmPelaPosicao() {
        assertEquals(40.0, kmNaViagem(Ponto(0.002, 40 / 111.19), reta, kms, 12.0)!!, 0.6)
    }

    @Test fun longeDaRotaNaoSabe() = assertEquals(null, kmNaViagem(Ponto(0.2, 0.3), reta, kms, 12.0))

    @Test fun naVoltaUsaOKmEsperado() {
        val idaEVolta = reta + reta.reversed().drop(1)
        val k = kmAcumulado(idaEVolta)
        val lugar = Ponto(0.0, 30 / 111.19)
        assertEquals(30.0, kmNaViagem(lugar, idaEVolta, k, 25.0)!!, 0.6)
        assertEquals(170.0, kmNaViagem(lugar, idaEVolta, k, 160.0)!!, 0.6)
    }
}
