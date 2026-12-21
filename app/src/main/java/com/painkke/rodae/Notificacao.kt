package com.painkke.rodae

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.time.LocalDate
import java.util.concurrent.TimeUnit

private const val CANAL = "manutencao"

/** Roda uma vez por dia, mesmo com o app fechado, e avisa o que está perto de vencer. */
class AvisoWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        verificarEAvisar(applicationContext)
        return Result.success()
    }
}

fun agendarAvisos(context: Context) {
    val pedido = PeriodicWorkRequestBuilder<AvisoWorker>(1, TimeUnit.DAYS).build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork("avisos", ExistingPeriodicWorkPolicy.KEEP, pedido)
}

/** Monta as linhas do aviso: itens da revisão e documentos perto de vencer. */
fun linhasDeAviso(store: Store): List<String> {
    val moto = store.loadMoto()
    val itens = itensPertoDeVencer(store.loadItens(moto), moto.kmAtual).map {
        val r = it.restante(moto.kmAtual)
        if (r <= 0) "${it.nome}: vencido há ${fmtInt(-r)} km" else "${it.nome}: faltam ${fmtInt(r)} km"
    }
    val docs = documentosPertoDeVencer(store.loadDocumentos()).map { (nome, dias) -> textoPrazo(nome, dias) }
    return itens + docs
}

fun verificarEAvisar(context: Context) {
    if (Build.VERSION.SDK_INT >= 33 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) return

    val store = Store(context)
    val linhas = linhasDeAviso(store)
    if (linhas.isEmpty()) return

    // Não repete o mesmo aviso todo dia: só se mudou ou se já faz 3 dias.
    val texto = linhas.joinToString("\n")
    val hoje = LocalDate.now().toEpochDay()
    val (ultimoTexto, ultimoDia) = store.loadUltimoAviso()
    if (texto == ultimoTexto && hoje - ultimoDia < 3) return

    val nm = context.getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= 26) {
        nm.createNotificationChannel(NotificationChannel(CANAL, "Manutenção e documentos", NotificationManager.IMPORTANCE_DEFAULT))
    }
    val abrir = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val n = NotificationCompat.Builder(context, CANAL)
        .setSmallIcon(R.drawable.ic_notificacao)
        .setContentTitle(if (linhas.size == 1) "Rodaê: atenção" else "Rodaê: ${linhas.size} avisos")
        .setContentText(linhas.first())
        .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
        .setContentIntent(abrir)
        .setAutoCancel(true)
        .build()
    try {
        NotificationManagerCompat.from(context).notify(1, n)
        store.saveUltimoAviso(texto, hoje)
    } catch (e: SecurityException) {
        // Permissão retirada no meio do caminho: só não avisa.
    }
}
