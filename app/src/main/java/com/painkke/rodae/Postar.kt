package com.painkke.rodae

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File

/** Uma rede para postar: nome no botão, pacote do app e cor do botão. */
data class RedeSocial(val nome: String, val detalhe: String, val pacotes: List<String>, val cor: Color)

val REDES = listOf(
    RedeSocial("Instagram", "story, reels, feed ou direct", listOf("com.instagram.android"), Color(0xFFE1306C)),
    RedeSocial("WhatsApp", "status ou conversa", listOf("com.whatsapp", "com.whatsapp.w4b"), Color(0xFF25D366)),
    RedeSocial("Facebook", "story ou feed", listOf("com.facebook.katana"), Color(0xFF1877F2)),
)

/** O que está esperando para ser postado (a janela aparece por cima de qualquer tela). */
data class PedidoPostar(val arquivo: File, val texto: String, val tipo: String)

object Postar {
    var pendente by mutableStateOf<PedidoPostar?>(null)
}

private fun instalado(context: Context, pacote: String): Boolean =
    context.packageManager.getLaunchIntentForPackage(pacote) != null

private fun intentEnvio(context: Context, p: PedidoPostar): Intent {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fotos", p.arquivo)
    return Intent(Intent.ACTION_SEND)
        .setType(p.tipo)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .putExtra(Intent.EXTRA_TEXT, p.texto)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}

private fun enviarPara(context: Context, p: PedidoPostar, pacote: String?) {
    val i = intentEnvio(context, p)
    try {
        if (pacote != null) context.startActivity(i.setPackage(pacote))
        else context.startActivity(Intent.createChooser(i, "Compartilhar"))
    } catch (e: Exception) {
        try { context.startActivity(Intent.createChooser(intentEnvio(context, p), "Compartilhar")) } catch (_: Exception) { }
    }
}

/** Copia para a galeria (pasta Rodaê). Só no Android 10 ou mais novo, que não pede permissão. */
private fun salvarNaGaleria(context: Context, p: PedidoPostar): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
    val video = p.tipo.startsWith("video")
    val valores = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, "rodae-${System.currentTimeMillis()}.${if (video) "mp4" else "png"}")
        put(MediaStore.MediaColumns.MIME_TYPE, p.tipo)
        put(MediaStore.MediaColumns.RELATIVE_PATH, (if (video) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES) + "/Rodae")
    }
    val colecao = if (video) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
    return try {
        val uri = context.contentResolver.insert(colecao, valores) ?: return false
        context.contentResolver.openOutputStream(uri)?.use { out -> p.arquivo.inputStream().use { it.copyTo(out) } }
        true
    } catch (e: Exception) {
        false
    }
}

/** Janela "Postar": botões diretos para as redes instaladas, galeria e outros apps. */
@Composable
fun JanelaPostar() {
    val p = Postar.pendente ?: return
    val context = LocalContext.current
    val redes = remember(p) { REDES.mapNotNull { r -> r.pacotes.firstOrNull { instalado(context, it) }?.let { r to it } } }
    fun fechar() { Postar.pendente = null }
    AlertDialog(
        onDismissRequest = ::fechar,
        title = { Text(if (p.tipo.startsWith("video")) "Postar o vídeo" else "Postar a imagem", style = pixel(20)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                redes.forEach { (r, pacote) ->
                    PixelButton("${r.nome} · ${r.detalhe}", { enviarPara(context, p, pacote); fechar() }, Modifier.fillMaxWidth(), bg = r.cor)
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    PixelButton("Salvar na galeria", {
                        val ok = salvarNaGaleria(context, p)
                        Toast.makeText(context, if (ok) "Salvo na galeria, pasta Rodae" else "Não deu para salvar", Toast.LENGTH_SHORT).show()
                        fechar()
                    }, Modifier.fillMaxWidth(), bg = Yellow)
                }
                PixelButton("Outros apps", { enviarPara(context, p, null); fechar() }, Modifier.fillMaxWidth(), bg = CartaoFundo)
                if (redes.isEmpty()) Text("Instagram, WhatsApp e Facebook aparecem aqui quando estão instalados.", style = body(12, Slate))
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = ::fechar) { Text("Fechar") } },
    )
}
