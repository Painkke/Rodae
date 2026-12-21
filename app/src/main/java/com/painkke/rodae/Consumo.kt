package com.painkke.rodae

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import kotlin.math.abs
import java.text.SimpleDateFormat
import java.util.Date

enum class Alvo { BOMBA, PAINEL }

private fun novaFoto(context: Context): Uri {
    val dir = File(context.cacheDir, "fotos").apply { mkdirs() }
    val f = File(dir, "foto_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fotos", f)
}

/** Lê o texto da foto no próprio celular (ML Kit, sem internet). */
private fun lerTexto(context: Context, uri: Uri, ok: (String) -> Unit, erro: (String) -> Unit) {
    try {
        val img = InputImage.fromFilePath(context, uri)
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            .process(img)
            .addOnSuccessListener { ok(it.text) }
            .addOnFailureListener { erro("Não consegui ler a foto. Tente de novo ou digite.") }
    } catch (e: Exception) {
        erro("Não consegui abrir a foto.")
    }
}

/** Formata número para o campo de texto, sem separador de milhar ("3,883"). */
private fun campo(n: Double, casas: Int): String = String.format(java.util.Locale("pt", "BR"), "%.${casas}f", n)

@Composable
fun Resultado(label: String, valor: String, grande: Boolean = false, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = body(12, Color(0xFFC3CADB)))
        Text(valor, style = pixel(if (grande) 40 else 20, Cream))
    }
}

@Composable
fun TelaConsumo(moto: Moto, lista: List<Abastecimento>, salvar: (Abastecimento) -> Unit, alterar: (List<Abastecimento>) -> Unit) {
    val context = LocalContext.current
    var odo by remember { mutableStateOf("") }
    var total by remember { mutableStateOf("") }
    var litros by remember { mutableStateOf("") }
    var preco by remember { mutableStateOf("") }
    var cheio by remember { mutableStateOf(true) }
    var status by remember { mutableStateOf<String?>(null) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var alvo by remember { mutableStateOf(Alvo.BOMBA) }
    var fotoUri by remember { mutableStateOf<Uri?>(null) }
    var lido by remember { mutableStateOf<String?>(null) }
    var apagar by remember { mutableStateOf<Abastecimento?>(null) }
    var verLido by remember { mutableStateOf(false) }

    val ultimoOdo = lista.maxOfOrNull { it.odometro }?.takeIf { it > 0 } ?: moto.kmAtual.toDouble()

    val store = remember { Store(context) }

    fun aplicarBomba(t: Double?, l: Double?, pr: Double?, viaIa: Boolean) {
        t?.let { total = campo(it, 2) }
        l?.let { litros = campo(it, 3) }
        pr?.let { preco = campo(it, 2) }
        status = when {
            t != null && l != null && pr != null && valoresBatem(t, l, pr) == true ->
                "Bomba lida" + (if (viaIa) " pela IA" else "") + " e conferida. Confira os números abaixo."
            t != null && l != null && pr != null -> "Li a bomba, mas os valores não fecham. Confira."
            t == null && l == null && pr == null -> "Não consegui ler a bomba. Tente outra foto ou digite."
            else -> "Li só parte da bomba. Complete o que faltou."
        }
    }

    fun aplicarPainel(km: Int?, viaIa: Boolean) {
        if (km != null) {
            odo = km.toString()
            status = "Painel lido" + (if (viaIa) " pela IA" else "") + ": ${fmtInt(km)} km. Confira."
        } else {
            status = "Não achei o km no painel. Tente mais perto ou digite."
        }
    }

    fun processar(uri: Uri) {
        val qual = alvo
        val chave = store.loadChave()
        if (chave.isNotBlank()) {
            status = "Lendo a foto com a IA…"
            Gemini.ler(
                context, chave, uri,
                if (qual == Alvo.BOMBA) Gemini.PROMPT_BOMBA else Gemini.PROMPT_PAINEL,
                ok = { json ->
                    lido = json.toString()
                    if (qual == Alvo.BOMBA) {
                        aplicarBomba(json.numero("total"), json.numero("litros"), json.numero("preco"), true)
                    } else {
                        // Confere com o último km (ex.: se a IA incluir a casa decimal, corrige).
                        val km = json.numero("km")?.let { lerHodometro(it.toLong().toString(), ultimoOdo.toInt()) }
                        aplicarPainel(km, true)
                    }
                },
                erro = { status = it },
            )
            return
        }
        status = "Lendo a foto…"
        lerTexto(context, uri, ok = { texto ->
            lido = texto.ifBlank { "(nenhum texto encontrado)" }
            if (qual == Alvo.BOMBA) {
                val l = lerBomba(texto)
                aplicarBomba(l.total, l.litros, l.preco, false)
            } else {
                aplicarPainel(lerHodometro(texto, ultimoOdo.toInt()), false)
            }
            if (status?.startsWith("Não") == true || status?.startsWith("Li só") == true) {
                status += " Dica: configure a leitura por IA na tela Moto."
            }
        }, erro = { status = it })
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = fotoUri
        if (ok && u != null) processar(u)
    }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) processar(uri)
    }
    fun tirar(a: Alvo) {
        alvo = a
        val u = novaFoto(context)
        fotoUri = u
        camera.launch(u)
    }
    fun escolher(a: Alvo) {
        alvo = a
        galeria.launch("image/*")
    }

    // Valores digitados/lidos
    val o = parseInt(odo)?.toDouble()
    val t = parseNum(total)
    val p = parseNum(preco)
    val l = parseNum(litros) ?: if (t != null && p != null) t / p else null
    val batem = valoresBatem(t, parseNum(litros), p)

    // Conta do trecho: do último tanque cheio até agora (parciais no meio entram nos litros)
    val base = ultimoCheio(lista)
    val rodados = if (o != null && o > ultimoOdo) o - ultimoOdo else null
    val consumo = if (cheio && base != null && o != null && l != null && o > base.odometro) {
        val litrosTrecho = lista.filter { it.odometro > base.odometro }.sumOf { it.litros } + l
        (o - base.odometro) / litrosTrecho
    } else null

    Titulo("Abastecimento", "Tire as fotos ou digite. O app faz a conta.")

    PixelCard {
        Text("Ler das fotos", style = pixel(19))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PixelButton("Bomba", { tirar(Alvo.BOMBA) }, Modifier.weight(1f), bg = Yellow, icon = ICON_FUEL)
            PixelButton("Painel", { tirar(Alvo.PAINEL) }, Modifier.weight(1f), bg = Yellow, icon = ICON_MOTO)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { escolher(Alvo.BOMBA) }) { Text("Bomba da galeria", style = body(13, DarkOrange)) }
            TextButton(onClick = { escolher(Alvo.PAINEL) }) { Text("Painel da galeria", style = body(13, DarkOrange)) }
        }
        status?.let { Text(it, style = body(13, Slate)) }
        lido?.let { t ->
            TextButton(onClick = { verLido = !verLido }) {
                Text(if (verLido) "Esconder o que o app leu" else "Ver o que o app leu", style = body(12, Slate))
            }
            if (verLido) {
                Text(t.replace("\n", " · "), style = body(12, Slate), modifier = Modifier.background(Cream).padding(8.dp))
            }
        }
    }

    PixelCard {
        Campo("Km no painel", odo, { odo = it; aviso = null }, KeyboardType.Number, "km")
        if (ultimoOdo > 0) Text("Último registro: ${fmtInt(ultimoOdo.toInt())} km", style = body(12, Slate))
        Campo("Valor pago", total, { total = it; aviso = null }, KeyboardType.Decimal, "R$")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Campo("Litros", litros, { litros = it; aviso = null }, KeyboardType.Decimal, "L", Modifier.weight(1f))
            Campo("Preço do litro", preco, { preco = it; aviso = null }, KeyboardType.Decimal, "R$", Modifier.weight(1f))
        }
        if (batem == false) {
            Text("Os valores não batem: litros × preço dá ${reais(parseNum(litros)!! * p!!)}. Confira a leitura.", style = body(13, DarkOrange))
        }
        if (parseNum(litros) == null && l != null) {
            Text("Litros calculados pelo valor e preço: ${fmt(l, 3)} L", style = body(12, Slate))
        }
    }

    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { cheio = !cheio },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = cheio, onCheckedChange = { cheio = it }, colors = CheckboxDefaults.colors(checkedColor = Orange))
        Text("Completei o tanque", style = body(15))
    }

    Column(
        Modifier.fillMaxWidth().background(Navy).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PixelSprite(ICON_FUEL, 2.dp, Yellow)
            Text("SEU CONSUMO", style = pixel(14, Yellow))
        }
        when {
            consumo != null -> Resultado("Quilômetros por litro", "${fmt(consumo, 1)} km/L", grande = true)
            !cheio -> Text("Abastecimento parcial: entra na conta quando você completar o tanque.", style = body(14, Cream))
            base == null -> Text("Primeiro tanque cheio: o consumo aparece no próximo tanque cheio.", style = body(14, Cream))
            else -> Resultado("Quilômetros por litro", "-- km/L", grande = true)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Resultado("Rodados", if (rodados != null) "${fmt(rodados, 0)} km" else "-- km", modifier = Modifier.weight(1f))
            Resultado("Custo por km", if (consumo != null && p != null) reais(p / consumo) else "R$ --", modifier = Modifier.weight(1f))
            Resultado("Autonomia", if (consumo != null) "${fmt(consumo * moto.tanque, 0)} km" else "-- km", modifier = Modifier.weight(1f))
        }
    }

    PixelButton("Salvar abastecimento", {
        when {
            o == null -> aviso = "Informe o km do painel."
            l == null -> aviso = "Informe os litros (ou o valor pago e o preço do litro)."
            lista.any { it.odometro == o && abs(it.litros - l) < 0.001 } ->
                aviso = "Esse abastecimento já está registrado (mesmo km e mesmos litros)."
            o < ultimoOdo -> aviso = "O km está menor que o último registro (${fmtInt(ultimoOdo.toInt())}). Confira."
            else -> {
                salvar(
                    Abastecimento(
                        data = System.currentTimeMillis(), km = 0.0, litros = l, preco = p ?: 0.0,
                        odometro = o, cheio = cheio, valorPago = t ?: 0.0,
                    )
                )
                odo = ""; total = ""; litros = ""; preco = ""; status = null
                aviso = "Abastecimento salvo!"
            }
        }
    })
    aviso?.let { Text(it, style = body(14, DarkOrange)) }

    Text(
        "Dica: para o número mais exato, complete o tanque. Abastecendo por valor, o app soma os parciais e calcula quando você completar.",
        style = body(13, Slate),
    )

    apagar?.let { a ->
        ConfirmarApagar(a, sim = { alterar(lista.filter { it.data != a.data }); apagar = null }, nao = { apagar = null })
    }

    if (lista.isNotEmpty()) {
        val df = remember { SimpleDateFormat("dd/MM", java.util.Locale("pt", "BR")) }
        val porFim = trechos(lista).associateBy { it.fimData }
        Text("Últimos abastecimentos", style = pixel(20))
        lista.takeLast(10).reversed().forEach { a ->
            PixelCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        df.format(Date(a.data)) + if (a.odometro > 0) " · ${fmtInt(a.odometro.toInt())} km" else "",
                        style = body(13, Slate),
                    )
                    Text(
                        porFim[a.data]?.let { "${fmt(it.consumo, 1)} km/L" } ?: if (a.cheio) "tanque cheio" else "parcial",
                        style = pixel(16),
                    )
                }
                Text(
                    "${fmt(a.litros, 3)} L" + if (a.total > 0) " · ${reais(a.total)}" else "",
                    style = body(13),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        alterar(lista.map { if (it.data == a.data) it.copy(cheio = !it.cheio) else it })
                    }) {
                        Text(if (a.cheio) "Marcar como parcial" else "Marcar como cheio", style = body(13, DarkOrange))
                    }
                    TextButton(onClick = { apagar = a }) { Text("Apagar", style = body(13, Slate)) }
                }
            }
        }
    }
}

@Composable
private fun ConfirmarApagar(a: Abastecimento, sim: () -> Unit, nao: () -> Unit) {
    androidx.compose.material3.AlertDialog(
        onDismissRequest = nao,
        title = { Text("Apagar abastecimento?", style = pixel(20)) },
        text = { Text("${fmt(a.litros, 3)} L com ${fmtInt(a.odometro.toInt())} km. Não dá para desfazer.") },
        confirmButton = { TextButton(onClick = sim) { Text("Apagar") } },
        dismissButton = { TextButton(onClick = nao) { Text("Cancelar") } },
    )
}

/** Atalho usado no Painel: caixa de aviso laranja. */
@Composable
fun Aviso(texto: String) {
    Box(Modifier.fillMaxWidth().background(Color(0xFFFFE7D6)).border(3.dp, DarkOrange).padding(12.dp)) {
        Text(texto, style = body(14))
    }
}
