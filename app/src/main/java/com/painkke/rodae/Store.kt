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

data class Abastecimento(
    val data: Long,
    val km: Double,
    val litros: Double,
    val preco: Double,
) {
    val consumo: Double get() = if (litros > 0) km / litros else 0.0
    val total: Double get() = litros * preco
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

    fun loadAbastecimentos(): List<Abastecimento> {
        val raw = prefs.getString("abastecimentos", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Abastecimento(o.getLong("data"), o.getDouble("km"), o.getDouble("litros"), o.getDouble("preco"))
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveAbastecimentos(list: List<Abastecimento>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("data", it.data).put("km", it.km).put("litros", it.litros).put("preco", it.preco))
        }
        prefs.edit().putString("abastecimentos", arr.toString()).apply()
    }
}

/** Consumo médio dos últimos 5 abastecimentos; sem registros, usa o consumo informado na moto. */
fun consumoMedio(moto: Moto, lista: List<Abastecimento>): Double {
    val ult = lista.takeLast(5).filter { it.litros > 0 && it.km > 0 }
    if (ult.isEmpty()) return moto.consumoPadrao
    return ult.sumOf { it.km } / ult.sumOf { it.litros }
}

fun oleoRestante(moto: Moto): Int = moto.kmUltimaTroca + moto.intervaloOleo - moto.kmAtual

/** Aceita "4,2" ou "4.2". Retorna null se vazio ou inválido. */
fun parseNum(s: String): Double? {
    val n = s.trim().replace(",", ".").toDoubleOrNull() ?: return null
    return if (n.isFinite() && n > 0) n else null
}
