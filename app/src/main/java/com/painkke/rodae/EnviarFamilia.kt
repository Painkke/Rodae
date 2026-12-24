package com.painkke.rodae

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private class PlanoPronto(val imagem: ImageBitmap?, val arquivo: File?)

private fun prepararPlano(context: Context, p: PlanoCompleto): PlanoPronto = try {
    val bmp = CartaoFamilia.imagem(context, p, corMoto(Store(context).loadCorMoto()))
    PlanoPronto(bmp.asImageBitmap(), CartaoFamilia.salvar(context, bmp))
} catch (e: Exception) {
    PlanoPronto(null, null) // sem espaço no celular, por exemplo: vai só o texto
}

/** Mostra a imagem do plano como a família vai receber e manda, com o texto e o link do mapa juntos. */
@Composable
fun JanelaFamilia(p: PlanoCompleto, fechar: () -> Unit) {
    val context = LocalContext.current
    val pronto by produceState<PlanoPronto?>(null, p.id, p.roteiro) { value = withContext(Dispatchers.Default) { prepararPlano(context, p) } }
    val zap = remember { listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { instalado(context, it) } }
    fun mandar(pacote: String?) {
        val arquivo = pronto?.arquivo
        if (arquivo != null) enviarPara(context, PedidoPostar(arquivo, textoParaFamilia(p), "image/png"), pacote) else compartilharTexto(context, textoParaFamilia(p))
        fechar()
    }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text("Mandar para a família", style = pixel(22)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.fillMaxWidth().height(330.dp).background(Color(0xFF2B3B57)), contentAlignment = Alignment.Center) {
                    val img = pronto?.imagem
                    if (img != null) Image(img, "A imagem do plano, com o mapa e as paradas", Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), contentScale = ContentScale.FillWidth)
                    else Text(if (pronto == null) "Desenhando o plano…" else "Não deu para fazer a imagem. Vai só o texto.", style = body(15, Cream))
                }
                Text("Vai junto um texto com os horários e o link do mapa. Dá para escolher uma pessoa ou um grupo.", style = body(14, Slate))
                if (zap != null) PixelButton("Mandar no WhatsApp", { mandar(zap) }, Modifier.fillMaxWidth(), enabled = pronto != null)
                PixelButton("Outro app", { mandar(null) }, Modifier.fillMaxWidth(), bg = if (zap != null) Areia else Orange, enabled = pronto != null)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = fechar) { Text("Fechar") } },
    )
}
