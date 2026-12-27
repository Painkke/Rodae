package com.painkke.rodae

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/*
 * Pausar a viagem e não perder nada se o celular fechar o app. A gravação em andamento fica num arquivo,
 * e o app volta de onde parou quando for aberto de novo.
 */

/** A viagem que está aberta, do jeito que fica guardada no celular. */
data class Aberta(
    val id: String, val inicio: Long, val km: Double, val velMax: Double,
    /** Quanto já ficou parada nas pausas que terminaram. */
    val parado: Long,
    /** Quando a pausa de agora começou; 0 = estava gravando. */
    val desde: Long,
    /** Quando foi guardada: se o app fechou gravando, a viagem para aqui. */
    val guardada: Long,
    /** Em que pontos o percurso recomeça depois de uma pausa. */
    val quebras: List<Int> = emptyList(),
)

/** Tempo em cima da moto: sem as pausas que já acabaram e sem a de agora. */
fun tempoRodando(inicio: Long, agora: Long, parado: Long, desde: Long): Long =
    ((if (desde > 0) desde else agora) - inicio - parado).coerceAtLeast(0)

/** Tudo o que ficou parado, contando a pausa de agora. */
fun tempoParado(agora: Long, parado: Long, desde: Long): Long = parado + if (desde > 0) (agora - desde).coerceAtLeast(0) else 0

/** Separa o percurso nos pedaços gravados. O que foi rodado na pausa não vira uma linha reta no mapa. */
fun trechosDoPercurso(pontos: List<Ponto>, quebras: List<Int>): List<List<Ponto>> {
    val cortes = (listOf(0) + quebras.filter { it in 1 until pontos.size }.distinct().sorted() + pontos.size)
    return cortes.zipWithNext { a, b -> pontos.subList(a, b).toList() }.filter { it.size >= 2 }
}

fun Aberta.emJson(): String = JSONObject().put("id", id).put("inicio", inicio).put("km", km).put("velMax", velMax)
    .put("parado", parado).put("desde", desde).put("guardada", guardada).put("quebras", quebras.joinToString(",")).toString()

fun abertaDoJson(t: String): Aberta? = try {
    val o = JSONObject(t)
    Aberta(
        o.getString("id"), o.getLong("inicio"), o.getDouble("km"), o.optDouble("velMax", 0.0), o.optLong("parado"), o.optLong("desde"), o.optLong("guardada"),
        o.optString("quebras").split(",").mapNotNull { it.toIntOrNull() },
    ).takeIf { it.id.isNotEmpty() && it.inicio > 0 }
} catch (e: Exception) {
    null
}

/** Guarda, recupera e termina a viagem que está aberta. */
object Gravacao {
    private fun arquivo(context: Context) = File(context.filesDir, "gravacao.json")

    fun guardar(context: Context) {
        val t = TrajetoAtual
        if (t.id.isEmpty()) return
        salvarPercurso(context, t.id, t.pontos.toList(), t.quebras.toList())
        // Escreve ao lado e troca: se o celular desligar no meio, o arquivo bom continua lá
        val novo = File(context.filesDir, "gravacao.novo")
        novo.writeText(Aberta(t.id, t.inicio, t.km, t.velMax, t.parado, t.desde, System.currentTimeMillis(), t.quebras.toList()).emJson())
        if (!novo.renameTo(arquivo(context))) { arquivo(context).writeText(novo.readText()); novo.delete() }
    }

    /** Ao abrir o app: se tinha uma viagem aberta e ninguém está gravando, ela volta pausada. */
    fun recuperar(context: Context) {
        if (TrajetoAtual.gravando) return
        val a = try { abertaDoJson(arquivo(context).readText()) } catch (e: Exception) { null } ?: return
        if (Store(context).loadViagens().any { it.id == a.id }) { esquecer(context); return }
        val t = TrajetoAtual
        t.id = a.id; t.inicio = a.inicio; t.km = a.km; t.velMax = a.velMax; t.parado = a.parado
        t.caiu = a.desde == 0L
        t.desde = if (a.desde > 0) a.desde else a.guardada
        t.pontos.clear(); t.pontos.addAll(lerPercurso(context, a.id))
        t.quebras.clear(); t.quebras.addAll(a.quebras)
        t.semSinal = true; t.ultimaSalva = null; t.gravando = true
        guardar(context)
    }

    /** Termina: guarda na lista de viagens ou joga fora. Com menos de 200 metros não tem o que guardar. */
    fun terminar(context: Context, salvar: Boolean) {
        val t = TrajetoAtual
        if (t.gravando && t.id.isNotEmpty()) {
            val agora = System.currentTimeMillis()
            if (salvar && t.km >= KM_MINIMO) {
                val v = Viagem(t.id, t.inicio, agora, t.km, t.velMax, tempoParado(agora, t.parado, t.desde))
                salvarPercurso(context, t.id, t.pontos.toList(), t.quebras.toList())
                val store = Store(context)
                store.saveViagens(store.loadViagens() + v)
                t.ultimaSalva = v
            } else apagarPercurso(context, t.id)
        }
        esquecer(context)
        t.gravando = false; t.desde = 0; t.id = ""; t.caiu = false
    }

    private fun esquecer(context: Context) { arquivo(context).delete() }

    const val KM_MINIMO = 0.2
}
