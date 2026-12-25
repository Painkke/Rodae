package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LerFichaTest {
    private fun confere(d: DadosDaFicha, tanque: Double?, consumo: Double?, t: Transmissao?, manete: Boolean?, frente: Boolean?, tras: Boolean?, agua: Boolean?) {
        assertEquals(listOf(tanque, consumo, t, manete, frente, tras, agua), listOf(d.tanque, d.consumo, d.transmissao, d.manete, d.discoFrente, d.discoTras, d.radiador))
    }

    @Test
    fun `tabela com nome e valor na mesma linha`() {
        val d = lerFicha(
            """
            Honda Shadow 750: ficha técnica
            Cilindrada	745 cm³
            Refrigeração	Líquida
            Câmbio	5 marchas
            Embreagem	Multidisco em banho de óleo
            Transmissão final	Eixo cardã
            Freio dianteiro	Disco simples de 296 mm
            Freio traseiro	Tambor de 180 mm
            Óleo do motor	3,2 litros
            Tanque de combustível	14,6 litros (3,5 litros de reserva)
            Peso	229 kg
            """.trimIndent(),
        )
        confere(d, 14.6, null, Transmissao.CARDA, true, true, false, true)
        assertEquals(5, d.achados.size)
    }

    @Test
    fun `nome numa linha e valor na de baixo`() {
        val d = lerFicha("Arrefecimento\nA ar\nTransmissão\n6 velocidades, final por corrente\nFreios\nDianteiro\nDisco de 282 mm, ABS\nTraseiro\nDisco de 220 mm\nCapacidade do tanque (litros)\n14,2\nConsumo médio\n33,5 km/l")
        confere(d, 14.2, 33.5, Transmissao.CORRENTE, true, true, true, false)
    }

    @Test
    fun `scooter escrita em frases`() {
        val d = lerFicha(
            "O motor de 160 cm³ com refrigeração líquida entrega 16 cv. O câmbio é automático do tipo CVT, com transmissão por correia. " +
                "Os freios são a disco na dianteira e tambor na traseira. Cabem 8 litros no tanque, e o consumo na cidade foi de 40,2 km/l e na estrada, 44 km/l.",
        )
        confere(d, 8.0, 42.1, Transmissao.CORREIA, false, true, false, true)
    }

    @Test
    fun `freios juntos numa linha so`() {
        fun f(t: String) = lerFicha(t).let { it.discoFrente to it.discoTras }
        assertEquals(true to false, f("Freios dianteiro/traseiro: a disco / a tambor"))
        assertEquals(false to false, f("Freio dianteiro e traseiro: a tambor"))
        assertEquals(true to true, f("Freios: a disco nas duas rodas"))
        assertEquals(true to false, f("Freios: Dianteiro: disco simples 240 mm / Traseiro: tambor 130 mm"))
        assertEquals(true to false, f("Freios: disco na dianteira e tambor na traseira"))
        assertEquals(true to true, f("Freio traseiro: disco\nFreio dianteiro: duplo disco"))
        assertEquals(null to null, f("Suspensão dianteira: garfo telescópico\nPneu traseiro: 90/90"))
    }

    @Test
    fun `nao confunde com outros dados`() {
        // Corrente de comando não é a da roda, reserva não é o tanque, ano não é litro
        assertNull(lerFicha("Comando de válvulas por corrente de comando").transmissao)
        assertNull(lerFicha("Tanque renovado em 2024 com novo desenho").tanque)
        assertEquals(12.0, lerFicha("Tanque (com 2,5 litros de reserva): 12 litros").tanque!!, 0.001)
        assertNull(lerFicha("Óleo do motor: 1,2 L").tanque)
        assertNull(lerFicha("Preço, cores e fotos da moto. Assine a newsletter.").tanque)
        assertTrue(lerFicha("Clique aqui para ver o vídeo").achados.isEmpty())
        assertNull(lerFicha("Tanque: 400 litros").tanque)
        // Propaganda de carro no meio da página
        assertNull(lerFicha("Consumo de 17,9 km/l coloca SUV da Toyota na frente dos rivais").consumo)
        assertNull(lerFicha("Consumo\tN/D\nSedã 2019 faz 14,6 km/l na estrada com gasolina").consumo)
    }

    @Test
    fun `consumo em litros por cem e media de cidade com estrada`() {
        assertEquals(25.0, lerFicha("Consumo: 4,0 l/100 km").consumo!!, 0.001)
        assertEquals(30.0, lerFicha("Consumo na cidade: 28 km/l\nConsumo na estrada: 32 km/l").consumo!!, 0.001)
        assertEquals(30.5, lerFicha("Consumo: cidade 27 km/l, estrada 32 km/l, média 30,5 km/l").consumo!!, 0.001)
    }

    @Test
    fun `anuncio com tudo numa linha so, separado por bolinhas`() {
        val d = lerFicha("MOTOR • Tipo: V2, arrefecido a líquido • Transmissão: 5 marchas • Embreagem: Multidisco em banho de óleo • Freio dianteiro: Disco simples • Freio traseiro: Tambor • Pneu dianteiro: 120/90 • Tanque de combustível: 14,6 litros • Óleo do motor: 3,2 litros")
        confere(d, 14.6, null, null, true, true, false, true)
    }

    @Test
    fun `tabela com unidade no nome e tudo de um freio numa celula`() {
        val d = lerFicha("Tanque (L)\n11\nCâmbio\n5 velocidades\nFreios\tDianteiro: disco hidráulico de 245 mm // Traseiro: disco hidráulico de 203 mm\nMotor\t249 cc, 4 tempos, refrigeração a ar e abastecido com gasolina")
        confere(d, 11.0, null, null, true, true, true, false)
    }

    @Test
    fun `semiautomatica nao tem manete`() {
        assertEquals(false, lerFicha("Embreagem: multidisco em banho de óleo, centrífuga automática").manete)
        assertEquals(false, lerFicha("Câmbio: semiautomático de 4 marchas").manete)
        assertEquals(true, lerFicha("Câmbio: 6 velocidades").manete)
        assertNull(lerFicha("Câmbio: 4 marchas").manete)
    }

    @Test
    fun `foto torta com duas colunas vira linha de novo`() {
        val inclina = 0.06f
        fun p(t: String, x: Float, y: Float, w: Float): PedacoDaFoto = PedacoDaFoto(t, listOf(x to y + x * inclina, x + w to y + (x + w) * inclina, x + w to y + 30 + (x + w) * inclina, x to y + 30 + x * inclina))
        val nomes = listOf("Tanque de combustível", "Óleo do motor", "Freio dianteiro", "Freio traseiro", "Transmissão final")
        val valores = listOf("4,2 L", "1,0 L", "Tambor", "Tambor", "Corrente")
        // Do jeito que o leitor devolve: primeiro uma coluna, depois a outra
        val linhas = juntarLinhas(nomes.mapIndexed { i, t -> p(t, 40f, 100f + i * 52, 300f) } + valores.mapIndexed { i, t -> p(t, 700f, 100f + i * 52, 120f) })
        assertEquals(5, linhas.size)
        val d = lerFicha(textoDasLinhas(linhas))
        confere(d, 4.2, null, Transmissao.CORRENTE, null, false, false, null)
        assertEquals(setOf(0, 2, 3, 4), d.linhas)
    }

    @Test
    fun `a pagina tem que falar da moto escolhida`() {
        assertTrue(falaDaMoto("Honda Shadow 750 ficha técnica", "HONDA", "Honda Shadow AM 750"))
        assertFalse(falaDaMoto("Honda CB 750 Four", "HONDA", "Honda Shadow AM 750"))
        assertTrue(falaDaMoto("Ficha da CG160 Titan", "HONDA", "Honda CG 160 Titan"))
    }

    @Test
    fun `completar respeita o que a pessoa disse`() {
        val nova = fichaEmBranco("Honda Shadow 750")
        assertEquals("Falta dizer o tanque, o consumo, a transmissão, a embreagem, os freios, o motor e o km do painel.", faltaNaFicha(nova, null))
        val lida = nova.completar(DadosDaFicha(tanque = 14.6, transmissao = Transmissao.CARDA, discoFrente = true, discoTras = false, radiador = true, manete = true), OrigemFicha.PAGINA, listOf("Site" to "https://a.b"))
        assertEquals(setOf(CampoFicha.CONSUMO), lida.abertos)
        assertEquals("Falta dizer o consumo.", faltaNaFicha(lida, 100))
        val minha = lida.corrigida(CampoFicha.TANQUE, lida.copy(tanque = 15.0))
        assertEquals(15.0, minha.completar(DadosDaFicha(tanque = 10.0, consumo = 21.0), OrigemFicha.FOTO).tanque!!, 0.001)
        // "Não sei" usa o comum, e acompanha se o tipo mudar
        val chute = lida.naoSei(lida.abertos)
        assertEquals(consumoComum(TipoMoto.CUSTOM), chute.consumo!!, 0.001)
        assertEquals(consumoComum(TipoMoto.STREET), chute.comTipo(TipoMoto.STREET).consumo!!, 0.001)
        assertEquals(Transmissao.CARDA, chute.comTipo(TipoMoto.STREET).perfil.transmissao)
        assertNull(nova.naoSei(nova.abertos).tanque)
        assertNull(faltaNaFicha(chute, 100))
    }

    @Test
    fun `consumo lido entra com o desconto da rua`() {
        val f = fichaEmBranco("Yamaha Lander").completar(DadosDaFicha(consumo = 30.0), OrigemFicha.PAGINA)
        assertEquals(26.0, f.consumo!!, 0.001)
        assertEquals(30.0, f.consumoNoTeste!!, 0.001)
    }

    @Test
    fun `o que vai para a pesquisa`() {
        assertEquals("Honda SHADOW 750", nomeParaPesquisar("Honda SHADOW 750cc/ SHADOW 750cc ABS"))
        assertEquals("BMW F 800 GS", nomeParaPesquisar("BMW F 800 GS/ADVENTURE"))
        assertEquals("Pop", nomeParaPesquisar("Pop"))
        assertEquals("ROYAL ENFIELD", marcaDoNome("Royal Enfield Himalayan"))
        assertEquals("", marcaDoNome("Pop 110"))
        val u = enderecoDaPesquisa("Honda Shadow 750", 2008, Buscador.GOOGLE)
        assertTrue(u, u.endsWith("q=ficha+t%C3%A9cnica+Honda+Shadow+750+2008"))
        assertTrue(ehBuscador("www.google.com.br") && ehBuscador("duckduckgo.com") && ehBuscador("google.com"))
        assertTrue(!ehBuscador("motonline.com.br") && !ehBuscador("naogoogle.site.com") && !ehBuscador(""))
        assertEquals(2008, fichaEmBranco("X", detalhe = "modelo 2008").anoDoModelo)
        assertNull(fichaEmBranco("X", detalhe = "2016 a 2020").anoDoModelo)
    }

    @Test
    fun `duas fotos se completam`() {
        val a = DadosDaFicha(tanque = 14.6, discoFrente = true)
        val b = DadosDaFicha(consumo = 20.0, discoTras = false)
        assertEquals(setOf(CampoFicha.TANQUE, CampoFicha.CONSUMO, CampoFicha.FREIOS), b.mais(a).achados)
    }
}
