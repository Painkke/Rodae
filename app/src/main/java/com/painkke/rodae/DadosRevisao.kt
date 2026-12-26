package com.painkke.rodae

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/*
 * O que a revisão guarda no celular, além dos itens e dos serviços (que ficam no Store): como é a moto,
 * quem cuida dela, a calibragem, o ritmo e a revisão geral. É tudo texto, e por isso entra no backup.
 */

/** Como é a moto. Null enquanto a pessoa não respondeu as perguntas. */
fun Store.loadPerfil(): PerfilMoto? = prefsTexto("perfilMoto")?.let { raw ->
    try {
        val o = JSONObject(raw)
        PerfilMoto(
            Transmissao.values().firstOrNull { it.id == o.optString("transmissao") } ?: Transmissao.CORRENTE,
            o.optBoolean("discoFrente", true), o.optBoolean("discoTras"), o.optBoolean("radiador"), o.optBoolean("manete", true),
        )
    } catch (e: Exception) {
        null
    }
}

fun Store.savePerfil(p: PerfilMoto) = salvarTexto(
    "perfilMoto",
    JSONObject().put("transmissao", p.transmissao.id).put("discoFrente", p.discoFrente).put("discoTras", p.discoTras)
        .put("radiador", p.radiador).put("manete", p.manete).toString(),
)

/**
 * O cadastro da moto preencheu o perfil sozinho, mas a pessoa ainda não montou a revisão (quem cuida, quando
 * foi a última vez de cada cuidado). Enquanto isso, a aba Revisão continua oferecendo as perguntas.
 */
fun Store.revisaoMontada(): Boolean = loadPerfil() != null && prefsTexto("perfilDoCadastro") != "1"

/** Guarda como é a moto, vindo do cadastro. */
fun Store.guardarCadastro(p: PerfilMoto, tipo: TipoMoto) {
    if (loadPerfil() == null) salvarTexto("perfilDoCadastro", "1")
    savePerfil(p)
    salvarTexto("tipoMoto", tipo.id)
}

/** O perfil respondido ou, sem ele, o mais comum no tipo de moto escolhido. */
fun Store.perfilAtual(): PerfilMoto = loadPerfil() ?: perfilPadrao(prefsTexto("tipoMoto") ?: "street")

/** As peças da revisão: as que a pessoa escolheu ou, sem escolha, as que a moto dela tem. */
fun Store.loadPecas(): List<String> {
    val perfil = perfilAtual()
    val possiveis = pecasPossiveis(perfil)
    val escolhidas = prefsTexto("pecasRevisao")?.split(",")?.filter { it in possiveis }.orEmpty()
    return if (escolhidas.isEmpty()) pecasPadrao(perfil) else escolhidas.take(MAX_PECAS)
}

/** Lista vazia: volta para as peças que a moto tem. */
fun Store.savePecas(ids: List<String>) = salvarTexto("pecasRevisao", ids.joinToString(","))

fun Store.loadCalibragem(): Calibragem =
    prefsTexto("calibragem")?.split(",")?.map { it.toIntOrNull() ?: 0 }?.takeIf { it.size == 3 }?.let { (a, b, c) -> Calibragem(a, b, c) } ?: Calibragem()

fun Store.saveCalibragem(c: Calibragem) = salvarTexto("calibragem", "${c.frente},${c.tras},${c.garupa}")

/** Quem cuida da moto. Null enquanto a pessoa não escolheu. */
fun Store.loadCuidador(): Cuidador? = prefsTexto("cuidador")?.let { raw ->
    try {
        val o = JSONObject(raw)
        Cuidador(QuemCuida.values().firstOrNull { it.id == o.optString("quem") } ?: QuemCuida.MECANICO, o.optString("nome"), o.optString("fone"), o.optString("lugar"))
    } catch (e: Exception) {
        null
    }
}

fun Store.saveCuidador(c: Cuidador) =
    salvarTexto("cuidador", JSONObject().put("quem", c.quem.id).put("nome", c.nome).put("fone", c.fone).put("lugar", c.lugar).toString())

/** Quantos km a pessoa contou que roda por dia (0 = não contou). */
fun Store.loadRitmo(): Int = prefsTexto("ritmoPorDia")?.toIntOrNull() ?: 0
fun Store.saveRitmo(kmPorDia: Int) = salvarTexto("ritmoPorDia", kmPorDia.toString())

/** O hodômetro de cada dia em que ele mudou, para o app aprender o ritmo. Guarda os últimos 60 registros. */
fun Store.loadKms(): List<Pair<Long, Int>> = prefsTexto("kmDosDias")?.split(",").orEmpty().mapNotNull { r ->
    r.split(":").takeIf { it.size == 2 }?.let { (d, k) -> (d.toLongOrNull() ?: return@mapNotNull null) to (k.toIntOrNull() ?: return@mapNotNull null) }
}

fun Store.anotarKm(km: Int, dia: Long = LocalDate.now().toEpochDay()) {
    salvarTexto("kmDosDias", comLeitura(loadKms(), km, dia).takeLast(60).joinToString(",") { "${it.first}:${it.second}" })
}

/** A revisão geral: de quantos em quantos km, e qual foi a última. */
data class PlanoDeRevisao(val cada: Int, val feita: Int) {
    val proxima: Int get() = proximaRevisao(feita, cada)
}

/** Na primeira vez guarda de onde a conta começa, para a próxima revisão não andar junto com o hodômetro. */
fun Store.loadRevisaoGeral(km: Int): PlanoDeRevisao {
    val l = prefsTexto("revisaoGeral")?.split(",")?.mapNotNull { it.toIntOrNull() }
    if (l != null && l.size == 2 && l[0] > 0) return PlanoDeRevisao(l[0], l[1])
    return PlanoDeRevisao(REVISAO_CADA, revisaoPassada(km, REVISAO_CADA)).also { if (km > 0) saveRevisaoGeral(it) }
}

fun Store.saveRevisaoGeral(p: PlanoDeRevisao) = salvarTexto("revisaoGeral", "${p.cada},${p.feita}")

/** A última conferência antes de viajar: o dia, para qual viagem e o que ficou por cuidar. */
data class Conferencia(val dia: Long, val plano: String, val falta: List<String>)

fun Store.loadConferencia(): Conferencia? = prefsTexto("conferencia")?.split("|")?.takeIf { it.size == 3 }?.let { (d, p, f) ->
    Conferencia(d.toLongOrNull() ?: return null, p, f.split(",").filter { it.isNotBlank() })
}

fun Store.saveConferencia(c: Conferencia) = salvarTexto("conferencia", "${c.dia}|${c.plano}|${c.falta.joinToString(",")}")

// ---------- Itens e serviços, em JSON ----------

fun itemEmJson(i: ItemRevisao): JSONObject = JSONObject()
    .put("id", i.id).put("nome", i.nome).put("intervalo", i.intervalo).put("ultima", i.ultima)
    .put("dias", i.dias).put("ultimaData", i.ultimaData).put("saber", i.saber.id).put("origem", i.origem.id).put("nota", i.nota)
    .put("olhar", i.olhar).put("niveis", niveisEmTexto(i.niveis))

/** Lê um item. Os guardados por versões antigas (sem "saber") passam por [itemAntigo]. */
fun itemDoJson(o: JSONObject, manutencoes: List<Manutencao>, kmInicial: Int): ItemRevisao {
    val id = o.getString("id")
    val saber = Saber.values().firstOrNull { it.id == o.optString("saber") }
        ?: return itemAntigo(id, o.optString("nome", id), o.getInt("intervalo"), o.getInt("ultima"), manutencoes, kmInicial)
    return ItemRevisao(
        id, o.optString("nome", peca(id).nome), o.getInt("intervalo"), o.getInt("ultima"), o.optInt("dias"), o.optLong("ultimaData"),
        saber, Origem.values().firstOrNull { it.id == o.optString("origem") } ?: Origem.SUGESTAO, o.optString("nota"),
        o.optInt("olhar"), niveisDoTexto(o.optString("niveis")),
    )
}

fun manutencaoEmJson(m: Manutencao): JSONObject = JSONObject()
    .put("data", m.data).put("km", m.km).put("itens", JSONArray(m.itens)).put("valor", m.valor).put("noPrazo", JSONArray(m.noPrazo))
    .put("quem", m.quem).put("nome", m.nome).put("garantia", m.garantia).put("foto", m.foto).put("geral", m.geral)

private fun textos(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }

fun manutencaoDoJson(o: JSONObject): Manutencao = Manutencao(
    data = o.getLong("data"), km = o.getInt("km"), itens = textos(o.getJSONArray("itens")), valor = o.optDouble("valor", 0.0),
    noPrazo = textos(o.optJSONArray("noPrazo")), quem = o.optString("quem"), nome = o.optString("nome"),
    garantia = o.optLong("garantia"), foto = o.optString("foto"), geral = o.optInt("geral"),
)

/** O ritmo de agora, em km por dia: pelos registros do hodômetro ou, sem eles, pelo que a pessoa contou. */
fun Store.ritmoAtual(hoje: Long): Double {
    val dosTanques = loadAbastecimentos().filter { it.odometro > 0 }.map { diaDe(it.data) to it.odometro.toInt() }
    val dosServicos = loadManutencoes().map { diaDe(it.data) to it.km }
    return ritmoDaMoto(loadKms() + dosTanques + dosServicos, loadRitmo(), hoje)
}
