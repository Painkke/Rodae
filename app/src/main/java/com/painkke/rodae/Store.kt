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
class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("rodae", Context.MODE_PRIVATE)
    /** Só a chave da IA. Num arquivo à parte, que a cópia automática do Android pula (res/xml/copia_*.xml). */
    private val segredo = context.getSharedPreferences("segredo", Context.MODE_PRIVATE)

    init { loadChave() } // quem atualiza o app já tem a chave mudada de lugar ao abrir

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

    /** Leitura e gravação simples de um texto (usado pelas partes novas: viagens, contato...). */
    fun prefsTexto(chave: String): String? = prefs.getString(chave, null)
    fun salvarTexto(chave: String, valor: String) = prefs.edit().putString(chave, valor).apply()

    /** Chave gratuita do Gemini (Google AI Studio). Fica só neste celular. */
    fun loadChave(): String {
        // Até a 0.13 ela ficava junto do resto: muda de lugar na primeira leitura
        prefs.getString("geminiChave", null)?.let { antiga ->
            if (antiga.isNotBlank() && segredo.getString("geminiChave", null) == null) saveChave(antiga)
            prefs.edit().remove("geminiChave").apply()
        }
        return segredo.getString("geminiChave", "") ?: ""
    }
    fun saveChave(chave: String) = segredo.edit().putString("geminiChave", chave.trim()).apply()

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

    // ---------- Revisão ----------

    /** Tudo o que já foi guardado, inclusive de peças que não estão mais em volta da moto. */
    private fun itensGuardados(): List<ItemRevisao> {
        val raw = prefs.getString("itens", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            val feitas = loadManutencoes()
            val inicio = loadKmInicial()
            (0 until arr.length()).map { itemDoJson(arr.getJSONObject(it), feitas, inicio) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Os itens da revisão desta moto: as peças que ela tem, com o que já se sabe de cada uma. */
    fun loadItens(moto: Moto): List<ItemRevisao> {
        val guardados = itensGuardados().associateBy { it.id }
        return loadPecas().map { guardados[it] ?: itemNovo(it, moto) }
    }

    fun temItens(): Boolean = prefs.contains("itens")

    /** Guarda os itens. O que se sabia de uma peça que saiu da lista continua guardado, para quando ela voltar. */
    fun saveItens(itens: List<ItemRevisao>) {
        val ids = itens.map { it.id }.toSet()
        val arr = JSONArray()
        (itens + itensGuardados().filter { it.id !in ids }).forEach { arr.put(itemEmJson(it)) }
        prefs.edit().putString("itens", arr.toString()).apply()
    }

    fun loadManutencoes(): List<Manutencao> {
        val raw = prefs.getString("manutencoes", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { manutencaoDoJson(arr.getJSONObject(it)) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun saveManutencoes(lista: List<Manutencao>) {
        val arr = JSONArray()
        lista.forEach { arr.put(manutencaoEmJson(it)) }
        prefs.edit().putString("manutencoes", arr.toString()).apply()
    }

    // ---------- Conquistas: id -> quando desbloqueou ----------

    fun loadConquistas(): Map<String, Long> {
        val raw = prefs.getString("conquistas", null) ?: return emptyMap()
        return try {
            val o = JSONObject(raw)
            o.keys().asSequence().associateWith { o.getLong(it) }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    fun saveConquistas(m: Map<String, Long>) {
        val o = JSONObject()
        m.forEach { (k, v) -> o.put(k, v) }
        prefs.edit().putString("conquistas", o.toString()).apply()
    }

    // ---------- Checklist e documentos ----------

    fun loadChecklist(): Set<Int> = prefs.getString("checklist", "")!!
        .split(",").mapNotNull { it.toIntOrNull() }.toSet()

    fun saveChecklist(marcados: Set<Int>) = prefs.edit().putString("checklist", marcados.joinToString(",")).apply()

    fun checklistJaCompleto(): Boolean = prefs.getString("checklistCompleto", "") == "1"
    fun marcarChecklistCompleto() = prefs.edit().putString("checklistCompleto", "1").apply()

    fun loadDocumentos(): Documentos {
        val raw = prefs.getString("documentos", null) ?: return Documentos()
        return try {
            val o = JSONObject(raw)
            fun dia(k: String): Long? = if (o.has(k) && !o.isNull(k)) o.getLong(k) else null
            Documentos(dia("ipva"), dia("licenciamento"), dia("cnh"))
        } catch (e: Exception) {
            Documentos()
        }
    }

    fun saveDocumentos(d: Documentos) {
        val o = JSONObject()
        d.ipva?.let { o.put("ipva", it) }
        d.licenciamento?.let { o.put("licenciamento", it) }
        d.cnh?.let { o.put("cnh", it) }
        prefs.edit().putString("documentos", o.toString()).apply()
    }

    // ---------- Km em que a pessoa começou a usar o app (para as conquistas de km) ----------

    fun loadKmInicial(): Int = prefs.getString("kmInicial", "")?.toIntOrNull() ?: 0
    fun saveKmInicial(km: Int) = prefs.edit().putString("kmInicial", km.toString()).apply()

    // ---------- Cor da moto no desenho ----------

    fun loadCorMoto(): String = prefs.getString("corMoto", "laranja") ?: "laranja"
    fun saveCorMoto(id: String) = prefs.edit().putString("corMoto", id).remove("motoPixel").apply()

    // ---------- Último aviso mandado (para não repetir todo dia) ----------

    fun loadUltimoAviso(): Pair<String, Long> =
        Pair(prefs.getString("ultimoAvisoTexto", "") ?: "", prefs.getString("ultimoAvisoDia", "")?.toLongOrNull() ?: 0L)

    fun saveUltimoAviso(texto: String, dia: Long) =
        prefs.edit().putString("ultimoAvisoTexto", texto).putString("ultimoAvisoDia", dia.toString()).apply()

    // ---------- Backup ----------

    /** Tudo o que o app guarda, num JSON (inclusive o percurso das viagens). A chave da IA fica de fora. */
    fun exportar(): String {
        val dados = JSONObject()
        prefs.all.forEach { (k, v) -> if (k != "geminiChave" && v is String) dados.put(k, v) }
        val percursos = JSONObject()
        java.io.File(context.filesDir, "trajetos").listFiles()?.forEach { f ->
            if (f.name.endsWith(".json")) percursos.put(f.name.removeSuffix(".json"), f.readText())
        }
        val planos = JSONObject()
        java.io.File(context.filesDir, "planos").listFiles()?.forEach { f ->
            if (f.name.endsWith(".json")) planos.put(f.name.removeSuffix(".json"), f.readText())
        }
        return JSONObject()
            .put("app", "rodae")
            .put("versaoBackup", 3)
            .put("criadoEm", System.currentTimeMillis())
            .put("dados", dados)
            .put("percursos", percursos)
            .put("planos", planos)
            .toString()
    }

    /** Restaura um backup. Devolve false se o arquivo não for um backup do Rodaê. */
    fun importar(texto: String): Boolean {
        val o = try { JSONObject(texto) } catch (e: Exception) { return false }
        if (o.optString("app") != "rodae") return false
        val dados = o.optJSONObject("dados") ?: return false
        loadChave() // tira a chave daqui antes de limpar
        val ed = prefs.edit().clear()
        dados.keys().forEach { k -> if (k != "geminiChave") ed.putString(k, dados.getString(k)) }
        ed.apply()
        // Percursos das viagens (backups da versão 1 não têm: tudo bem)
        o.optJSONObject("percursos")?.let { p ->
            val dir = java.io.File(context.filesDir, "trajetos").apply { mkdirs() }
            p.keys().forEach { id ->
                if (id.all { it.isDigit() }) java.io.File(dir, "$id.json").writeText(p.getString(id))
            }
        }
        // Viagens planejadas (backups antes da versão 3 não têm)
        o.optJSONObject("planos")?.let { p ->
            val dir = java.io.File(context.filesDir, "planos").apply { mkdirs() }
            p.keys().forEach { id ->
                if (id.matches(Regex("p[0-9]+"))) java.io.File(dir, "$id.json").writeText(p.getString(id))
            }
        }
        return true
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
