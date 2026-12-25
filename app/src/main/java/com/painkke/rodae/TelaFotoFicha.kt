package com.painkke.rodae

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * A ficha pela foto do manual ou por um print. A leitura é sempre no próprio celular, mesmo para quem usa a
 * IA: a foto não sai dele.
 */

/** A foto lida: o que achou e os cantos das linhas que responderam, em pontos da foto. */
class FotoLida(val foto: Bitmap, val dados: DadosDaFicha, val marcas: List<List<Pair<Float, Float>>>)

private fun lerFotoDaFicha(foto: Bitmap, ok: (FotoLida) -> Unit, erro: () -> Unit) {
    val leitor = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    leitor.process(InputImage.fromBitmap(foto, 0))
        .addOnSuccessListener { t ->
            val pedacos = t.textBlocks.flatMap { it.lines }.mapNotNull { l ->
                l.cornerPoints?.takeIf { it.size == 4 }?.let { c -> PedacoDaFoto(l.text, c.map { it.x.toFloat() to it.y.toFloat() }) }
            }
            val linhas = juntarLinhas(pedacos)
            val dados = lerFicha(textoDasLinhas(linhas))
            // De ponta a ponta da linha: do primeiro pedaço ao último
            val marcas = dados.linhas.mapNotNull { linhas.getOrNull(it) }.map { l -> listOf(l.first().cantos[0], l.last().cantos[1], l.last().cantos[2], l.first().cantos[3]) }
            ok(FotoLida(foto, dados, marcas))
        }
        .addOnFailureListener { erro() }
        .addOnCompleteListener { leitor.close() }
}

private suspend fun abrirFoto(context: Context, uri: String): Bitmap? =
    withContext(Dispatchers.Default) { try { carregarBitmap(context, Uri.parse(uri), 2200) } catch (e: Exception) { null } }

/**
 * [foto] e [ja] ficam com quem chama, para a pessoa poder voltar e ver a foto de novo. [ja] é o que as fotos
 * de antes já disseram: a nova completa.
 */
@Composable
fun TelaFotoDaFicha(foto: String, mudarFoto: (String) -> Unit, ja: DadosDaFicha, juntar: (DadosDaFicha) -> Unit, voltar: () -> Unit, usar: () -> Unit) {
    val context = LocalContext.current
    // Guardado de um jeito que sobrevive se o celular fechar o app enquanto a câmera está aberta
    var pendente by rememberSaveable { mutableStateOf("") }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok && pendente.isNotEmpty()) mudarFoto(pendente) }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) mudarFoto(uri.toString()) }
    fun tirar() { novaFoto(context).let { pendente = it.toString(); camera.launch(it) } }

    var lida by remember(foto) { mutableStateOf<FotoLida?>(null) }
    var recado by remember(foto) { mutableStateOf<String?>(null) }
    LaunchedEffect(foto) {
        if (foto.isEmpty()) return@LaunchedEffect
        val b = abrirFoto(context, foto)
        if (b == null) { recado = "Não consegui abrir a foto."; return@LaunchedEffect }
        lerFotoDaFicha(b, ok = { lida = it; juntar(it.dados) }, erro = { recado = "Não consegui ler a foto. Tente outra." })
    }

    TelaComFolha(
        alto = {
            Column(Modifier.fillMaxWidth().background(Topo).padding(bottom = if (foto.isEmpty()) 18.dp else 8.dp)) {
                TituloEscuro("Foto da ficha", voltar)
                lida?.let { FotoMarcada(it) }
            }
        },
    ) {
        val achados = ja.achados
        val l = lida
        when {
            foto.isEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Mostre a ficha técnica", style = pixel(24))
                Text("Pode ser a página do manual, de uma revista ou um print da tela. Pegue a tabela inteira, de perto e sem sombra.", style = body(16, Slate))
            }
            recado != null -> Recado(recado!!)
            l == null -> Text("Lendo a foto…", style = pixel(24))
            achados.isEmpty() -> Recado("Não achei a ficha nesta foto. Tire outra mais de perto, com a tabela inteira.")
            else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (achados.size == 6) "Li os 6 dados" else "Li ${achados.size} dos 6 dados", style = pixel(24))
                val faltam = CampoFicha.values().filter { it !in achados }
                if (faltam.isNotEmpty()) Text("Falta ${emLista(faltam.map { it.comArtigo })}. Você pode mandar outra foto, e o app junta as duas.", style = body(16, Slate))
                if (l.dados.achados.isEmpty()) Text("Nesta última não achei nada novo.", style = body(16, Slate))
            }
        }
        if (achados.isNotEmpty() && l != null) PixelButton("Usar estes dados", usar)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val primeira = foto.isEmpty()
            PixelButton(if (primeira) "Tirar foto" else "Outra foto", ::tirar, Modifier.weight(1f), bg = if (primeira) Orange else Areia, icon = IC_CAMERA.takeIf { primeira })
            PixelButton("Da galeria", { galeria.launch("image/*") }, Modifier.weight(1f), bg = Areia)
        }
        Text("A leitura é feita no próprio celular. A foto não vai para lugar nenhum.", style = body(14, Slate))
    }
}

/** A foto inteira, com um contorno laranja em volta do que o app leu. */
@Composable
private fun FotoMarcada(f: FotoLida) {
    val img = remember(f) { f.foto.asImageBitmap() }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 5.dp).background(Color.Black)) {
        // Cabe na largura, sem passar de uma altura que ainda deixe ver o resto da tela
        val alto = minOf(maxWidth * (f.foto.height.toFloat() / f.foto.width), 400.dp)
        Canvas(Modifier.fillMaxWidth().height(alto).semantics { contentDescription = "A foto da ficha, com ${f.marcas.size} linhas marcadas" }) {
            val e = minOf(size.width / f.foto.width, size.height / f.foto.height)
            val x0 = (size.width - f.foto.width * e) / 2
            val y0 = (size.height - f.foto.height * e) / 2
            drawImage(img, dstOffset = IntOffset(x0.toInt(), y0.toInt()), dstSize = IntSize((f.foto.width * e).toInt(), (f.foto.height * e).toInt()))
            val folga = 3.dp.toPx()
            f.marcas.forEach { c ->
                val p = Path()
                c.forEachIndexed { i, (x, y) ->
                    val px = x0 + x * e + if (i == 0 || i == 3) -folga else folga
                    val py = y0 + y * e + if (i < 2) -folga else folga
                    if (i == 0) p.moveTo(px, py) else p.lineTo(px, py)
                }
                p.close()
                drawPath(p, Orange, alpha = 0.16f)
                drawPath(p, Orange, style = Stroke(2.dp.toPx()))
            }
        }
    }
}
