package com.painkke.rodae

import android.content.Context
import java.io.File

/**
 * Acha a moto que a pessoa escreveu: primeiro na lista do app, depois na tabela FIPE (os nomes e os anos de
 * quase toda moto vendida no Brasil) e, por fim, a ficha pela IA. Só a lista funciona sem internet.
 */
object BuscaMoto {
    private const val DIA = 86_400_000L
    private const val LISTA_NOVA = "https://raw.githubusercontent.com/Painkke/Rodae/main/app/src/main/assets/motos.json"
    /** O endereço novo da tabela e o antigo, de reserva: as respostas mudam só os nomes dos campos. */
    private val FIPE = listOf("https://fipe.parallelum.com.br/api/v2/motorcycles" to Triple("brands", "models", "years"), "https://parallelum.com.br/fipe/api/v1/motos" to Triple("marcas", "modelos", "anos"))

    @Volatile private var lista: ListaDeMotos? = null
    /** Cada tecla começa outra busca: a que estava andando para. */
    @Volatile private var pedido = 0

    private fun pasta(context: Context) = File(context.cacheDir, "motos").apply { mkdirs() }

    /** A lista do app ou a que foi baixada, a mais nova das duas. */
    fun lista(context: Context): ListaDeMotos = lista ?: synchronized(this) {
        lista ?: run {
            val doApp = ListaDeMotos.ler(context.assets.open("motos.json").bufferedReader().use { it.readText() })
            val baixada = try { File(pasta(context), "lista.json").takeIf { it.exists() }?.let { ListaDeMotos.ler(it.readText()) } } catch (e: Exception) { null }
            (if (baixada != null && baixada.versao > doApp.versao && baixada.motos.isNotEmpty()) baixada else doApp).also { lista = it }
        }
    }

    /** Uma vez por semana, vê se saiu lista nova. Moto nova aparece sem precisar atualizar o app. */
    fun atualizarLista(context: Context) {
        val olhou = File(pasta(context), "olhou")
        if (System.currentTimeMillis() - olhou.lastModified() < 7 * DIA) return
        Rede.fundo(
            {
                val t = Rede.texto(LISTA_NOVA)
                val nova = ListaDeMotos.ler(t)
                olhou.writeText("")
                if (nova.versao > lista(context).versao && nova.motos.isNotEmpty()) { File(pasta(context), "lista.json").writeText(t); lista = nova }
            },
            ok = { }, erro = { },
        )
    }

    /** Uma página da tabela, guardada no celular por 30 dias. */
    private fun fipe(context: Context, nome: String, caminho: (Triple<String, String, String>) -> String): List<ItemFipe> {
        val f = File(pasta(context), "$nome.json")
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 30 * DIA) try { return lerFipe(f.readText()) } catch (e: Exception) { }
        var erro: Exception = java.io.IOException("tabela fora do ar")
        for ((base, nomes) in FIPE) {
            try {
                val t = Rede.texto("$base/${caminho(nomes)}", timeoutSeg = 15)
                return lerFipe(t).also { f.writeText(t) }
            } catch (e: Exception) { erro = e }
        }
        throw erro
    }

    private fun marcas(context: Context) = fipe(context, "marcas") { it.first }
    private fun modelos(context: Context, m: ItemFipe) = fipe(context, "modelos-${m.codigo}") { "${it.first}/${m.codigo}/${it.second}" }

    fun parar() { pedido++ }

    /** Procura o nome na tabela, marca por marca. [achou] recebe o que já apareceu; [fim] diz se deu certo. */
    fun procurar(context: Context, texto: String, achou: (List<ModeloFipe>) -> Unit, fim: (deuCerto: Boolean) -> Unit) {
        val n = ++pedido
        val escrito = pedacos(texto)
        Rede.fundo(
            {
                val achados = mutableListOf<Pair<ModeloFipe, Int>>()
                var respondeu = false
                for (marca in marcasParaProcurar(marcas(context), texto)) {
                    if (n != pedido) return@fundo true
                    val lista = try { modelos(context, marca).also { respondeu = true } } catch (e: Exception) { emptyList() }
                    val novos = lista.map { ModeloFipe(marca, it) }.map { it to combina(it.nome, escrito) }.filter { it.second > 0 }
                    if (novos.isNotEmpty()) {
                        achados += novos
                        val melhores = achados.sortedByDescending { it.second }.take(12).map { it.first }
                        Rede.naTela { if (n == pedido) achou(melhores) }
                    }
                }
                respondeu
            },
            ok = { if (n == pedido) fim(it) }, erro = { if (n == pedido) fim(false) },
        )
    }

    fun anos(context: Context, m: ModeloFipe, ok: (List<Int>) -> Unit) = Rede.fundo(
        { anosDaFipe(fipe(context, "anos-${m.marca.codigo}-${m.modelo.codigo}") { "${it.first}/${m.marca.codigo}/${it.second}/${m.modelo.codigo}/${it.third}" }) },
        ok = ok, erro = { ok(emptyList()) },
    )

    /** A ficha pela IA. [erro] recebe a explicação para a pessoa. */
    fun ficha(chave: String, nome: String, ano: Int?, ok: (FichaMoto) -> Unit, erro: (String) -> Unit) {
        val n = ++pedido
        Rede.fundo(
            {
                try {
                    val r = Gemini.perguntar(chave, perguntaDaFicha(nome, ano))
                    val f = tirarJson(r.texto)?.let { fichaDaIa(it, nome, ano, if (r.pesquisou) OrigemFicha.INTERNET else OrigemFicha.IA, r.fontes) }
                    if (f != null) f to "" else null to "A IA não achou a ficha dessa moto."
                } catch (e: Gemini.Recusou) {
                    null to (e.message ?: "A IA não respondeu agora.")
                }
            },
            ok = { (f, motivo) -> if (n == pedido) { if (f != null) ok(f) else erro(motivo) } },
            erro = { if (n == pedido) erro("A internet caiu no meio da busca.") },
        )
    }
}
