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
data class Viagem(val id: String, val inicio: Long, val fim: Long, val km: Double, val velMaxKmh: Double = 0.0, val paradoMs: Long = 0) {
    /** Tempo rodando: as pausas não contam. */
    val horas: Double get() = (fim - inicio - paradoMs).coerceAtLeast(0) / 3_600_000.0
}

/** O que está sendo gravado agora (a tela lê daqui e atualiza sozinha). */
object TrajetoAtual {
    /** Tem uma viagem aberta, gravando ou pausada. */
    var gravando by mutableStateOf(false)
    /** Quando a pausa começou; 0 = gravando. */
    var desde by mutableLongStateOf(0L)
    val pausada: Boolean get() = gravando && desde > 0
    /** Quanto ficou parada nas pausas que já terminaram. */
    var parado by mutableLongStateOf(0L)
    /** Parou porque o celular fechou o app, e não porque a pessoa pausou. */
    var caiu by mutableStateOf(false)
    var gpsFalso by mutableStateOf(false)
    var id = ""
    var km by mutableDoubleStateOf(0.0)
    var inicio by mutableLongStateOf(0L)
    var velMax by mutableDoubleStateOf(0.0)
    var semSinal by mutableStateOf(true)
    val pontos = mutableStateListOf<Ponto>()
    /** Em que pontos o percurso recomeça depois de uma pausa. */
    val quebras = mutableStateListOf<Int>()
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
            Viagem(o.getString("id"), o.getLong("inicio"), o.getLong("fim"), o.getDouble("km"), o.optDouble("velMax", 0.0), o.optLong("parado"))
        }
    } catch (e: Exception) {
        emptyList()
    }
}

fun Store.saveViagens(lista: List<Viagem>) {
    val arr = JSONArray()
    lista.forEach {
        arr.put(JSONObject().put("id", it.id).put("inicio", it.inicio).put("fim", it.fim).put("km", it.km).put("velMax", it.velMaxKmh).put("parado", it.paradoMs))
    }
    salvarTexto("viagens", arr.toString())
}

private fun arquivoTrajeto(context: Context, id: String) = File(File(context.filesDir, "trajetos").apply { mkdirs() }, "$id.json")

/** Cada ponto é [lat, lon]; o que recomeça depois de uma pausa leva um 1 no fim. */
fun salvarPercurso(context: Context, id: String, pontos: List<Ponto>, quebras: List<Int> = emptyList()) {
    val arr = JSONArray()
    val corte = quebras.toSet()
    pontos.forEachIndexed { i, p -> arr.put(JSONArray().put(p.lat).put(p.lon).also { if (i in corte) it.put(1) }) }
    arquivoTrajeto(context, id).writeText(arr.toString())
}

fun lerPercurso(context: Context, id: String): List<Ponto> = try {
    val arr = JSONArray(arquivoTrajeto(context, id).readText())
    (0 until arr.length()).map { arr.getJSONArray(it).let { p -> Ponto(p.getDouble(0), p.getDouble(1)) } }
} catch (e: Exception) {
    emptyList()
}

/** O percurso separado pelas pausas, para o mapa. */
fun lerTrechos(context: Context, id: String): List<List<Ponto>> = try {
    val arr = JSONArray(arquivoTrajeto(context, id).readText())
    trechosDoPercurso(
        (0 until arr.length()).map { arr.getJSONArray(it).let { p -> Ponto(p.getDouble(0), p.getDouble(1)) } },
        (0 until arr.length()).filter { arr.getJSONArray(it).length() > 2 },
    )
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
    private var contador = 0
    /** Voltou de uma pausa: o próximo ponto começa um pedaço novo. */
    private var recomecou = false
    private val ouvinte: LocationListener = ouvinteDeLocal { novaPosicao(it) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACAO_PARAR -> finalizar(true)
            ACAO_DESCARTAR -> finalizar(false)
            ACAO_PAUSAR -> pausar()
            else -> if (!TrajetoAtual.gravando || TrajetoAtual.pausada) ligar()
        }
        return START_NOT_STICKY
    }

    @SuppressLint("MissingPermission")
    private fun ligar() {
        val n = notificacao("Gravando o trajeto…")
        val tipo = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        ServiceCompat.startForeground(this, NOTIF_ID, n, tipo)
        val agora = System.currentTimeMillis()
        val t = TrajetoAtual
        if (t.pausada) {
            t.parado = tempoParado(agora, t.parado, t.desde)
            recomecou = t.pontos.isNotEmpty()
        } else {
            t.id = agora.toString()
            t.pontos.clear(); t.quebras.clear()
            t.km = 0.0; t.velMax = 0.0; t.parado = 0
            t.inicio = agora
            t.ultimaSalva = null
            t.gravando = true
        }
        t.desde = 0; t.caiu = false; t.semSinal = true; t.gpsFalso = false
        ultimo = null
        cancelarAvisoDePausa()
        Gravacao.guardar(this)
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        try {
            lm?.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 5f, ouvinte, Looper.getMainLooper())
        } catch (e: Exception) {
            if (t.pontos.isEmpty()) finalizar(false) else pausar()
            return
        }
        // A primeira notificação saiu antes de a pausa acabar; esta já tem os botões
        try { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notificacao("Gravando o trajeto…")) } catch (e: SecurityException) { }
    }

    /** Desliga o GPS e guarda tudo. A viagem fica aberta, mesmo com o app fechado, até continuar ou terminar. */
    private fun pausar() {
        if (!TrajetoAtual.gravando) { stopSelf(); return }
        soltarGps()
        if (!TrajetoAtual.pausada) TrajetoAtual.desde = System.currentTimeMillis()
        Gravacao.guardar(this)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        avisarPausa()
        stopSelf()
    }

    private fun soltarGps() { try { lm?.removeUpdates(ouvinte) } catch (e: Exception) { } }

    private fun novaPosicao(l: Location) {
        if (!TrajetoAtual.gravando || TrajetoAtual.pausada) return
        TrajetoAtual.gpsFalso = l.falsa
        if (l.falsa) return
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
        if (recomecou) { TrajetoAtual.quebras.add(TrajetoAtual.pontos.size); recomecou = false }
        TrajetoAtual.pontos.add(Ponto(l.latitude, l.longitude))
        contador++
        if (contador % 15 == 0) {
            val nm = getSystemService(NotificationManager::class.java)
            try { nm.notify(NOTIF_ID, notificacao("Gravando: ${fmt(TrajetoAtual.km, 1)} km")) } catch (e: SecurityException) { }
        }
        // Salva o percurso de tempos em tempos, para não perder tudo se o celular fechar o app.
        if (contador % 30 == 0) Gravacao.guardar(this)
    }

    private fun finalizar(salvar: Boolean) {
        soltarGps()
        cancelarAvisoDePausa()
        Gravacao.terminar(this, salvar)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        // O Android desligou a gravação por conta própria: a viagem fica pausada, sem perder nada
        if (TrajetoAtual.gravando && !TrajetoAtual.pausada) {
            soltarGps()
            TrajetoAtual.desde = System.currentTimeMillis(); TrajetoAtual.caiu = true
            Gravacao.guardar(this)
            avisarPausa()
        }
        super.onDestroy()
    }

    private fun notificacao(texto: String): android.app.Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CANAL, "Gravação do trajeto", NotificationManager.IMPORTANCE_LOW))
        }
        val abrir = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fun acao(n: Int, qual: String) = PendingIntent.getService(
            this, n, Intent(this, TrajetoService::class.java).setAction(qual),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CANAL)
            .setSmallIcon(R.drawable.ic_notificacao)
            .setContentTitle("Rodaê")
            .setContentText(texto)
            .setOngoing(true)
            .setContentIntent(abrir)
            .apply {
                // Pausada, é só tocar: o app abre, e continuar precisa dele na tela por causa do GPS
                if (!TrajetoAtual.pausada) { addAction(0, "Pausar", acao(3, ACAO_PAUSAR)); addAction(0, "Parar e salvar", acao(2, ACAO_PARAR)) }
            }
            .build()
    }

    private fun avisarPausa() {
        try { getSystemService(NotificationManager::class.java).notify(NOTIF_PAUSA, notificacao("Viagem pausada, ${fmt(TrajetoAtual.km, 1)} km. Toque para continuar.")) } catch (e: SecurityException) { }
    }

    private fun cancelarAvisoDePausa() { try { getSystemService(NotificationManager::class.java).cancel(NOTIF_PAUSA) } catch (e: Exception) { } }

    companion object {
        const val ACAO_PARAR = "com.painkke.rodae.PARAR"
        const val ACAO_PAUSAR = "com.painkke.rodae.PAUSAR"
        const val ACAO_DESCARTAR = "com.painkke.rodae.DESCARTAR"
        private const val CANAL = "trajeto"
        private const val NOTIF_ID = 7
        private const val NOTIF_PAUSA = 8

        /** Começa uma viagem ou continua a que está pausada. */
        fun iniciar(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, TrajetoService::class.java))
        }

        fun parar(context: Context) = mandar(context, ACAO_PARAR)
        fun pausar(context: Context) = mandar(context, ACAO_PAUSAR)
        fun descartar(context: Context) = mandar(context, ACAO_DESCARTAR)

        private fun mandar(context: Context, acao: String) {
            context.startService(Intent(context, TrajetoService::class.java).setAction(acao))
        }
    }
}
