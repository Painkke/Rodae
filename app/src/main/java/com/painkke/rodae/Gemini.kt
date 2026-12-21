package com.painkke.rodae

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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

    const val PROMPT_MOTO =
        "Encontre a motocicleta principal nesta foto. Responda apenas com JSON no formato " +
            "{\"box_2d\": [ymin, xmin, ymax, xmax]}, com coordenadas inteiras de 0 a 1000. " +
            "Se não houver moto, responda {\"box_2d\": null}."

    /** Foto na posição certa, com no máximo 1600 px, em JPEG base64. */
    private fun fotoBase64(context: Context, uri: Uri): String {
        val bmp = carregarBitmap(context, uri, 1600) ?: throw IllegalStateException("foto")
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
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
                            { main.post { erro("A chave da IA parece inválida. Confira na tela Moto.") }; return@thread }
                        codigo == 401 || codigo == 403 ->
                            { main.post { erro("A chave da IA foi recusada. Confira na tela Moto.") }; return@thread }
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

/**
 * Pede para a IA de imagem (Nano Banana) redesenhar a moto da foto em pixel art, com fundo liso.
 * Devolve a imagem gerada. Nem toda chave gratuita tem cota para gerar imagem: aí cai no [erro].
 */
fun Gemini.desenhar(context: Context, chave: String, uri: Uri, ok: (Bitmap) -> Unit, erro: (String) -> Unit) {
    val main = Handler(Looper.getMainLooper())
    thread {
        val img = try {
            val bmp = carregarBitmap(context, uri, 1024) ?: throw IllegalStateException()
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 85, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (e: Exception) {
            main.post { erro("foto não abriu") }
            return@thread
        }
        val prompt = "Redesenhe a motocicleta desta foto como pixel art no estilo de jogo 16-bit: vista de lado, " +
            "moto inteira e centralizada, mantendo o formato, as cores e os detalhes dessa moto. " +
            "Sem piloto, sem texto, sem logotipos, sem chão e sem sombra. Fundo totalmente branco e liso."
        val corpo = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray()
                .put(JSONObject().put("text", prompt))
                .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", img))))))
            .put("generationConfig", JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE")))
            .toString()
        var falha = "sem resposta"
        for (modelo in listOf("gemini-3.1-flash-lite-image", "gemini-3.1-flash-image", "gemini-2.5-flash-image")) {
            try {
                val con = (URL("https://generativelanguage.googleapis.com/v1beta/models/$modelo:generateContent").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 15000
                    readTimeout = 90000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-goog-api-key", chave.trim())
                }
                con.outputStream.use { it.write(corpo.toByteArray()) }
                val codigo = con.responseCode
                val texto = (if (codigo in 200..299) con.inputStream else con.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                if (codigo !in 200..299) {
                    falha = when (codigo) {
                        429 -> "cota gratuita de imagem esgotada"
                        403, 401 -> "chave sem acesso à geração de imagem"
                        404 -> "modelo indisponível"
                        else -> "erro $codigo"
                    }
                    continue
                }
                val partes = JSONObject(texto).getJSONArray("candidates").getJSONObject(0).getJSONObject("content").getJSONArray("parts")
                for (k in 0 until partes.length()) {
                    val p = partes.getJSONObject(k)
                    val dados = (p.optJSONObject("inlineData") ?: p.optJSONObject("inline_data"))?.optString("data")
                    if (!dados.isNullOrBlank()) {
                        val bytes = Base64.decode(dados, Base64.DEFAULT)
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) {
                            main.post { ok(bmp) }
                            return@thread
                        }
                    }
                }
                falha = "a IA não devolveu imagem"
            } catch (e: java.io.IOException) {
                main.post { erro("sem internet") }
                return@thread
            } catch (e: Exception) {
                falha = "resposta estranha"
            }
        }
        main.post { erro(falha) }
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
