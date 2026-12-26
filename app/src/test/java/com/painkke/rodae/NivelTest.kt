package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** O óleo com dois prazos: olhar o nível e, no limite, trocar. */
class NivelTest {
    private val hoje = LocalDate.of(2026, 12, 26).toEpochDay()
    private val base = itemNovo("oleo", Moto(kmAtual = 7700)).copy(ultima = 6500, ultimaData = msDoDia(hoje - 16), saber = Saber.CERTO)
    private val oleo = base.copy(intervalo = 2000, olhar = 1000)
    private fun ag(km: Int, ritmo: Double = 40.0) = Agenda(km, ritmo, hoje)

    @Test fun semOSegundoPrazoTudoFicaComoAntes() {
        assertFalse(base.temNivel)
        assertEquals(Estado.AGORA, base.estado(7700, hoje))
        assertEquals("Trocar o óleo: passou 200 km do prazo", base.aviso(7700, hoje))
        assertEquals("a cada 1.000 km ou 1 ano", base.prazoPorExtenso())
        assertFalse(base.copy(olhar = 1000).temNivel) // iguais
        assertNull(base.proximaOlhada())
    }

    @Test fun amareloParaOlharEVermelhoSoNoLimite() {
        assertEquals(Estado.OK, oleo.estado(7400, hoje))
        assertEquals("Olhar o nível em 100 km. Trocar em 1.100 km.", oleo.fraseDoNivel(7400, hoje))
        assertEquals(Estado.OLHAR, oleo.estado(7500, hoje))
        assertEquals(Estado.OLHAR, oleo.estado(7700, hoje))
        assertEquals("Hora de olhar o nível", oleo.tituloDoNivel(7700, hoje))
        assertEquals("Hora de olhar o nível do óleo", oleo.aviso(7700, hoje))
        assertEquals(Estado.PERTO, oleo.estado(8300, hoje))
        assertEquals("Trocar em 200 km", oleo.tituloDoNivel(8300, hoje))
        assertEquals(Estado.AGORA, oleo.estado(8500, hoje))
        assertEquals("Trocar o óleo", oleo.tituloDoNivel(8550, hoje))
        assertEquals(listOf("oleo"), itensPertoDeVencer(listOf(oleo), 7700, hoje).map { it.id })
    }

    @Test fun completarDeixaEmDiaELembraDeNovo() {
        val i = oleo.comNivel(7700, true, msDoDia(hoje))
        assertEquals(Estado.OK, i.estado(7700, hoje))
        assertEquals("Nível conferido", i.tituloDoNivel(7700, hoje))
        assertEquals("Olhar de novo em 500 km. Trocar em 800 km.", i.fraseDoNivel(7700, hoje))
        assertEquals("Completou hoje, com 7.700 km.", i.fraseDaOlhada(hoje))
        assertEquals(8200, i.proximaOlhada())
        assertEquals(Estado.OLHAR, i.estado(8200, hoje))
        // A olhada que cairia depois do limite não aparece
        assertNull(i.comNivel(8200, false, msDoDia(hoje + 9)).proximaOlhada())
        // Completar não empurra a troca
        assertEquals(Estado.AGORA, i.comNivel(8200, true, msDoDia(hoje + 9)).estado(8500, hoje + 12))
    }

    @Test fun tocarDuasVezesNoMesmoKmTrocaAResposta() {
        val i = oleo.comNivel(7700, true, msDoDia(hoje)).comNivel(7700, false, msDoDia(hoje))
        assertEquals(1, i.olhadas.size)
        assertEquals(0, i.vezesQueCompletou)
        assertEquals("Estava no nível hoje, com 7.700 km.", i.fraseDaOlhada(hoje))
    }

    @Test fun trocarZeraAsOlhadasEValeAteOLimite() {
        val i = oleo.comNivel(7500, true, 1).comNivel(7900, true, 2).comNivel(8200, true, 3)
        assertEquals(COMPLETOU_DEMAIS, i.vezesQueCompletou)
        val (m, novos) = registrarServico(listOf(i), setOf("oleo"), 8480, data = msDoDia(hoje))
        assertEquals(listOf("oleo"), m.noPrazo)
        assertTrue(novos[0].niveis.isEmpty())
        assertEquals(9480, novos[0].proximaOlhada())
        assertTrue(registrarServico(listOf(i), setOf("oleo"), 8600, data = msDoDia(hoje)).first.noPrazo.isEmpty())
    }

    @Test fun oTempoTambemManda() {
        val i = oleo.copy(dias = 180, ultimaData = msDoDia(hoje - 181))
        assertEquals(Estado.AGORA, i.estado(6600, hoje))
        assertEquals("Trocar o óleo", i.tituloDoNivel(6600, hoje))
        assertTrue(i.fraseDoNivel(6600, hoje), i.fraseDoNivel(6600, hoje).startsWith("Rodou 100 km com o mesmo óleo. O prazo é de "))
        // O aviso do tempo começa um mês antes: não pode esconder a hora de olhar
        val perto = oleo.copy(dias = 365, ultimaData = msDoDia(hoje - 345))
        assertEquals(Estado.OLHAR, perto.estado(7600, hoje))
        assertEquals(Estado.PERTO, perto.comNivel(7600, false, msDoDia(hoje)).estado(7600, hoje))
    }

    @Test fun oCaminhoMostraAsOlhadas() {
        val i = oleo.comNivel(7700, true, msDoDia(hoje))
        val c = i.caminho(listOf(hoje to 7700), ag(7700))
        assertEquals(listOf(6500, 7700, 8200, 8500), c.map { it.km })
        assertEquals(listOf("SERVICO", "NIVEL", "OLHAR", "PROXIMO"), c.map { it.tipo.name })
        assertEquals(listOf("SERVICO", "AGORA", "PROXIMO"), oleo.caminho(listOf(hoje to 7700), ag(7700)).map { it.tipo.name })
        assertEquals(listOf("SERVICO", "OLHAR", "PROXIMO"), oleo.caminho(emptyList(), ag(6500)).map { it.tipo.name })
    }

    @Test fun naEstradaOlharEParaAgoraSemContarComoTrocado() {
        val marcos = estradaDaRevisao(listOf(oleo), ag(7700), null)
        assertEquals("Olhar o nível do óleo", (marcos[0] as Marco.Agora).itens[0].fazerAgora(7700, hoje))
        assertEquals(8500, (marcos[1] as Marco.Cuidados).km)
    }

    @Test fun escolherOsPrazos() {
        val p = base.prazosDoOleo()
        assertEquals(PrazosDoOleo(1000, 1000), p)
        assertEquals(PrazosDoOleo(1000, 2000), p.comTrocar(2000))
        assertEquals(PrazosDoOleo(2500, 2500), p.comTrocar(2000).comOlhar(2500)) // olhar empurra trocar
        assertEquals(PrazosDoOleo(500, 500), p.comTrocar(500))
        assertEquals(1500, maisQuinhentos(1000)); assertEquals(1500, maisQuinhentos(1200)); assertEquals(1000, menosQuinhentos(1200)); assertEquals(500, menosQuinhentos(500))
        assertEquals("olhar a cada 1.000 km, trocar com 2.000 km ou 1 ano", oleo.prazoPorExtenso())
    }

    @Test fun ficaGuardadoNoBackup() {
        val i = oleo.comNivel(7700, true, 123L).comNivel(8200, false, 456L)
        assertEquals(i, itemDoJson(itemEmJson(i), emptyList(), 0))
        // Quem vem da versão de antes não tem os campos novos
        val velho = itemEmJson(base).apply { remove("olhar"); remove("niveis") }
        assertEquals(base, itemDoJson(velho, emptyList(), 0))
    }
}
