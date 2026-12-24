package com.painkke.rodae

import android.app.Activity
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.concurrent.thread

/** Cores da carenagem: (principal, sombra). O desenho usa 'o' e 'O' para a carenagem. */
data class CorMoto(val id: String, val nome: String, val principal: Long, val sombra: Long)

val CORES_MOTO = listOf(
    CorMoto("laranja", "Laranja", 0xFFF2722B, 0xFFC9521A),
    CorMoto("azul", "Azul", 0xFF2A4BA8, 0xFF1C327A),
    CorMoto("vermelha", "Vermelha", 0xFFD63A2F, 0xFF9E2A22),
    CorMoto("preta", "Preta", 0xFF3A3F4B, 0xFF22262F),
    CorMoto("branca", "Branca", 0xFFF2F2F2, 0xFFC9CED8),
    CorMoto("prata", "Prata", 0xFFB8BEC8, 0xFF8A93A6),
    CorMoto("amarela", "Amarela", 0xFFFFC94A, 0xFFC99A20),
    CorMoto("verde", "Verde", 0xFF2E9E6A, 0xFF1E7A50),
    CorMoto("roxa", "Roxa", 0xFF7A2E8E, 0xFF56206A),
)

fun corMoto(id: String): CorMoto = CORES_MOTO.firstOrNull { it.id == id } ?: CORES_MOTO.first()

/** A moto do app, pintada na cor escolhida, cabendo em [largura]. */
@Composable
fun MotoSprite(cor: CorMoto, largura: Dp) {
    MotoImagem(cor, largura)
}

/** Cartão da tela Moto: escolher a cor da moto do desenho. */
@Composable
fun CartaoCorMoto(cor: CorMoto, mudar: (CorMoto) -> Unit) {
    PixelCard {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.background(Areia, FormaPixel).padding(vertical = 14.dp, horizontal = 24.dp)) {
                MotoSprite(cor, 190.dp)
            }
        }
        val ctxTipo = LocalContext.current
        Text("Tipo: ${EstiloMoto.tipo.nome}", style = pixel(16))
        Text(EstiloMoto.tipo.exemplos, style = body(12, Slate))
        TipoMoto.values().toList().chunked(3).forEach { linha ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                linha.forEach { t ->
                    val on = t == EstiloMoto.tipo
                    androidx.compose.foundation.layout.Column(
                        Modifier
                            .weight(1f)
                            .clip(FormaPixel)
                            .background(if (on) Orange else Areia)
                            .clickable(role = Role.RadioButton, onClickLabel = t.nome) {
                                EstiloMoto.tipo = t
                                Store(ctxTipo).salvarTexto("tipoMoto", t.id)
                            }
                            .padding(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        MotoImagem(cor, 80.dp, t)
                        Text(t.nome, style = body(14, if (on) Navy else Tinta, FontWeight.SemiBold))
                    }
                }
            }
        }
        Text("Cor da sua moto: ${cor.nome}", style = pixel(16))
        CORES_MOTO.chunked(5).forEach { linha ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                linha.forEach { c ->
                    val on = c.id == cor.id
                    Box(
                        Modifier
                            .size(44.dp)
                            .clickable(role = Role.RadioButton, onClickLabel = c.nome) { mudar(c) }
                            .border(if (on) 4.dp else 2.dp, if (on) DarkOrange else Borda)
                            .padding(if (on) 6.dp else 4.dp)
                            .background(Color(c.principal))
                            .semantics { contentDescription = c.nome + if (on) ", escolhida" else "" },
                    )
                }
            }
        }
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
        }, bg = Areia)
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
