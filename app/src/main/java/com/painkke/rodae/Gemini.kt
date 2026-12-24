package com.painkke.rodae

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Leitura das fotos pela IA do Google (Gemini), usando a chave gratuita da própria pessoa.
 * A chave fica só no celular (SharedPreferences), nunca no código.
 */
object Gemini {
    // Tenta do mais leve para o mais forte; se um modelo não existir mais, passa para o próximo.
    private val MODELOS = listOf("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-3.6-flash")

    const val PROMPT_BOMBA =
        "Esta é a foto do display de uma bomba de combustível no Brasil. Leia os números do display: " +
            "o valor total em reais, a quantidade de litros e o preço por litro. " +
            "Responda apenas com JSON no formato {\"total\": 25.00, \"litros\": 3.883, \"preco\": 6.44}, " +
            "usando ponto como separador decimal e null no que não der para ler."

    const val PROMPT_PAINEL =
        "Esta é a foto do painel de uma moto. Leia o hodômetro TOTAL (o contador de quilometragem), " +
            "não o velocímetro e não o hodômetro parcial. Se o último dígito for a casa decimal " +
            "(dígito em caixa de outra cor), não o inclua. " +
            "Responda apenas com JSON no formato {\"km\": 7302}, com null se não der para ler."

    /** Foto na posição certa, com no máximo 1600 px, em JPEG base64. */
    private fun fotoBase64(context: Context, uri: Uri): String {
        val bmp = carregarBitmap(context, uri, 1600) ?: throw IllegalStateException("foto")
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** O único modelo com pesquisa no Google sem custo, e só em chave que já usava ele. Nos outros, vai sem pesquisa. */
    private const val MODELO_COM_BUSCA = "gemini-2.5-flash-lite"

    class Resposta(val texto: String, val pesquisou: Boolean, val fontes: List<Pair<String, String>>)
    class Recusou(motivo: String) : Exception(motivo)

    private fun pedir(modelo: String, chave: String, corpo: JSONObject): Pair<Int, String> {
        val con = (URL("https://generativelanguage.googleapis.com/v1beta/models/$modelo:generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15000
            readTimeout = 60000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-goog-api-key", chave.trim())
        }
        con.outputStream.use { it.write(corpo.toString().toByteArray()) }
        val codigo = con.responseCode
        return codigo to ((if (codigo in 200..299) con.inputStream else con.errorStream)?.bufferedReader()?.use { it.readText() } ?: "")
    }

    /**
     * Faz uma pergunta só de texto. Tenta primeiro pesquisando no Google; se a chave não tiver esse direito,
     * pergunta sem pesquisa, e a resposta diz isso. Roda fora da tela.
     */
    fun perguntar(chave: String, pergunta: String): Resposta {
        fun corpo(busca: Boolean) = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", pergunta)))))
            .put("generationConfig", JSONObject().put("temperature", 0).also { if (!busca) it.put("responseMimeType", "application/json") })
            .also { if (busca) it.put("tools", JSONArray().put(JSONObject().put("google_search", JSONObject()))) }
        var motivo = "A IA não respondeu agora."
        for ((modelo, busca) in listOf(MODELO_COM_BUSCA to true) + MODELOS.map { it to false }) {
            val (codigo, texto) = pedir(modelo, chave, corpo(busca))
            if (codigo in 200..299) {
                val r = try { lerResposta(texto) } catch (e: Exception) { null }
                if (r != null) return Resposta(r.first, busca && r.second.isNotEmpty(), r.second)
            } else if (codigo == 401 || (codigo == 400 && texto.contains("API key", ignoreCase = true))) {
                throw Recusou("A chave da IA parece inválida. Confira em Ajustes.")
            } else if (codigo == 429) motivo = "O limite gratuito da IA acabou por agora."
        }
        throw Recusou(motivo)
    }

    /** O texto da resposta e as páginas que ela usou. */
    private fun lerResposta(texto: String): Pair<String, List<Pair<String, String>>> {
        val c = JSONObject(texto).getJSONArray("candidates").getJSONObject(0)
        val partes = c.getJSONObject("content").getJSONArray("parts")
        val t = (0 until partes.length()).joinToString("") { partes.getJSONObject(it).optString("text") }
        val paginas = c.optJSONObject("groundingMetadata")?.optJSONArray("groundingChunks")
        val fontes = if (paginas == null) emptyList() else (0 until paginas.length()).mapNotNull { i ->
            paginas.getJSONObject(i).optJSONObject("web")?.let { it.optString("title", "página") to it.optString("uri") }
        }.filter { it.second.startsWith("https://") }.distinctBy { it.first }
        return t to fontes
    }

    /**
     * Manda a foto com o pedido e devolve o JSON que a IA respondeu.
     * As respostas chegam na thread principal (pode mexer na tela direto).
     */
    fun ler(context: Context, chave: String, uri: Uri, prompt: String, ok: (JSONObject) -> Unit, erro: (String) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        thread {
            val img = try {
                fotoBase64(context, uri)
            } catch (e: Exception) {
                main.post { erro("Não consegui abrir a foto.") }
                return@thread
            }
            val corpo = JSONObject()
                .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray()
                    .put(JSONObject().put("text", prompt))
                    .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", img))))))
                .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 0))
                .toString()

            var ultimaFalha = "Não consegui falar com a IA."
            for (modelo in MODELOS) {
                try {
                    val url = URL("https://generativelanguage.googleapis.com/v1beta/models/$modelo:generateContent")
                    val con = (url.openConnection() as HttpURLConnection).apply {
                        requestMethod = "POST"
                        connectTimeout = 15000
                        readTimeout = 30000
                        doOutput = true
                        setRequestProperty("Content-Type", "application/json")
                        setRequestProperty("x-goog-api-key", chave.trim())
                    }
                    con.outputStream.use { it.write(corpo.toByteArray()) }
                    val codigo = con.responseCode
                    val texto = (if (codigo in 200..299) con.inputStream else con.errorStream)
                        ?.bufferedReader()?.use { it.readText() } ?: ""
                    when {
                        codigo in 200..299 -> {
                            val resposta = JSONObject(texto).getJSONArray("candidates").getJSONObject(0)
                                .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                            val json = JSONObject(resposta.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim())
                            main.post { ok(json) }
                            return@thread
                        }
                        codigo == 404 -> { ultimaFalha = "Modelo da IA indisponível."; continue }
                        codigo == 400 && texto.contains("API key", ignoreCase = true) ->
                            { main.post { erro("A chave da IA parece inválida. Confira em Ajustes.") }; return@thread }
                        codigo == 401 || codigo == 403 ->
                            { main.post { erro("A chave da IA foi recusada. Confira em Ajustes.") }; return@thread }
                        codigo == 429 ->
                            { main.post { erro("Limite gratuito da IA atingido. Tente daqui a pouco ou digite.") }; return@thread }
                        else -> { ultimaFalha = "A IA respondeu com erro ($codigo)."; continue }
                    }
                } catch (e: java.io.IOException) {
                    main.post { erro("Sem internet para a leitura por IA. Digite os valores.") }
                    return@thread
                } catch (e: Exception) {
                    ultimaFalha = "Não entendi a resposta da IA."
                }
            }
            main.post { erro(ultimaFalha) }
        }
    }
}

/** Número de um campo JSON, aceitando null, número ou texto ("6,44"). */
fun JSONObject.numero(campo: String): Double? {
    if (!has(campo) || isNull(campo)) return null
    return when (val v = get(campo)) {
        is Number -> v.toDouble()
        is String -> v.replace(",", ".").toDoubleOrNull()
        else -> null
    }?.takeIf { it > 0 }
}
