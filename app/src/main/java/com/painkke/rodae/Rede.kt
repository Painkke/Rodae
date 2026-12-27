package com.painkke.rodae

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.concurrent.thread

/**
 * Acesso à internet (serviços gratuitos do OpenStreetMap, OSRM e Open-Meteo) e à localização.
 * Tudo roda fora da tela e responde na thread principal.
 */
object Rede {
    private const val AGENTE = "Rodae/0.5 (app Android pessoal; github.com/Painkke/Rodae)"
    private val main = Handler(Looper.getMainLooper())

    /** Faz a chamada (GET, ou POST se [corpo] vier) e devolve o texto. Lança erro se falhar. */
    fun texto(url: String, corpo: String? = null, timeoutSeg: Int = 30): String {
        val con = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000
            readTimeout = timeoutSeg * 1000
            setRequestProperty("User-Agent", AGENTE)
            setRequestProperty("Accept-Language", "pt-BR")
            if (corpo != null) {
                requestMethod = "POST"
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            }
        }
        if (corpo != null) con.outputStream.use { it.write(corpo.toByteArray()) }
        val codigo = con.responseCode
        if (codigo !in 200..299) throw java.io.IOException("HTTP $codigo")
        return con.inputStream.bufferedReader().use { it.readText() }
    }

    /** Roda [trabalho] em segundo plano; entrega o resultado ou uma mensagem de erro na tela. */
    fun <T> fundo(trabalho: () -> T, ok: (T) -> Unit, erro: (String) -> Unit) {
        thread {
            try {
                val r = trabalho()
                main.post { ok(r) }
            } catch (e: MontagemCancelada) {
                // A pessoa desistiu: não há o que mostrar
            } catch (e: ServicoOcupado) {
                main.post { erro("O serviço do mapa está ocupado agora. Espere 1 minuto e tente de novo.") }
            } catch (e: java.io.IOException) {
                main.post { erro("Sem internet ou serviço fora do ar. Tente de novo.") }
            } catch (e: Exception) {
                main.post { erro("Algo deu errado: ${e.message ?: "erro"}") }
            }
        }
    }

    /** Roda na thread da tela, depois de [ms] milésimos se for o caso. */
    fun naTela(ms: Long = 0L, acao: () -> Unit) { main.postDelayed({ acao() }, ms) }

    fun codificar(s: String): String = URLEncoder.encode(s, "UTF-8")

    // ---------- Endereços (Nominatim / OpenStreetMap) ----------

    /** Procura um lugar pelo nome ("Oiapoque, AP"). Prefere o Brasil. */
    fun buscarLugar(nome: String): Pair<Ponto, String>? {
        val t = texto("https://nominatim.openstreetmap.org/search?format=json&limit=1&countrycodes=br&q=${codificar(nome)}")
        val arr = JSONArray(t)
        if (arr.length() == 0) return null
        val o = arr.getJSONObject(0)
        return Ponto(o.getString("lat").toDouble(), o.getString("lon").toDouble()) to o.optString("display_name", nome)
    }

    /** O número do município no OpenStreetMap, mesmo com o nome escrito um pouco diferente. */
    fun limiteDoMunicipio(cidade: String, uf: String): Long? {
        val arr = JSONArray(texto("https://nominatim.openstreetmap.org/search?format=json&limit=5&countrycodes=br&q=${codificar("$cidade, $uf")}"))
        return (0 until arr.length()).map { arr.getJSONObject(it) }.firstOrNull { it.optString("osm_type") == "relation" && it.optString("class") == "boundary" }?.optLong("osm_id")
    }

    /** Nome curto da cidade mais perto de um ponto. */
    fun nomeDaCidade(p: Ponto): String? {
        val t = texto("https://nominatim.openstreetmap.org/reverse?format=json&zoom=10&lat=${p.lat}&lon=${p.lon}")
        val a = JSONObject(t).optJSONObject("address") ?: return null
        val cidade = listOf("city", "municipality", "town", "village", "county").firstNotNullOfOrNull { k -> a.optString(k).takeIf { it.isNotBlank() } }
        val uf = a.optString("ISO3166-2-lvl4").substringAfter("-", "").takeIf { it.isNotBlank() }
        return cidade?.let { if (uf != null) "$it/$uf" else it }
    }

    // ---------- Rota (OSRM) ----------

    data class Rota(val pontos: List<Ponto>, val km: Double)

    fun rota(de: Ponto, ate: Ponto, meio: List<Ponto> = emptyList()): Rota? {
        val todos = (listOf(de) + meio + ate).joinToString(";") { String.format(java.util.Locale.US, "%.6f,%.6f", it.lon, it.lat) }
        val t = texto(
            "https://router.project-osrm.org/route/v1/driving/$todos" +
                "?overview=full&geometries=geojson",
            timeoutSeg = 45,
        )
        val o = JSONObject(t)
        if (o.optString("code") != "Ok") return null
        val r = o.getJSONArray("routes").getJSONObject(0)
        val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
        val pts = (0 until coords.length()).map { i -> coords.getJSONArray(i).let { Ponto(it.getDouble(1), it.getDouble(0)) } }
        return Rota(pts, r.getDouble("distance") / 1000.0)
    }

    // ---------- Pontos de apoio (Overpass / OpenStreetMap) ----------

    private val SERVIDORES_OVERPASS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
        "https://maps.mail.ru/osm/tools/overpass/api/interpreter",
    )

    /**
     * Pergunta ao Overpass. Quando ele está ocupado, às vezes responde uma página de erro
     * em vez de JSON: aí tenta o outro servidor e, se nada der, avisa com uma mensagem clara.
     * [espera]: quantos segundos aguardar cada servidor.
     */
    fun overpass(consulta: String, espera: Int = 90): JSONObject {
        for (s in SERVIDORES_OVERPASS + SERVIDORES_OVERPASS.first()) {
            try {
                val t = texto(s, "data=" + codificar(consulta), timeoutSeg = espera).trim()
                if (t.startsWith("{")) return JSONObject(t)
            } catch (e: Exception) {
                Thread.sleep(1500) // dá um respiro antes de tentar o próximo
            }
        }
        throw ServicoOcupado()
    }

    // ---------- Clima (Open-Meteo) ----------

    /** Chance máxima de chuva (%) por dia, nos próximos [dias] dias, para cada ponto. */
    fun chuva(pontos: List<Ponto>, dias: Int = 3): List<List<Int>> {
        if (pontos.isEmpty()) return emptyList()
        val lats = pontos.joinToString(",") { String.format(java.util.Locale.US, "%.4f", it.lat) }
        val lons = pontos.joinToString(",") { String.format(java.util.Locale.US, "%.4f", it.lon) }
        val t = texto(
            "https://api.open-meteo.com/v1/forecast?latitude=$lats&longitude=$lons" +
                "&daily=precipitation_probability_max&forecast_days=$dias&timezone=auto"
        )
        fun ler(o: JSONObject): List<Int> {
            val a = o.getJSONObject("daily").getJSONArray("precipitation_probability_max")
            return (0 until a.length()).map { if (a.isNull(it)) 0 else a.getInt(it) }
        }
        return if (t.trim().startsWith("[")) {
            val arr = JSONArray(t)
            (0 until arr.length()).map { ler(arr.getJSONObject(it)) }
        } else listOf(ler(JSONObject(t)))
    }
}

class ServicoOcupado : Exception("serviço ocupado")

// ---------- Localização ----------

fun temLocalizacao(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

/** A localização veio de um aplicativo que finge estar em outro lugar? */
@Suppress("DEPRECATION")
val Location.falsa: Boolean get() = if (android.os.Build.VERSION.SDK_INT >= 31) isMock else isFromMockProvider

/**
 * Pega a localização atual (até 20 s). Se não vier uma nova, usa a última conhecida.
 * [validade]: até quanto tempo atrás uma posição ainda serve. [soNova]: na dúvida, prefere não responder com uma velha.
 */
@SuppressLint("MissingPermission")
fun localizacaoAtual(context: Context, validade: Long = 120_000, soNova: Boolean = false, resposta: (Location?) -> Unit) {
    if (!temLocalizacao(context)) { resposta(null); return }
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    val ultima = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        .mapNotNull { p -> try { lm.getLastKnownLocation(p) } catch (e: Exception) { null } }
        .maxByOrNull { it.time }
    // Recente? Já serve.
    if (ultima != null && System.currentTimeMillis() - ultima.time < validade) { resposta(ultima); return }

    val main = Handler(Looper.getMainLooper())
    var respondeu = false
    lateinit var ouvinte: LocationListener
    fun fim(l: Location?) {
        if (respondeu) return
        respondeu = true
        try { lm.removeUpdates(ouvinte) } catch (e: Exception) { }
        resposta(l)
    }
    ouvinte = ouvinteDeLocal { fim(it) }
    listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { p ->
        try {
            if (lm.isProviderEnabled(p)) lm.requestLocationUpdates(p, 1000L, 0f, ouvinte, Looper.getMainLooper())
        } catch (e: Exception) { }
    }
    main.postDelayed({ fim(ultima.takeIf { !soNova }) }, 20_000)
}

/**
 * Para botões que precisam da localização: roda a ação na hora ou, se ainda não tem permissão, pede e roda
 * depois do "permitir". Se a pessoa disser não, chama [negada].
 */
@androidx.compose.runtime.Composable
fun lembrarComLocalizacao(negada: () -> Unit): (() -> Unit) -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    val pendente = androidx.compose.runtime.remember { arrayOfNulls<() -> Unit>(1) }
    val pedir = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val acao = pendente[0]
        pendente[0] = null
        if (temLocalizacao(context)) acao?.invoke() else negada()
    }
    return { acao ->
        if (temLocalizacao(context)) acao() else {
            pendente[0] = acao
            pedir.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
}

fun Location.ponto() = Ponto(latitude, longitude)

/**
 * Ouvinte de localização com todos os métodos implementados
 * (no Android 10 e anteriores eles não têm versão padrão e o app fecharia).
 */
fun ouvinteDeLocal(aoMudar: (Location) -> Unit): LocationListener = object : LocationListener {
    override fun onLocationChanged(location: Location) = aoMudar(location)
    @Deprecated("Obrigatório no Android antigo")
    override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
    override fun onProviderEnabled(provider: String) {}
    override fun onProviderDisabled(provider: String) {}
}
