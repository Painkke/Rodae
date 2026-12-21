package com.painkke.rodae

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Uma viagem gravada. O percurso fica num arquivo à parte (pode ter milhares de pontos). */
data class Viagem(val id: String, val inicio: Long, val fim: Long, val km: Double, val velMaxKmh: Double = 0.0) {
    val horas: Double get() = (fim - inicio) / 3_600_000.0
}

/** O que está sendo gravado agora (a tela lê daqui e atualiza sozinha). */
object TrajetoAtual {
    var gravando by mutableStateOf(false)
    var km by mutableDoubleStateOf(0.0)
    var inicio by mutableLongStateOf(0L)
    var velMax by mutableDoubleStateOf(0.0)
    var semSinal by mutableStateOf(true)
    val pontos = mutableStateListOf<Ponto>()
    /** Última viagem salva (para a tela oferecer "somar ao hodômetro"). */
    var ultimaSalva by mutableStateOf<Viagem?>(null)
    /** Cidades que a última viagem carimbou no passaporte (preenchido logo depois de salvar). */
    var carimbosNovos by mutableStateOf<List<String>>(emptyList())
}

// ---------- Guardar viagens ----------

fun Store.loadViagens(): List<Viagem> {
    val raw = prefsTexto("viagens") ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Viagem(o.getString("id"), o.getLong("inicio"), o.getLong("fim"), o.getDouble("km"), o.optDouble("velMax", 0.0))
        }
    } catch (e: Exception) {
        emptyList()
    }
}

fun Store.saveViagens(lista: List<Viagem>) {
    val arr = JSONArray()
    lista.forEach {
        arr.put(JSONObject().put("id", it.id).put("inicio", it.inicio).put("fim", it.fim).put("km", it.km).put("velMax", it.velMaxKmh))
    }
    salvarTexto("viagens", arr.toString())
}

private fun arquivoTrajeto(context: Context, id: String) = File(File(context.filesDir, "trajetos").apply { mkdirs() }, "$id.json")

fun salvarPercurso(context: Context, id: String, pontos: List<Ponto>) {
    val arr = JSONArray()
    pontos.forEach { arr.put(JSONArray().put(it.lat).put(it.lon)) }
    arquivoTrajeto(context, id).writeText(arr.toString())
}

fun lerPercurso(context: Context, id: String): List<Ponto> = try {
    val arr = JSONArray(arquivoTrajeto(context, id).readText())
    (0 until arr.length()).map { arr.getJSONArray(it).let { p -> Ponto(p.getDouble(0), p.getDouble(1)) } }
} catch (e: Exception) {
    emptyList()
}

fun apagarPercurso(context: Context, id: String) {
    arquivoTrajeto(context, id).delete()
}

// ---------- Serviço que grava com a tela desligada ----------

class TrajetoService : Service() {
    private var lm: LocationManager? = null
    private var ultimo: Location? = null
    private var id = ""
    private var contador = 0
    private val ouvinte: LocationListener = ouvinteDeLocal { novaPosicao(it) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACAO_PARAR) {
            finalizar()
        } else if (!TrajetoAtual.gravando) {
            iniciar()
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun iniciar() {
        val n = notificacao("Gravando o trajeto…")
        val tipo = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(this, NOTIF_ID, n, tipo)
        id = System.currentTimeMillis().toString()
        TrajetoAtual.pontos.clear()
        TrajetoAtual.km = 0.0
        TrajetoAtual.velMax = 0.0
        TrajetoAtual.semSinal = true
        TrajetoAtual.inicio = System.currentTimeMillis()
        TrajetoAtual.ultimaSalva = null
        TrajetoAtual.gravando = true
        ultimo = null
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            lm?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 5f, ouvinte, Looper.getMainLooper())
        } catch (e: Exception) {
            finalizar()
        }
    }

    private fun novaPosicao(l: Location) {
        if (!TrajetoAtual.gravando) return
        if (l.hasAccuracy() && l.accuracy > 35f) return // ponto ruim (GPS impreciso)
        TrajetoAtual.semSinal = false
        val ant = ultimo
        if (ant != null) {
            val metros = ant.distanceTo(l)
            if (metros < 8f) return // parado ou tremida do GPS
            val segundos = ((l.time - ant.time) / 1000.0).coerceAtLeast(1.0)
            val kmh = metros / segundos * 3.6
            if (kmh > 180) return // salto do GPS
            TrajetoAtual.km += metros / 1000.0
            if (kmh > TrajetoAtual.velMax) TrajetoAtual.velMax = kmh
        }
        ultimo = l
        TrajetoAtual.pontos.add(Ponto(l.latitude, l.longitude))
        contador++
        if (contador % 15 == 0) {
            val nm = getSystemService(NotificationManager::class.java)
            try { nm.notify(NOTIF_ID, notificacao("Gravando: ${fmt(TrajetoAtual.km, 1)} km")) } catch (e: SecurityException) { }
        }
        // Salva o percurso de tempos em tempos, para não perder tudo se o celular fechar o app.
        if (contador % 60 == 0) salvarPercurso(this, id, TrajetoAtual.pontos.toList())
    }

    private fun finalizar() {
        try { lm?.removeUpdates(ouvinte) } catch (e: Exception) { }
        if (TrajetoAtual.gravando && TrajetoAtual.km >= 0.2 && id.isNotEmpty()) {
            val v = Viagem(id, TrajetoAtual.inicio, System.currentTimeMillis(), TrajetoAtual.km, TrajetoAtual.velMax)
            salvarPercurso(this, id, TrajetoAtual.pontos.toList())
            val store = Store(this)
            store.saveViagens(store.loadViagens() + v)
            TrajetoAtual.ultimaSalva = v
        } else if (id.isNotEmpty()) {
            apagarPercurso(this, id)
        }
        TrajetoAtual.gravando = false
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (TrajetoAtual.gravando) finalizar()
        super.onDestroy()
    }

    private fun notificacao(texto: String): android.app.Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CANAL, "Gravação do trajeto", NotificationManager.IMPORTANCE_LOW))
        }
        val abrir = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val parar = PendingIntent.getService(
            this, 2, Intent(this, TrajetoService::class.java).setAction(ACAO_PARAR),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setContentTitle("Rodaê")
            .setContentText(texto)
            .setOngoing(true)
            .setContentIntent(abrir)
            .addAction(0, "Parar e salvar", parar)
            .build()
    }

    companion object {
        const val ACAO_PARAR = "com.painkke.rodae.PARAR"
        private const val CANAL = "trajeto"
        private const val NOTIF_ID = 7

        fun iniciar(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, TrajetoService::class.java))
        }

        fun parar(context: Context) {
            context.startService(Intent(context, TrajetoService::class.java).setAction(ACAO_PARAR))
        }
    }
}
