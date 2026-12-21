package com.painkke.rodae

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Uma anotação do diário: o que aconteceu, onde e quando (com foto, se quiser). */
data class Nota(val id: String, val quando: Long, val lat: Double?, val lon: Double?, val texto: String, val foto: String? = null) {
    val ponto: Ponto? get() = if (lat != null && lon != null) Ponto(lat, lon) else null
}

/** Notas feitas durante uma viagem (pelo horário). Dá uma folga de 10 min no fim. */
fun notasDaViagem(v: Viagem, notas: List<Nota>): List<Nota> =
    notas.filter { it.quando >= v.inicio && it.quando <= v.fim + 10 * 60_000 }.sortedBy { it.quando }

fun Store.loadNotas(): List<Nota> {
    val raw = prefsTexto("diario") ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Nota(
                o.getString("id"), o.getLong("quando"),
                if (o.has("lat")) o.getDouble("lat") else null,
                if (o.has("lon")) o.getDouble("lon") else null,
                o.optString("texto"), o.optString("foto").ifBlank { null },
            )
        }
    } catch (e: Exception) {
        emptyList()
    }
}

fun Store.saveNotas(lista: List<Nota>) {
    val arr = JSONArray()
    lista.forEach { n ->
        val o = JSONObject().put("id", n.id).put("quando", n.quando).put("texto", n.texto)
        n.lat?.let { o.put("lat", it) }
        n.lon?.let { o.put("lon", it) }
        n.foto?.let { o.put("foto", it) }
        arr.put(o)
    }
    salvarTexto("diario", arr.toString())
}

/** Guarda uma cópia menor da foto dentro do app (a original pode sumir do cache). */
private fun guardarFotoDaNota(context: Context, uri: Uri, id: String): String? {
    val bmp = carregarBitmap(context, uri, 1600) ?: return null
    val dir = File(context.filesDir, "diario").apply { mkdirs() }
    val f = File(dir, "$id.jpg")
    f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
    return f.absolutePath
}

private fun miniatura(caminho: String, lado: Int): Bitmap? = try {
    val op = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(caminho, op)
    var escala = 1
    while (op.outWidth / (escala * 2) >= lado && op.outHeight / (escala * 2) >= lado) escala *= 2
    BitmapFactory.decodeFile(caminho, BitmapFactory.Options().apply { inSampleSize = escala })
} catch (e: Exception) {
    null
}

private val FORMATO_NOTA = SimpleDateFormat("dd/MM 'às' HH:mm", Locale("pt", "BR"))

/**
 * Botão "Anotar aqui": abre a janela para escrever e anexar foto. A posição é pega na hora de salvar.
 */
@Composable
fun BotaoAnotar(store: Store, texto: String = "Anotar no diário", aoSalvar: (Nota) -> Unit = {}) {
    var aberto by remember { mutableStateOf(false) }
    PixelButton(texto, { aberto = true }, bg = Yellow, icon = ICON_PIN)
    if (aberto) JanelaNota(store, fechar = { aberto = false }, aoSalvar = aoSalvar)
}

@Composable
private fun JanelaNota(store: Store, fechar: () -> Unit, aoSalvar: (Nota) -> Unit) {
    val context = LocalContext.current
    var texto by remember { mutableStateOf("") }
    var foto by remember { mutableStateOf<Uri?>(null) }
    var pendente by remember { mutableStateOf<Uri?>(null) }
    var salvando by remember { mutableStateOf(false) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) foto = pendente }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) foto = uri }

    fun salvar() {
        salvando = true
        localizacaoAtual(context) { loc ->
            val id = "n" + System.currentTimeMillis()
            val caminho = foto?.let { guardarFotoDaNota(context, it, id) }
            val n = Nota(id, System.currentTimeMillis(), loc?.latitude, loc?.longitude, texto.trim(), caminho)
            store.saveNotas(store.loadNotas() + n)
            salvando = false
            aoSalvar(n)
            fechar()
        }
    }

    AlertDialog(
        onDismissRequest = { if (!salvando) fechar() },
        title = { Text("Diário de viagem", style = pixel(20)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    texto, { texto = it },
                    label = { Text("O que rolou aqui?") },
                    placeholder = { Text("Ex.: parada pro açaí, estrada boa até aqui") },
                    minLines = 3, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { val u = novaFoto(context); pendente = u; camera.launch(u) }) { Text("Tirar foto") }
                    TextButton(onClick = { galeria.launch("image/*") }) { Text("Da galeria") }
                }
                if (foto != null) Text("Foto anexada ✓", style = body(13, Green))
                Text("O lugar é marcado pelo GPS na hora de salvar.", style = body(12, Slate))
            }
        },
        confirmButton = {
            TextButton(onClick = ::salvar, enabled = !salvando && (texto.isNotBlank() || foto != null)) {
                Text(if (salvando) "Salvando…" else "Salvar")
            }
        },
        dismissButton = { TextButton(onClick = fechar, enabled = !salvando) { Text("Cancelar") } },
    )
}

/** Cartão de uma nota, com miniatura da foto. */
@Composable
fun CartaoNota(n: Nota, apagar: (() -> Unit)? = null) {
    val context = LocalContext.current
    var verFoto by remember { mutableStateOf(false) }
    val mini = remember(n.foto) { n.foto?.let { miniatura(it, 200) } }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        if (mini != null) {
            Image(
                mini.asImageBitmap(), "Foto da nota",
                Modifier.size(72.dp).clickable { verFoto = true },
                contentScale = ContentScale.Crop,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(FORMATO_NOTA.format(Date(n.quando)), style = body(12, Slate))
            if (n.texto.isNotBlank()) Text(n.texto, style = body(15))
            Row {
                n.ponto?.let { p -> TextButton(onClick = { abrirNoMapa(context, p, n.texto.take(40)) }) { Text("Ver lugar", style = body(13, DarkOrange)) } }
                if (apagar != null) TextButton(onClick = apagar) { Text("Apagar", style = body(13, Slate)) }
            }
        }
    }
    if (verFoto && n.foto != null) {
        val grande = remember(n.foto) { miniatura(n.foto, 1200) }
        AlertDialog(
            onDismissRequest = { verFoto = false },
            confirmButton = { TextButton(onClick = { verFoto = false }) { Text("Fechar") } },
            text = { grande?.let { Image(it.asImageBitmap(), "Foto", Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) } },
        )
    }
}

/** Marcadores amarelos das notas, para pôr no mapa. */
fun marcadoresDasNotas(notas: List<Nota>): List<Marcador> =
    notas.mapNotNull { n -> n.ponto?.let { Marcador(it, n.texto.ifBlank { "Foto" }.take(60), FORMATO_NOTA.format(Date(n.quando)), 0xFFFFC94A.toInt(), 14) } }

/** Tela "Diário de viagem": todas as notas, no mapa e em lista. */
@Composable
fun TelaDiario(store: Store, voltar: () -> Unit) {
    var notas by remember { mutableStateOf(store.loadNotas()) }
    var confirmar by remember { mutableStateOf<Nota?>(null) }
    TextButton(onClick = voltar) { Text("‹ Voltar", style = body(14, DarkOrange)) }
    Titulo("Diário de viagem", "${notas.size} nota(s). Anote paradas, paisagens e perrengues: ficam presos no mapa.")
    BotaoAnotar(store, "Anotar aqui agora") { notas = store.loadNotas() }
    val marcadores = marcadoresDasNotas(notas)
    if (marcadores.isNotEmpty()) {
        MapaOsm(Modifier.fillMaxWidth().height(260.dp), null, marcadores, emptyList(), enquadrar = "diario${notas.size}")
    }
    notas.sortedByDescending { it.quando }.forEach { n ->
        PixelCard { CartaoNota(n, apagar = { confirmar = n }) }
    }
    if (notas.isEmpty()) Text("Dica: durante a gravação de uma viagem também tem o botão \"Anotar no diário\".", style = body(13, Slate))

    confirmar?.let { n ->
        AlertDialog(
            onDismissRequest = { confirmar = null },
            title = { Text("Apagar nota?", style = pixel(20)) },
            text = { Text("Não dá para desfazer.") },
            confirmButton = {
                TextButton(onClick = {
                    n.foto?.let { File(it).delete() }
                    notas = notas.filter { it.id != n.id }
                    store.saveNotas(notas)
                    confirmar = null
                }) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { confirmar = null }) { Text("Cancelar") } },
        )
    }
}
