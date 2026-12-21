package com.painkke.rodae

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class Moto(
    val modelo: String = "Minha moto",
    val tanque: Double = 4.2,
    val consumoPadrao: Double = 40.0,
    val kmAtual: Int = 0,
    val intervaloOleo: Int = 1000,
    val kmUltimaTroca: Int = 0,
)

/**
 * Um abastecimento.
 * odometro: km do painel na hora (0 nos registros antigos da v0.1).
 * km: km rodados informados à mão (só nos registros antigos).
 * cheio: se completou o tanque. Só entre dois tanques cheios o consumo é exato.
 */
data class Abastecimento(
    val data: Long,
    val km: Double,
    val litros: Double,
    val preco: Double,
    val odometro: Double = 0.0,
    val cheio: Boolean = true,
    val valorPago: Double = 0.0,
) {
    val total: Double get() = if (valorPago > 0) valorPago else litros * preco
}

/** Salva tudo no próprio celular (SharedPreferences + JSON). Sem internet, sem servidor. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("rodae", Context.MODE_PRIVATE)

    fun loadMoto(): Moto {
        val raw = prefs.getString("moto", null) ?: return Moto()
        return try {
            val o = JSONObject(raw)
            Moto(
                modelo = o.optString("modelo", "Minha moto"),
                tanque = o.optDouble("tanque", 4.2),
                consumoPadrao = o.optDouble("consumoPadrao", 40.0),
                kmAtual = o.optInt("kmAtual", 0),
                intervaloOleo = o.optInt("intervaloOleo", 1000),
                kmUltimaTroca = o.optInt("kmUltimaTroca", 0),
            )
        } catch (e: Exception) {
            Moto()
        }
    }

    fun saveMoto(m: Moto) {
        val o = JSONObject()
            .put("modelo", m.modelo)
            .put("tanque", m.tanque)
            .put("consumoPadrao", m.consumoPadrao)
            .put("kmAtual", m.kmAtual)
            .put("intervaloOleo", m.intervaloOleo)
            .put("kmUltimaTroca", m.kmUltimaTroca)
        prefs.edit().putString("moto", o.toString()).apply()
    }

    /** Chave gratuita do Gemini (Google AI Studio). Fica só neste celular. */
    fun loadChave(): String = prefs.getString("geminiChave", "") ?: ""
    fun saveChave(chave: String) = prefs.edit().putString("geminiChave", chave.trim()).apply()

    fun loadAbastecimentos(): List<Abastecimento> {
        val raw = prefs.getString("abastecimentos", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Abastecimento(
                    data = o.getLong("data"),
                    km = o.optDouble("km", 0.0),
                    litros = o.getDouble("litros"),
                    preco = o.optDouble("preco", 0.0),
                    odometro = o.optDouble("odometro", 0.0),
                    cheio = o.optBoolean("cheio", true),
                    valorPago = o.optDouble("valorPago", 0.0),
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveAbastecimentos(list: List<Abastecimento>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("data", it.data).put("km", it.km).put("litros", it.litros).put("preco", it.preco)
                    .put("odometro", it.odometro).put("cheio", it.cheio).put("valorPago", it.valorPago)
            )
        }
        prefs.edit().putString("abastecimentos", arr.toString()).apply()
    }
}

/** Um trecho entre dois tanques cheios: km rodados e litros gastos nele. */
data class Trecho(val km: Double, val litros: Double, val fimData: Long) {
    val consumo: Double get() = km / litros
}

/**
 * Trechos de consumo exato. Do tanque cheio A ao tanque cheio B, os litros gastos são
 * a soma de tudo que foi colocado depois de A até B (abastecimentos parciais inclusive).
 */
fun trechos(lista: List<Abastecimento>): List<Trecho> {
    val out = mutableListOf<Trecho>()
    // Registros antigos (v0.1): km rodados digitados direto.
    lista.filter { it.odometro <= 0 && it.km > 0 && it.litros > 0 }
        .forEach { out += Trecho(it.km, it.litros, it.data) }
    val comOdo = lista.filter { it.odometro > 0 }.sortedBy { it.odometro }
    var inicio: Abastecimento? = null
    var litrosDesde = 0.0
    for (a in comOdo) {
        if (inicio != null) litrosDesde += a.litros
        if (a.cheio) {
            if (inicio != null && litrosDesde > 0 && a.odometro > inicio.odometro) {
                out += Trecho(a.odometro - inicio.odometro, litrosDesde, a.data)
            }
            inicio = a
            litrosDesde = 0.0
        }
    }
    return out.sortedBy { it.fimData }
}

/** Consumo médio dos últimos 3 trechos exatos; sem nenhum, usa o consumo informado na moto. */
fun consumoMedio(moto: Moto, lista: List<Abastecimento>): Double {
    val ult = trechos(lista).takeLast(3)
    if (ult.isEmpty()) return moto.consumoPadrao
    return ult.sumOf { it.km } / ult.sumOf { it.litros }
}

/** Último tanque cheio com km do painel, se houver. */
fun ultimoCheio(lista: List<Abastecimento>): Abastecimento? =
    lista.filter { it.odometro > 0 && it.cheio }.maxByOrNull { it.odometro }

fun oleoRestante(moto: Moto): Int = moto.kmUltimaTroca + moto.intervaloOleo - moto.kmAtual

/** Aceita "4,2" ou "4.2". Retorna null se vazio ou inválido. */
fun parseNum(s: String): Double? {
    val n = s.trim().replace(",", ".").toDoubleOrNull() ?: return null
    return if (n.isFinite() && n > 0) n else null
}
