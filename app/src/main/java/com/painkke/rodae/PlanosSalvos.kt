package com.painkke.rodae

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/*
 * Viagens planejadas ficam salvas no celular (pasta "planos"), uma por arquivo, e entram no backup.
 * Guarda a rota e o que se achou no caminho (postos, cidades, terra, apoio) e a configuração;
 * o roteiro é refeito na hora de abrir (o cálculo é o mesmo) e a previsão do tempo é buscada de novo,
 * porque ela muda a cada dia.
 */

/** O que a pessoa preencheu no formulário, para "Editar a viagem" voltar com tudo preenchido. */
data class FormPlano(val origem: String, val destino: String, val paradas: List<String>, val ritmo: Int, val pausaCada: Int, val maxHoras: Int)

data class ResumoPlano(val id: String, val titulo: String, val saida: Long, val km: Double, val dias: Int, val criado: Long)

private fun pasta(context: Context) = File(context.filesDir, "planos").apply { mkdirs() }

private fun JSONObject.ponto(k: String): Ponto = getJSONObject(k).let { Ponto(it.getDouble("lat"), it.getDouble("lon")) }
private fun Ponto.json() = JSONObject().put("lat", lat).put("lon", lon)
private fun pontosJson(l: List<Ponto>) = JSONArray().apply { l.forEach { put(JSONArray().put(it.lat).put(it.lon)) } }
private fun lerPontos(a: JSONArray) = (0 until a.length()).map { a.getJSONArray(it).let { p -> Ponto(p.getDouble(0), p.getDouble(1)) } }
private fun naRotaJson(l: List<NaRota>) = JSONArray().apply {
    l.forEach { put(JSONObject().put("km", it.km).put("nome", it.nome).put("tipo", it.tipo).put("p", it.ponto.json())) }
}
private fun lerNaRota(a: JSONArray) = (0 until a.length()).map { a.getJSONObject(it).let { o -> NaRota(o.getDouble("km"), o.getString("nome"), o.ponto("p"), o.optString("tipo")) } }

fun salvarPlano(context: Context, p: PlanoCompleto, form: FormPlano) {
    val c = p.cfg
    val d = p.dados
    val o = JSONObject()
        .put("id", p.id)
        .put("criado", System.currentTimeMillis())
        .put("titulo", "${p.origemNome} → ${p.destinoNome}")
        .put("km", p.roteiro.kmTotal)
        .put("dias", p.roteiro.dias.size)
        .put("form", JSONObject().put("origem", form.origem).put("destino", form.destino).put("paradas", JSONArray(form.paradas))
            .put("ritmo", form.ritmo).put("pausaCada", form.pausaCada).put("maxHoras", form.maxHoras))
        .put("origemNome", p.origemNome).put("destinoNome", p.destinoNome)
        .put("origem", p.origem.json()).put("destino", p.destino.json()).put("meio", pontosJson(p.meio))
        .put("cfg", JSONObject().put("saida", c.saida).put("velAsfalto", c.velAsfalto).put("velTerra", c.velTerra)
            .put("pausaCadaMin", c.pausaCadaMin).put("pausaMin", c.pausaMin).put("paradaPostoMin", c.paradaPostoMin)
            .put("maxHorasDia", c.maxHorasDia).put("autonomiaKm", c.autonomiaKm).put("reserva", c.reserva)
            .put("consumoKmL", c.consumoKmL).put("precoLitro", c.precoLitro ?: JSONObject.NULL))
        .put("trajeto", JSONObject().put("kmTotal", d.trajeto.kmTotal).put("pontos", pontosJson(d.trajeto.pontos)))
        .put("postos", naRotaJson(d.postos))
        .put("cidades", naRotaJson(d.cidades))
        .put("apoio", JSONArray().apply {
            d.apoio.forEach { (l, km) ->
                put(JSONObject().put("nome", l.nome).put("cat", l.categoria.name).put("p", l.ponto.json()).put("dist", l.distanciaKm).put("km", km))
            }
        })
        .put("terra", JSONArray().apply { d.terra.forEach { put(JSONArray().put(it.de).put(it.ate)) } })
        .put("avisos", JSONArray(d.avisos))
    File(pasta(context), "${p.id}.json").writeText(o.toString())
}

/** As viagens planejadas, a próxima saída primeiro (as que já passaram vão para o fim). */
fun listarPlanos(context: Context, agora: Long = System.currentTimeMillis()): List<ResumoPlano> =
    (pasta(context).listFiles() ?: emptyArray()).filter { it.name.endsWith(".json") }.mapNotNull { f ->
        try {
            val o = JSONObject(f.readText())
            ResumoPlano(o.getString("id"), o.getString("titulo"), o.getJSONObject("cfg").getLong("saida"), o.getDouble("km"), o.getInt("dias"), o.optLong("criado"))
        } catch (e: Exception) {
            null
        }
    }.sortedWith(compareBy({ it.saida < agora - 86_400_000L }, { if (it.saida >= agora - 86_400_000L) it.saida else -it.saida }))

fun apagarPlano(context: Context, id: String) {
    File(pasta(context), "$id.json").delete()
}

/** Abre um plano salvo e refaz o roteiro. A previsão do tempo vem vazia: busque de novo. */
fun carregarPlano(context: Context, id: String): Pair<PlanoCompleto, FormPlano>? = try {
    val o = JSONObject(File(pasta(context), "$id.json").readText())
    val c = o.getJSONObject("cfg")
    val cfg = ConfigViagem(
        saida = c.getLong("saida"), velAsfalto = c.getDouble("velAsfalto"), velTerra = c.getDouble("velTerra"),
        pausaCadaMin = c.getInt("pausaCadaMin"), pausaMin = c.getInt("pausaMin"), paradaPostoMin = c.getInt("paradaPostoMin"),
        maxHorasDia = c.getDouble("maxHorasDia"), autonomiaKm = c.getDouble("autonomiaKm"), reserva = c.getDouble("reserva"),
        consumoKmL = c.getDouble("consumoKmL"), precoLitro = if (c.isNull("precoLitro")) null else c.getDouble("precoLitro"),
    )
    val tj = o.getJSONObject("trajeto")
    val trajeto = Trajeto(lerPontos(tj.getJSONArray("pontos")), tj.getDouble("kmTotal"))
    val apoioA = o.getJSONArray("apoio")
    val apoio = (0 until apoioA.length()).mapNotNull { i ->
        val a = apoioA.getJSONObject(i)
        val cat = Categoria.values().firstOrNull { it.name == a.getString("cat") } ?: return@mapNotNull null
        Lugar(a.getString("nome"), cat, a.ponto("p"), a.optDouble("dist")) to a.getDouble("km")
    }
    val terraA = o.getJSONArray("terra")
    val terra = (0 until terraA.length()).map { terraA.getJSONArray(it).let { t -> TrechoKm(t.getDouble(0), t.getDouble(1)) } }
    val avisosA = o.optJSONArray("avisos") ?: JSONArray()
    val dados = DadosRota(trajeto, lerNaRota(o.getJSONArray("postos")), lerNaRota(o.getJSONArray("cidades")), apoio, terra,
        (0 until avisosA.length()).map { avisosA.getString(it) })
    val origemNome = o.getString("origemNome")
    val destinoNome = o.getString("destinoNome")
    val roteiro = montarRoteiroDe(dados, cfg, origemNome, destinoNome)
    val f = o.getJSONObject("form")
    val paradasA = f.optJSONArray("paradas") ?: JSONArray()
    val form = FormPlano(
        f.optString("origem"), f.optString("destino"), (0 until paradasA.length()).map { paradasA.getString(it) },
        f.optInt("ritmo", 70), f.optInt("pausaCada", 90), f.optInt("maxHoras", 8),
    )
    PlanoCompleto(
        id, origemNome, destinoNome, o.ponto("origem"), o.ponto("destino"), lerPontos(o.getJSONArray("meio")),
        dados, cfg, roteiro, roteiro.paradas.map { null }, null, dados.avisos,
    ) to form
} catch (e: Exception) {
    null
}

/** Só o que o mapa em pixel precisa de um plano salvo: a linha da rota e onde é terra. */
class RotaPlano(val origem: String, val destino: String, val km: Double, val pontos: List<Ponto>, val kms: DoubleArray, val terra: List<TrechoKm>)

fun rotaDoPlano(context: Context, id: String): RotaPlano? = try {
    val o = JSONObject(File(pasta(context), "$id.json").readText())
    val tj = o.getJSONObject("trajeto")
    val t = Trajeto(lerPontos(tj.getJSONArray("pontos")), tj.getDouble("kmTotal"))
    val terra = o.getJSONArray("terra")
    RotaPlano(
        o.getString("origemNome"), o.getString("destinoNome"), t.kmTotal, t.pontos, t.kms(),
        (0 until terra.length()).map { terra.getJSONArray(it).let { x -> TrechoKm(x.getDouble(0), x.getDouble(1)) } },
    )
} catch (e: Exception) {
    null
}

/** O roteiro a partir dos dados da rota (usado ao calcular e ao abrir um plano salvo). */
fun montarRoteiroDe(dados: DadosRota, cfg: ConfigViagem, origemNome: String, destinoNome: String): Roteiro {
    val borracharias = dados.apoio.filter { it.first.categoria == Categoria.BORRACHARIA }.map { (l, km) -> NaRota(km, l.nome, l.ponto) }
    return montarRoteiro(dados.trajeto.kmTotal, dados.terra, dados.postos, dados.cidades, borracharias, cfg, origemNome, destinoNome) {
        dados.trajeto.ponto(it)
    }
}
