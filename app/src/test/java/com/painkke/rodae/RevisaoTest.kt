package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class RevisaoTest {
    private val hoje = LocalDate.of(2026, 12, 23).toEpochDay()
    private fun dia(a: Int, m: Int, d: Int) = LocalDate.of(a, m, d).toEpochDay()
    private val tambor = PerfilMoto(discoFrente = false)
    private val itens = itensPadrao(Moto(kmAtual = 7302), tambor).map { it.copy(saber = Saber.CERTO) }
    private fun item(id: String) = itens.first { it.id == id }
    private fun frases(i: ItemRevisao) = i.servico.run { listOf(fazer, pergunta, botao, botaoLongo, aCada, ultima, registro, quando) } + i.aviso(7302, hoje)

    // ---------- As palavras ----------

    @Test fun correnteSeLubrificaENaoSeTroca() {
        val s = item("corrente").servico
        assertEquals("Lubrificar a corrente", s.fazer)
        assertEquals("Lubrificou a corrente?", s.pergunta)
        assertEquals("Lubrifiquei", s.botao)
        assertEquals("Lubrificar a cada", s.aCada)
        assertEquals("Última lubrificação", s.ultima)
        assertEquals("Lubrificação da corrente", s.registro)
        assertEquals("Quando foi a última lubrificação da corrente?", s.quando)
        frases(item("corrente")).forEach { assertFalse(it, it.contains("troc", ignoreCase = true)) }
    }

    @Test fun cadaPecaTemAsSuasPalavras() {
        assertEquals(PECAS.size, PECAS.map { it.servico.pergunta }.toSet().size)
        assertEquals(PECAS.size, PECAS.map { it.id }.toSet().size)
        assertEquals("Trocou o óleo?", peca("oleo").servico.pergunta)
        assertEquals("Troca da vela", peca("vela").servico.registro)
        assertEquals("Calibrei", peca("calibragem").servico.botao)
        PECAS.forEach { p -> assertTrue(p.id, p.curto.length <= 8) }
        PECAS.forEach { p -> assertTrue(p.id, p.km > 0 || p.dias > 0) }
        PECAS.forEach { p -> assertTrue(p.id, passosDaPeca(p.id, PerfilMoto()).size in 3..4) }
    }

    @Test fun pecaDesconhecidaNaoDerruba() {
        val p = peca("inventada")
        assertEquals("inventada", p.nome)
        assertTrue(p.servico.pergunta.isNotBlank())
    }

    @Test fun situacaoEmPalavras() {
        val c = item("corrente") // a cada 500 km, contando desde 7.302
        assertEquals("faltam 500 km", c.situacao(7302, hoje))
        assertEquals("falta 1 km", c.situacao(7801, hoje))
        assertEquals("chegou a hora", c.situacao(7802, hoje))
        assertEquals("passou 1.030 km do prazo", c.situacao(8832, hoje))
        assertEquals("Lubrificar a corrente: faltam 100 km", c.aviso(7702, hoje))
        assertEquals("Lubrificar em 100 km", c.titulo(7702, hoje))
        assertEquals("Passou 52 km do prazo", c.titulo(7854, hoje))
    }

    @Test fun oTempoTambemVence() {
        val f = itemNovo("fluido", Moto(kmAtual = 7302)).copy(saber = Saber.CERTO, ultimaData = msDoDia(dia(2024, 12, 11)))
        assertEquals(-12, f.faltaDias(hoje))
        assertEquals(Estado.AGORA, f.estado(7302, hoje))
        assertEquals("passou 12 dias do prazo", f.situacao(7302, hoje))
        assertEquals("Passou 12 dias do prazo. Última troca em dezembro de 2024.", f.explicacao(Agenda(7302, 30.0, hoje)))
        val cal = itemNovo("calibragem", Moto(kmAtual = 7302)).copy(saber = Saber.CERTO, ultimaData = msDoDia(hoje - 14))
        assertEquals("Calibrar amanhã", cal.titulo(7302, hoje))
        assertEquals(Estado.PERTO, cal.estado(7302, hoje))
        assertEquals("falta 1 dia", cal.situacao(7302, hoje))
    }

    @Test fun valeOQueChegarPrimeiro() {
        val oleo = item("oleo").copy(intervalo = 6000, dias = 365, ultimaData = msDoDia(hoje - 350))
        assertTrue(oleo.mandaOTempo(7302, hoje)) // 15 dias contra 6.000 km
        assertEquals("faltam 15 dias", oleo.situacao(7302, hoje))
        assertEquals(Estado.PERTO, oleo.estado(7302, hoje))
        assertFalse(oleo.mandaOTempo(7302 + 5990, hoje))
        assertEquals("faltam 10 km", oleo.situacao(7302 + 5990, hoje))
    }

    @Test fun semContarAUltimaVezNaoAparecCheia() {
        val nova = itensPadrao(Moto(kmAtual = 7302))
        assertTrue(nova.all { it.saber == Saber.FALTA })
        assertTrue(nova.all { it.vida(7302, hoje) == 0f })
        assertTrue(itensPertoDeVencer(nova, 7302, hoje).isEmpty())
        // Quem já tinha contado a última troca de óleo no cadastro da moto não conta de novo
        assertEquals(Saber.CERTO, itensPadrao(Moto(kmAtual = 7302, kmUltimaTroca = 6700)).first { it.id == "oleo" }.saber)
    }

    @Test fun quemJaUsavaNaoPerdeOQueAnotou() {
        val feitas = listOf(Manutencao(msDoDia(dia(2026, 12, 3)), 7350, listOf("oleo"), 45.0))
        // Registrou a troca: continua certo, e agora com a data
        val oleo = itemAntigo("oleo", "Óleo do motor", 1000, 7350, feitas, 7302)
        assertEquals(Saber.CERTO, oleo.saber)
        assertEquals("Última troca em 03/dez, com 7.350 km.", oleo.fraseDaUltima(hoje))
        // Mudou o prazo e o km da última vez na mão: continua valendo
        val corrente = itemAntigo("corrente", "Lubrificar corrente", 700, 7100, feitas, 7302)
        assertEquals(listOf(700, 7100), listOf(corrente.intervalo, corrente.ultima))
        assertEquals(Origem.MEU, corrente.origem)
        assertEquals("Corrente", corrente.nome)
        // Nunca mexeu: a barra estava cheia sem ninguém ter contado nada
        assertEquals(Saber.FALTA, itemAntigo("pneus", "Pneus", 12000, 7302, feitas, 7302).saber)
        // Os freios agora se olham a cada 6.000 km, em vez de trocar a cada 8.000
        assertEquals(6000, itemAntigo("freio", "Freios (lona/pastilha)", 8000, 7302, feitas, 7302).intervalo)
        assertEquals(9000, itemAntigo("freio", "Freios (lona/pastilha)", 9000, 7302, feitas, 7302).intervalo)
    }

    // ---------- Qualquer moto ----------

    @Test fun asPecasMudamComAMoto() {
        fun ids(p: PerfilMoto) = pecasPadrao(p)
        assertEquals(listOf("oleo", "corrente", "relacao", "freio", "pneus", "calibragem", "vela", "filtro"), ids(tambor))
        val scooter = ids(perfilPadrao("scooter"))
        assertTrue("correia" in scooter && "oleo_trans" in scooter && "fluido" in scooter && "radiador" in scooter)
        assertTrue("corrente" !in scooter && "relacao" !in scooter)
        assertTrue("oleo_carda" in ids(perfilPadrao("custom")))
        assertTrue("fluido" !in ids(tambor) && "fluido" in ids(perfilPadrao("trail")))
        listOf("street", "scooter", "trail", "bigtrail", "esportiva", "custom").forEach { t ->
            val l = ids(perfilPadrao(t))
            assertTrue(t, l.size <= MAX_PECAS && l.size % 2 == 0)
            assertTrue(t, pecasPossiveis(perfilPadrao(t)).containsAll(l))
        }
    }

    @Test fun osDoisLadosDaMotoFicamIguais() {
        val (e, d) = ladosDasPecas(pecasPadrao(tambor))
        assertEquals(listOf("filtro", "relacao", "corrente", "pneus"), e)
        assertEquals(listOf("vela", "oleo", "freio", "calibragem"), d)
        for (t in Transmissao.values()) for (n in 0 until 8) {
            val p = PerfilMoto(t, n and 1 > 0, n and 2 > 0, n and 4 > 0)
            val ids = pecasPadrao(p)
            val (a, b) = ladosDasPecas(ids)
            assertEquals("$p", ids.toSet(), (a + b).toSet())
            assertEquals("$p", ids.size, a.size + b.size)
            assertTrue("$p $a $b", kotlin.math.abs(a.size - b.size) <= 1 && a.size <= 5 && b.size <= 5)
        }
        // A pessoa pode escolher outras peças: qualquer escolha até o limite continua equilibrada
        val todas = pecasPossiveis(PerfilMoto(radiador = true))
        for (n in 1 until (1 shl todas.size)) {
            val ids = todas.filterIndexed { i, _ -> n shr i and 1 == 1 }
            if (ids.size > MAX_PECAS) continue
            val (a, b) = ladosDasPecas(ids)
            assertTrue("$ids", (a + b).toSet() == ids.toSet() && a.size + b.size == ids.size && kotlin.math.abs(a.size - b.size) <= 1)
        }
    }

    @Test fun freioFalaDiscoOuTambor() {
        assertEquals("a lona", oqueTrocaNoFreio(tambor))
        assertEquals("a pastilha e a lona", oqueTrocaNoFreio(PerfilMoto()))
        assertEquals("a pastilha", oqueTrocaNoFreio(perfilPadrao("trail")))
        assertFalse(passosDaPeca("freio", tambor).any { it.first.contains("disco") })
        assertFalse(passosDaPeca("freio", perfilPadrao("trail")).any { it.first.contains("tambor") })
    }

    @Test fun aConferenciaSoPedeOQueAMotoTem() {
        val pop = passosDaConferencia(tambor.copy(manete = false), Calibragem(25, 29, 36))
        assertEquals(listOf("oleo", "pneus", "corrente", "freio", "comandos", "luzes", "gasolina"), pop.map { it.id })
        assertEquals("25 na frente, 29 atrás", pop[1].pronto)
        assertNull(pop.first { it.id == "freio" }.extra)
        val scooter = passosDaConferencia(perfilPadrao("scooter"), Calibragem())
        assertTrue(scooter.any { it.id == "correia" } && scooter.any { it.id == "radiador" } && scooter.none { it.id == "corrente" })
        assertFalse(scooter.first { it.id == "comandos" }.texto.contains("manete"))
    }

    // ---------- Registrar ----------

    @Test fun registrarUmServicoNaoMexeNosOutros() {
        val (m, novos) = registrarServico(itens, setOf("corrente"), 7700, 12.5, data = 1)
        assertEquals(listOf("corrente"), m.itens)
        assertEquals(7700, m.km)
        assertEquals(12.5, m.valor, 0.001)
        assertEquals(listOf("corrente"), m.noPrazo)
        assertEquals(500, novos.first { it.id == "corrente" }.faltaKm(7700))
        assertEquals(itens.map { it.id }, novos.map { it.id })
        assertEquals(itens.filter { it.id != "corrente" }, novos.filter { it.id != "corrente" })
    }

    @Test fun servicoAtrasadoNaoContaNoPrazo() {
        val (m, _) = registrarServico(itens, setOf("oleo", "corrente"), 7302 + 600)
        assertEquals(listOf("oleo", "corrente"), m.itens)
        assertEquals(listOf("oleo"), m.noPrazo) // o óleo é a cada 1.000; a corrente passou dos 500
        assertEquals(listOf("corrente"), registrarServico(itens, setOf("corrente"), 7802).first.noPrazo)
    }

    @Test fun olharOFreioNaoEhTrocar() {
        val (m, novos) = registrarServico(itens, setOf("freio_ok"), 7900, data = msDoDia(hoje))
        assertEquals(listOf("freio_ok"), m.itens)
        assertEquals("Conferência dos freios", nomeDoFeito("freio_ok"))
        assertEquals("Troca da lona ou pastilha", nomeDoFeito("freio"))
        assertEquals(7900, novos.first { it.id == "freio" }.ultima)
    }

    @Test fun primeiraVez() {
        val ag = Agenda(7302, 30.0, hoje)
        val oleo = itemNovo("oleo", Moto(kmAtual = 7302))
        assertEquals(listOf(QuandoFoi.DIAS, QuandoFoi.SEMANAS, QuandoFoi.SEI, QuandoFoi.NAO_LEMBRO), opcoesDeQuando(oleo))
        assertEquals(7302 - 630, oleo.contada(QuandoFoi.SEMANAS, ag).ultima)
        assertEquals("Última troca em 02/dez, com uns 6.672 km.", oleo.contada(QuandoFoi.SEMANAS, ag).fraseDaUltima(hoje))
        assertEquals(6810, oleo.contada(QuandoFoi.SEI, ag, 6810).ultima)
        val esquecido = oleo.contada(QuandoFoi.NAO_LEMBRO, ag)
        assertEquals(Estado.AGORA, esquecido.estado(7302, hoje))
        assertEquals("Confira logo", esquecido.titulo(7302, hoje))
        assertFalse(esquecido.explicacao(ag).contains("6.302"))
        val pneus = itemNovo("pneus", Moto(kmAtual = 7302))
        assertTrue(QuandoFoi.NUNCA in opcoesDeQuando(pneus))
        assertEquals(4698, pneus.contada(QuandoFoi.NUNCA, ag).faltaKm(7302))
        assertEquals("Ainda é a peça que veio na moto.", pneus.contada(QuandoFoi.NUNCA, ag).fraseDaUltima(hoje))
        PECAS.forEach { p -> opcoesDeQuando(itemNovo(p.id, Moto(kmAtual = 7302))).let { o -> assertTrue(p.id, o.size in 3..5 && o.last() == QuandoFoi.NAO_LEMBRO) } }
        // Moto nova, com poucos km: a conta não fica negativa
        assertEquals(0, itemNovo("oleo", Moto(kmAtual = 200)).contada(QuandoFoi.SEMANAS, Agenda(200, 30.0, hoje)).ultima)
    }

    // ---------- Datas, viagem e estrada ----------

    private val sabado = viagemMarcada("p1", "Macapá → Porto Grande", msDoDia(dia(2026, 12, 26)), 113.0)
    private val ag = Agenda(7302, 30.0, hoje, sabado)
    private val pop = itens.map {
        when (it.id) {
            "corrente" -> it.copy(ultima = 6750, ultimaData = msDoDia(dia(2026, 12, 5)))
            "oleo" -> it.copy(ultima = 6702, ultimaData = msDoDia(dia(2026, 12, 3)))
            else -> it
        }
    }

    @Test fun aViagemContaIdaEVolta() {
        assertEquals(226, sabado.km)
        assertTrue(sabado.idaEVolta)
        assertEquals(113, viagemMarcada("p2", "Macapá → Macapá", 0, 113.0).km)
        assertEquals(7392, ag.kmNaSaida)
        assertEquals(7618, ag.kmNaVolta)
        assertEquals(dia(2026, 12, 29), ag.diaDoKm(7702)) // depois da viagem
        assertEquals(dia(2026, 12, 26), ag.diaDoKm(7500)) // no meio dela
        assertEquals(hoje, ag.diaDoKm(7000))
        assertNull(Agenda(7302, 0.0, hoje).diaDoKm(8000)) // sem saber o ritmo, não inventa data
    }

    @Test fun textosDaPecaEscolhida() {
        assertEquals("Passou 52 km do prazo. Última lubrificação em 05/dez, com 6.750 km.", pop.first { it.id == "corrente" }.explicacao(ag))
        assertEquals("em 400 km, após a viagem", pop.first { it.id == "oleo" }.resumo(ag))
        assertEquals("fazer agora", pop.first { it.id == "corrente" }.resumo(ag))
        assertEquals("Trocar em 400 km, lá pelo dia 29/12. Última troca em 03/dez, com 6.702 km.", pop.first { it.id == "oleo" }.explicacao(ag))
        assertEquals("O óleo aguenta e sobram 84\u00A0km.", recadoDaViagem(pop, ag).first)
    }

    @Test fun oQueVenceNoCaminhoSeFazAntes() {
        val oleo = pop.first { it.id == "oleo" }.copy(ultima = 6500) // vence com 7.500, no meio da viagem
        val l = pop.map { if (it.id == "oleo") oleo else it }
        assertTrue(oleo.venceNaViagem(ag))
        val (texto, alerta) = recadoDaViagem(l, ag)
        assertTrue(alerta)
        assertEquals("Vence no caminho: trocar o óleo. Faça antes de sair.", texto)
        val estrada = estradaDaRevisao(l, ag, 12000)
        val antes = estrada.filterIsInstance<Marco.Cuidados>().first()
        assertEquals(Marco.Lugar.ANTES_DA_VIAGEM, antes.lugar)
        assertTrue(antes.itens.any { it.id == "oleo" })
        assertTrue(estrada.indexOf(antes) < estrada.indexOfFirst { it is Marco.Viagem })
    }

    @Test fun estradaDoDesenho() {
        val e = estradaDaRevisao(pop, ag, 12000)
        assertEquals(listOf("corrente"), (e[0] as Marco.Agora).itens.map { it.id })
        assertFalse((e[1] as Marco.Viagem).alerta)
        val p = e.filterIsInstance<Marco.Cuidados>()
        assertEquals(7702, p[0].km)
        assertEquals(setOf("oleo", "corrente"), p[0].itens.map { it.id }.toSet())
        assertEquals(dia(2026, 12, 29), p[0].dia)
        assertEquals(Marco.Lugar.DEPOIS_DA_VIAGEM, p[0].lugar)
        assertEquals(8202, p[1].km)
        assertEquals(listOf("corrente"), p[1].itens.map { it.id })
        assertEquals("meio de janeiro", quando(p[1].dia!!, hoje))
        assertEquals(12000, (e.last() as Marco.Geral).km)
        assertEquals("maio", quando((e.last() as Marco.Geral).dia!!, hoje))
    }

    @Test fun viagemCompridaNaoTrava() {
        // 1.180 km com corrente a cada 500: uma vez antes de sair e outras no caminho
        val longe = Agenda(7302, 30.0, hoje, viagemMarcada("p3", "Macapá → Oiapoque", msDoDia(hoje + 2), 590.0))
        val e = estradaDaRevisao(pop, longe, 12000, paradas = 6)
        assertEquals(6, e.filterIsInstance<Marco.Cuidados>().size)
        assertTrue(e.filterIsInstance<Marco.Cuidados>().any { it.lugar == Marco.Lugar.NA_VIAGEM })
        // No próprio dia da saída, sem ritmo conhecido, também termina
        estradaDaRevisao(pop, Agenda(7302, 0.0, hoje, viagemMarcada("p4", "A → B", msDoDia(hoje), 900.0)), 12000)
        estradaDaRevisao(emptyList(), ag, null).let { assertEquals(1, it.size) }
    }

    @Test fun datasComoSeFala() {
        assertEquals("hoje", quando(hoje, hoje))
        assertEquals("amanhã", quando(hoje + 1, hoje))
        assertEquals("dia 29/12", quando(dia(2026, 12, 29), hoje))
        assertEquals("lá pelo começo de fevereiro", laPor(dia(2027, 2, 5), hoje))
        assertEquals("lá por maio", laPor(dia(2027, 5, 20), hoje))
        assertEquals("maio de 2028", quando(dia(2028, 5, 20), hoje))
        assertEquals("05/dez", diaPassado(dia(2026, 12, 5), hoje))
        assertEquals("dezembro de 2024", diaPassado(dia(2024, 12, 5), hoje))
        assertEquals("6.000 km ou 1 ano", textoDoPrazo(6000, 365))
        assertEquals("2 anos", textoDoPrazo(0, 730))
        assertEquals("15 dias", textoDoPrazo(0, 15))
        assertEquals("6 meses", textoDoPrazo(0, 180))
    }

    @Test fun ritmoSaiDosRegistros() {
        assertEquals(30.0, ritmoDaMoto(emptyList(), 30, hoje), 0.01)
        assertEquals(30.0, ritmoDaMoto(listOf(hoje - 3 to 7000, hoje to 7300), 30, hoje), 0.01) // três dias é pouco
        assertEquals(50.0, ritmoDaMoto(listOf(hoje - 20 to 6302, hoje - 4 to 7000, hoje to 7302), 30, hoje), 0.01)
        assertEquals(0.0, ritmoDaMoto(listOf(hoje - 300 to 100), 0, hoje), 0.01)
    }

    // ---------- Revisão geral e quem cuida ----------

    @Test fun revisaoGeral() {
        assertEquals(6000, revisaoPassada(7302, 6000))
        assertEquals(12000, proximaRevisao(6000, 6000))
        // Moto nova: a primeira é a dos 1.000, e quem já passou dela vai para a dos 6.000
        assertEquals(1000, proximaRevisao(revisaoPassada(300, 6000), 6000))
        assertEquals(6000, proximaRevisao(revisaoPassada(1500, 6000), 6000))
        assertEquals(6000, proximaRevisao(revisaoFeita(1000, 1010, 6000), 6000))
        assertEquals(12000, revisaoFeita(12000, 11900, 6000))
        assertEquals(24000, revisaoFeita(12000, 25300, 6000)) // ficou sem ir: não deve as antigas
        val ag = Agenda(11620, 30.0, hoje)
        val moto = pop.map {
            when (it.id) {
                "oleo" -> it.copy(ultima = 11000, nota = "10W-30, 0,8 L")
                "vela" -> it.copy(ultima = 0, intervalo = 12000)
                "filtro" -> it.copy(ultima = 0, intervalo = 18000)
                "freio" -> it.copy(ultima = 6000)
                "pneus" -> it.copy(ultima = 9000)
                "relacao" -> it.copy(ultima = 0)
                else -> it
            }
        }
        val l = pedidosDaRevisao(moto, 12000, 6000, ag, tambor)
        val sim = l.filter { it.marcado }.map { it.id }
        assertTrue("$sim", sim.containsAll(listOf("oleo", "vela", "freio", "valvula", "rodas", "corrente")))
        assertTrue("filtro" !in sim && "pneus" !in sim && "relacao" !in sim)
        assertEquals("só aos 18.000 km", l.first { it.id == "filtro" }.detalhe)
        assertEquals("lona", l.first { it.id == "freio" }.detalhe)
        assertTrue(l.none { it.id == "calibragem" })
        assertEquals(setOf("oleo", "freio_ok"), feitosDaRevisao(listOf("oleo", "freio")))
    }

    @Test fun listaParaOMecanico() {
        val ze = Cuidador(QuemCuida.MECANICO, "Zé da Oficina", "96 99999-0000")
        val m = mensagemDaRevisao(
            ze, "Minha moto", Agenda(11620, 30.0, hoje),
            listOf(Pedido("oleo", "Trocar o óleo", "10W-30, 0,8 L", true), Pedido("vela", "Trocar a vela", "a cada 12.000 km", true), Pedido("valvula", "Folga das válvulas", "conferir", true, "Conferir a folga das válvulas")), 12000,
        )
        assertEquals(
            "Oi, Zé! Quero marcar a revisão da moto.\n\nEla está com 11.620 km. A lista:\n• Trocar o óleo (10W-30, 0,8 L)\n• Trocar a vela\n• Conferir a folga das válvulas\n\nQuanto fica, e que dia você tem?",
            m.replace("\r", ""),
        )
        assertTrue(mensagemDaRevisao(ze, "Pop 110i", ag, emptyList(), 8000).let { it.contains("da Pop 110i") && it.contains("no dia 26/12") })
        // Revisão que só vence daqui a meses não ganha a pressa da viagem
        assertFalse(mensagemDaRevisao(ze, "Pop 110i", ag, emptyList(), 12000).contains("viajar"))
        assertEquals("Zé, seu mecânico", ze.onde)
        assertEquals("com o seu mecânico", Cuidador().onde)
    }

    @Test fun quemFezFicaRegistrado() {
        val ze = Cuidador(QuemCuida.MECANICO, "Zé")
        fun m(d: Long, quem: String, nome: String = "", garantia: Long = 0, vararg i: String) = Manutencao(msDoDia(hoje - d), 7000, i.toList(), quem = quem, nome = nome, garantia = garantia)
        assertEquals("nenhum serviço registrado ainda", historicoCom(ze, listOf(m(9, "", i = arrayOf("oleo")))))
        val l = listOf(m(90, "concessionaria", i = arrayOf("oleo")), m(60, "mecanico", "Zé", i = arrayOf("oleo")), m(30, "mecanico", "Zé", hoje + 60, "vela"), m(5, "mecanico", "Zé", hoje + 85, "freio_ok"))
        assertEquals("já fez 3 serviços nela", historicoCom(ze, l))
        assertEquals("já fez 1 serviço nela", historicoCom(Cuidador(QuemCuida.CONCESSIONARIA), l))
        assertEquals("Zé", naGarantia("vela", l, hoje)?.porQuem)
        assertNull(naGarantia("freio", l, hoje)) // só olhar não dá garantia
        assertNull(naGarantia("vela", l, hoje + 61))
    }
}
