package com.painkke.rodae

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class FichaMotoTest {
    private val lista = ListaDeMotos.ler(File("src/main/assets/motos.json").readText())
    private fun nomes(t: String) = procurarNaLista(lista, t).map { it.nome }

    @Test
    fun `a lista do app se le inteira e faz sentido`() {
        val n = Regex("\"modelo\"").findAll(File("src/main/assets/motos.json").readText()).count()
        assertEquals(n, lista.motos.size)
        assertEquals(n, lista.motos.map { it.nome + it.ficha.detalhe }.toSet().size)
        lista.motos.forEach { m ->
            assertTrue(m.nome, m.ficha.tanque!! in 2.5..25.0 && m.ficha.consumo!! in 15.0..60.0)
            assertTrue(m.nome, m.de == 0 || m.ate == 0 || m.de <= m.ate)
            // Correia de scooter não tem manete; e toda ficha diz de onde veio ou não promete página
            if (m.ficha.perfil.transmissao == Transmissao.CORREIA) assertFalse(m.nome, m.ficha.perfil.manete)
            assertTrue(m.nome, m.ficha.fontes.all { it.second.startsWith("https://") })
        }
    }

    @Test
    fun `acha a moto do jeito que a pessoa escreve`() {
        assertEquals(setOf("Honda Pop 110i ES", "Honda Pop 110i"), nomes("pop").toSet())
        assertEquals("Honda Pop 110i ES", nomes("pop").first())
        val honda = ItemFipe("80", "HONDA")
        val net = listOf(ModeloFipe(honda, ItemFipe("1", "POP 110i")), ModeloFipe(honda, ItemFipe("2", "POP 100 97cc")))
        assertEquals(listOf("Honda POP 100 97cc"), semRepetir(net, procurarNaLista(lista, "pop")).map { it.nome })
        assertEquals(nomes("cg 160"), nomes("CG160"))
        assertEquals(3, nomes("cg 160").size)
        assertEquals("Yamaha NMAX 160", nomes("nmax").first())
        assertEquals("Yamaha Fazer FZ25", nomes("fazer 250").first())
        assertTrue(nomes("himalaian").isEmpty())
        assertTrue(nomes("").isEmpty())
        assertEquals("Royal Enfield Himalayan 450", nomes("royal himalayan 450").first())
    }

    @Test
    fun `a pop de fabrica vem com a ficha certa e o consumo com desconto`() {
        val pop = procurarNaLista(lista, "pop 110i es").first().ficha
        assertEquals(4.2, pop.tanque!!, 0.001)
        assertEquals(49.1, pop.consumoNoTeste!!, 0.001)
        assertEquals(42.0, pop.consumo!!, 0.001)
        assertEquals("tambor nas duas rodas", textoDosFreios(pop.perfil))
        assertFalse(pop.perfil.manete)
        assertEquals("2025 em diante", pop.detalhe)
        // Sem consumo achado, entra o comum e fica marcado
        assertTrue(CampoFicha.CONSUMO in procurarNaLista(lista, "bros").first().ficha.palpites)
    }

    @Test
    fun `le a tabela fipe nos dois formatos`() {
        val novo = lerFipe("[{\"code\":\"80\",\"name\":\"HONDA\"},{\"code\":\"99\",\"name\":\"ROYAL ENFIELD\"}]")
        assertEquals(ItemFipe("80", "HONDA"), novo[0])
        assertEquals(novo, lerFipe("[{\"codigo\":\"80\",\"nome\":\"HONDA\"},{\"codigo\":\"99\",\"nome\":\"ROYAL ENFIELD\"}]"))
        assertEquals(listOf(ItemFipe("5223", "POP 110i ES")), lerFipe("{\"modelos\":[{\"codigo\":5223,\"nome\":\"POP 110i ES\"}],\"anos\":[]}"))
        assertEquals("Royal Enfield Himalayan 450", ModeloFipe(novo[1], ItemFipe("1", "HIMALAYAN 450")).nome)
        assertEquals("Honda CB 300F Twister ABS", ModeloFipe(novo[0], ItemFipe("1", "CB 300F TWISTER ABS")).nome)
        assertEquals(listOf(2026, 2025), anosDaFipe(listOf(ItemFipe("32000-1", "32000 Gasolina"), ItemFipe("2025-1", "2025 Gasolina"), ItemFipe("2026-1", "2026 Gasolina"))))
    }

    @Test
    fun `procura so na marca escrita ou nas comuns`() {
        val m = listOf("ADLY", "HONDA", "ROYAL ENFIELD", "YAMAHA").mapIndexed { i, n -> ItemFipe("$i", n) }
        assertEquals(listOf("ROYAL ENFIELD"), marcasParaProcurar(m, "enfield classic").map { it.nome })
        assertEquals(listOf("HONDA", "YAMAHA", "ROYAL ENFIELD"), marcasParaProcurar(m, "twister").map { it.nome })
    }

    @Test
    fun `a resposta da IA so entra se for possivel`() {
        val o = tirarJson("Aqui está:\n```json\n{\"tipo\":\"bigtrail\",\"tanque_litros\":17,\"consumo_km_l\":\"28,1\",\"transmissao\":\"corrente\",\"embreagem\":\"manual\",\"freio_dianteiro\":\"disco\",\"freio_traseiro\":\"disco\",\"refrigeracao\":\"líquida\"}\n```")!!
        val f = fichaDaIa(o, "Royal Enfield Himalayan 450", 2025, OrigemFicha.INTERNET)!!
        assertEquals(17.0, f.tanque!!, 0.001)
        assertEquals(28.1, f.consumo!!, 0.001)
        assertTrue(f.perfil.radiador && f.perfil.manete && f.palpites.isEmpty())
        assertEquals("modelo 2025", f.detalhe)
        // Número absurdo vira palpite; tanque absurdo fica em branco para a pessoa dizer
        val ruim = fichaDaIa(JSONObject("{\"tipo\":\"scooter\",\"tanque_litros\":700,\"consumo_km_l\":300,\"transmissao\":\"correia\",\"embreagem\":\"automatica\",\"freio_dianteiro\":\"disco\",\"freio_traseiro\":\"disco\",\"refrigeracao\":null}"), "X", null, OrigemFicha.IA)!!
        assertNull(ruim.tanque)
        assertEquals(setOf(CampoFicha.CONSUMO, CampoFicha.MOTOR), ruim.palpites)
        assertNull(fichaDaIa(JSONObject("{\"tipo\":null}"), "X", null, OrigemFicha.IA))
        assertNull(tirarJson("não sei"))
    }

    @Test
    fun `so salva com nome, tanque e km`() {
        val f = fichaEmBranco("Honda Shadow 750")
        assertEquals(TipoMoto.CUSTOM, f.tipo)
        val quase = f.naoSei(f.abertos)
        assertEquals("Falta dizer o tanque e o km do painel.", faltaNaFicha(quase, null))
        assertNull(faltaNaFicha(quase.corrigida(CampoFicha.TANQUE, quase.copy(tanque = 14.6)), 12000))
        assertEquals(TipoMoto.TRAIL, tipoPeloNome("Yamaha XTZ 250 Lander"))
        assertEquals(TipoMoto.STREET, tipoPeloNome("Suzuki Yes 125"))
        assertNotNull(quase.corrigida(CampoFicha.FREIOS, quase).palpites.takeIf { CampoFicha.FREIOS !in it })
    }
}
