package com.painkke.rodae

import android.app.Activity
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/** A moto da pessoa (se ela fez a pixel art) ou o desenho padrão, cabendo em [largura]. */
@Composable
fun MotoSprite(sprite: SpriteMoto?, largura: Dp) {
    val r = sprite?.rows ?: MOTO
    val extra = remember(sprite) { sprite?.cores?.mapValues { (_, v) -> Color(0xFF000000.toInt() or v) } ?: emptyMap() }
    Box(Modifier.semantics { contentDescription = "Sua moto em pixel art" }) {
        PixelSprite(r, largura / r.maxOf { it.length }, extra = extra)
    }
}

/** Cartão da tela Moto: foto da moto vira pixel art. */
@Composable
fun CartaoMotoPixel(sprite: SpriteMoto?, mudar: (SpriteMoto?) -> Unit) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var status by remember { mutableStateOf<String?>(null) }
    var fotoUri by remember { mutableStateOf<Uri?>(null) }
    val main = remember { Handler(Looper.getMainLooper()) }

    fun mostrar(sprite: SpriteMoto?, aviso: String) {
        if (sprite != null) {
            mudar(sprite)
            status = aviso
        } else {
            status = "Não consegui desenhar com essa foto. Tente outra."
        }
    }

    /** Desenho feito no próprio celular a partir da foto (recortando pela caixa, se houver). */
    fun montar(uri: Uri, caixa: List<Int>?, aviso: String?) {
        status = "Desenhando sua moto…"
        thread {
            val sprite = try { motoDaFoto(context, uri, caixa) } catch (e: Exception) { null }
            main.post { mostrar(sprite, aviso ?: "Pronto! Se não gostou, tente outra foto: de lado, com a moto inteira e fundo liso.") }
        }
    }

    /** Sem a IA de desenho: acha a moto na foto e desenha aqui. */
    fun recortarEMontar(uri: Uri, chave: String, motivo: String?) {
        status = "Procurando a moto na foto…"
        Gemini.ler(context, chave, uri, Gemini.PROMPT_MOTO,
            ok = { json ->
                val caixa = json.optJSONArray("box_2d")?.let { a -> (0 until a.length()).map { a.optInt(it) } }
                montar(uri, caixa, motivo ?: if (caixa == null) "A IA não achou a moto; usei o centro da foto." else null)
            },
            erro = { msg -> montar(uri, null, "$msg Usei o centro da foto.") },
        )
    }

    fun processar(uri: Uri) {
        val chave = store.loadChave()
        if (chave.isBlank()) {
            montar(uri, null, "Pronto! Com a chave da IA (mais abaixo) o desenho fica bem melhor.")
            return
        }
        status = "A IA está redesenhando sua moto em pixel art… (leva uns 20 segundos)"
        Gemini.desenhar(context, chave, uri,
            ok = { bmp ->
                thread {
                    val sprite = try { motoDoDesenho(bmp) } catch (e: Exception) { null }
                    main.post {
                        if (sprite != null) mostrar(sprite, "Pronto! Desenhada pela IA. Não gostou? É só tentar de novo, cada vez sai diferente.")
                        else recortarEMontar(uri, chave, null)
                    }
                }
            },
            erro = { msg ->
                recortarEMontar(uri, chave, "A IA de desenho não respondeu ($msg), então desenhei aqui mesmo.")
            },
        )
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = fotoUri
        if (ok && u != null) processar(u)
    }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) processar(uri)
    }

    PixelCard {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.background(Cream).border(2.dp, Navy).padding(vertical = 16.dp, horizontal = 24.dp)) {
                MotoSprite(sprite, 150.dp)
            }
        }
        PixelButton("Tirar foto da minha moto", {
            val u = novaFoto(context)
            fotoUri = u
            camera.launch(u)
        }, bg = Yellow, icon = ICON_MOTO)
        TextButton(onClick = { galeria.launch("image/*") }) { Text("Escolher foto da galeria", style = body(14, DarkOrange)) }
        if (sprite != null) {
            TextButton(onClick = { mudar(null); status = null }) { Text("Voltar ao desenho padrão", style = body(13, Slate)) }
        }
        Text(status ?: "Foto de lado, com a moto inteira e fundo liso dá o melhor resultado.", style = body(12, Slate))
    }
}

/** Cartão de backup: salvar tudo num arquivo e restaurar depois. */
@Composable
fun CartaoBackup() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var status by remember { mutableStateOf<String?>(null) }
    var confirmar by remember { mutableStateOf<Uri?>(null) }

    val salvar = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        status = try {
            context.contentResolver.openOutputStream(uri)?.use { it.write(store.exportar().toByteArray()) }
            "Backup salvo! Guarde o arquivo no Drive ou mande para você no WhatsApp."
        } catch (e: Exception) {
            "Não consegui salvar o backup."
        }
    }
    val abrir = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) confirmar = uri
    }

    PixelCard {
        Text("Backup", style = pixel(19))
        Text(
            "Salve tudo (moto, abastecimentos, revisões, conquistas) num arquivo. Se trocar de celular ou reinstalar, é só restaurar. A chave da IA não vai junto.",
            style = body(13, Slate),
        )
        PixelButton("Salvar backup", {
            val dia = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            salvar.launch("rodae-backup-$dia.json")
        }, bg = Color.White)
        TextButton(onClick = { abrir.launch(arrayOf("application/json", "application/octet-stream", "text/plain", "*/*")) }) {
            Text("Restaurar de um backup", style = body(14, DarkOrange))
        }
        status?.let { Text(it, style = body(13, Green)) }
    }

    confirmar?.let { uri ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmar = null },
            title = { Text("Restaurar backup?", style = pixel(20)) },
            text = { Text("Os dados atuais do app serão trocados pelos do arquivo. Não dá para desfazer.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmar = null
                    val texto = try {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                    } catch (e: Exception) {
                        null
                    }
                    if (texto != null && store.importar(texto)) {
                        (context as? Activity)?.recreate()
                    } else {
                        status = "Esse arquivo não é um backup do Rodaê."
                    }
                }) { Text("Restaurar") }
            },
            dismissButton = { TextButton(onClick = { confirmar = null }) { Text("Cancelar") } },
        )
    }
}
