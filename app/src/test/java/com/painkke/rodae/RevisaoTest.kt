package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RevisaoTest {
    private val itens = itensPadrao(Moto(kmAtual = 7302))
    private fun item(id: String) = itens.first { it.id == id }
    private fun frases(i: ItemRevisao) = i.servico.run { listOf(fazer, pergunta, aCada, ultima, registro) } + i.aviso(7302)

    @Test fun correnteSeLubrificaENaoSeTroca() {
        val c = item("corrente")
        assertEquals("Lubrificou a corrente?", c.servico.pergunta)
        assertEquals("Lubrificar a cada", c.servico.aCada)
        assertEquals("Última lubrificação com", c.servico.ultima)
        assertEquals("Lubrificação da corrente", c.servico.registro)
        frases(c).forEach { assertFalse(it, it.contains("troc", ignoreCase = true)) }
    }

    @Test fun cadaPecaTemAsSuasPalavras() {
        itens.forEach { i -> assertFalse(i.id, i.servico.pergunta == "Fez este serviço?") }
        assertEquals(itens.size, itens.map { it.servico.pergunta }.toSet().size)
        assertEquals("Trocou o óleo?", item("oleo").servico.pergunta)
        assertEquals("Troca da vela", item("vela").servico.registro)
    }

    @Test fun situacaoEmPalavras() {
        val c = item("corrente") // a cada 500 km, contando desde 7.302
        assertEquals("faltam 500 km", c.situacao(7302))
        assertEquals("falta 1 km", c.situacao(7801))
        assertEquals("chegou a hora", c.situacao(7802))
        assertEquals("passou 1.030 km do prazo", c.situacao(8832))
        assertEquals("Lubrificar a corrente: faltam 100 km", c.aviso(7702))
    }

    @Test fun registrarUmServicoNaoMexeNosOutros() {
        val (m, novos) = registrarServico(itens, setOf("corrente"), 7700, 12.5, data = 1)
        assertEquals(listOf("corrente"), m.itens)
        assertEquals(7700, m.km)
        assertEquals(12.5, m.valor, 0.001)
        assertEquals(listOf("corrente"), m.noPrazo)
        assertEquals(500, novos.first { it.id == "corrente" }.restante(7700))
        assertEquals(itens.map { it.id }, novos.map { it.id })
        assertEquals(itens.filter { it.id != "corrente" }, novos.filter { it.id != "corrente" })
    }

    @Test fun servicoAtrasadoNaoContaNoPrazo() {
        val (m, _) = registrarServico(itens, setOf("oleo", "corrente"), 7302 + 600)
        assertEquals(listOf("oleo", "corrente"), m.itens)
        assertEquals(listOf("oleo"), m.noPrazo) // o óleo é a cada 1.000; a corrente passou dos 500
        assertTrue(registrarServico(itens, setOf("corrente"), 7802).first.noPrazo == listOf("corrente"))
    }
}
