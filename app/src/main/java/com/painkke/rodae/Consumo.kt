package com.painkke.rodae

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import java.time.LocalDate
import java.util.Date

enum class Alvo { BOMBA, PAINEL }

fun novaFoto(context: Context): Uri {
    val dir = File(context.cacheDir, "fotos").apply { mkdirs() }
    val f = File(dir, "foto_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fotos", f)
}

/** Lê o texto da foto no próprio celular (ML Kit, sem internet). */
fun lerTexto(context: Context, uri: Uri, ok: (String) -> Unit, erro: (String) -> Unit) {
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
fun TelaConsumo(
    moto: Moto, lista: List<Abastecimento>, estranhos: List<KmEstranho>, kmInicial: Int, corrigirKms: (Map<Long, Int>) -> Unit, aceitarKm: (Long) -> Unit,
    /** O abastecimento, e se o km dele foi visto numa foto do painel. */
    salvar: (Abastecimento, Boolean) -> Unit, alterar: (List<Abastecimento>) -> Unit,
) {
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
    var corrigindo by remember { mutableStateOf<Abastecimento?>(null) }
    /** Uma foto do painel deu o km deste abastecimento. */
    var kmDaFoto by remember { mutableStateOf(false) }

    // Um km errado já salvo não pode atrapalhar a conta nem impedir o próximo abastecimento
    val bons = lista.filter { a -> estranhos.none { it.data == a.data } }
    val ultimoOdo = bons.maxOfOrNull { it.odometro }?.takeIf { it > 0 } ?: (if (estranhos.isEmpty()) moto.kmAtual else kmInicial).toDouble()
    val ultimoVisto = if (estranhos.isEmpty()) maxOf(ultimoOdo.toInt(), moto.kmAtual) else ultimoOdo.toInt()
    val portao = rememberPortaoDoKm()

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
            kmDaFoto = true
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
                status += " Dica: a leitura por IA acerta mais. Ligue em Mais, Ajustes."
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

    // Com algum campo preenchido, o quadro mostra a conta deste abastecimento. Vazio, mostra o que já foi salvo.
    val hoje = LocalDate.now().toEpochDay()
    val preenchendo = listOf(odo, total, litros, preco).any { it.isNotBlank() }
    val dias = store.diasSemKm()
    val pulou = o != null && pulouDemais(o.toInt(), ultimoVisto, dias)
    val novo = if (o != null && l != null && o >= ultimoOdo && !pulou) Abastecimento(Long.MAX_VALUE, 0.0, l, p ?: 0.0, o, cheio, t ?: 0.0) else null
    val quadro = if (preenchendo) novo?.let { quadroDoNovo(bons, it, moto.tanque) } else quadroSalvo(bons, moto.tanque, hoje)
    val custoDoLitro = if (preenchendo) p ?: if (t != null && l != null) t / l else null else ultimoPreco(bons)

    Titulo("Abastecimento", "Tire as fotos ou digite. O app faz a conta.")

    CartaoKmEstranho(estranhos, corrigirKms, aceitarKm) { e -> corrigindo = lista.firstOrNull { it.data == e.data } }

    PixelCard {
        Text("Ler das fotos", style = pixel(19))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PixelButton("Bomba", { tirar(Alvo.BOMBA) }, Modifier.weight(1f), bg = Areia, icon = IC_BOMBA)
            PixelButton("Painel", { tirar(Alvo.PAINEL) }, Modifier.weight(1f), bg = Areia, icon = IC_MOTO)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { escolher(Alvo.BOMBA) }) { Text("Bomba da galeria", style = body(15, DarkOrange)) }
            TextButton(onClick = { escolher(Alvo.PAINEL) }) { Text("Painel da galeria", style = body(15, DarkOrange)) }
        }
        status?.let { Text(it, style = body(13, Slate)) }
        lido?.let { t ->
            TextButton(onClick = { verLido = !verLido }) {
                Text(if (verLido) "Esconder o que o app leu" else "Ver o que o app leu", style = body(12, Slate))
            }
            if (verLido) {
                Text(t.replace("\n", " · "), style = body(12, Slate), modifier = Modifier.background(Fundo).padding(8.dp))
            }
        }
    }

    PixelCard {
        Campo("Km no painel", odo, { odo = it; aviso = null }, KeyboardType.Number, "km")
        // Mostra como o app entendeu o número, antes de salvar
        when {
            o != null && pulou -> Text("Entendi ${fmtInt(o.toInt())} km. São ${fmtInt(o.toInt() - ultimoVisto)} km a mais: confira.", style = body(14, DarkOrange, androidx.compose.ui.text.font.FontWeight.SemiBold))
            o != null && ultimoOdo > 0 && o >= ultimoOdo -> Text("${fmtInt(o.toInt())} km. Rodou ${fmtInt((o - ultimoOdo).toInt())} km desde o último registro.", style = body(13, Slate))
            ultimoOdo > 0 -> Text("Último registro: ${fmtInt(ultimoOdo.toInt())} km", style = body(12, Slate))
        }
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
        Modifier.fillMaxWidth().background(CartaoEscuro, FormaPixel).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Icone(IC_BOMBA, Yellow, 28.dp)
            Text("Seu consumo", style = pixel(20, Yellow))
        }
        when {
            quadro != null -> {
                Resultado(quadro.titulo, quadro.texto, grande = true)
                Text(quadro.explica, style = body(14, Color(0xFFC9D4E2)))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (custoDoLitro != null) Resultado("Custo por km", quadro.custo(custoDoLitro), modifier = Modifier.weight(1f))
                    Resultado("Roda com um tanque", "${if (quadro.exato) "" else "uns "}${fmt(quadro.autonomia(moto.tanque), 0)} km", modifier = Modifier.weight(1f))
                }
            }
            !preenchendo -> Text(oQueFalta(bons, hoje), style = body(15, Cream))
            !cheio -> Text("Abastecimento parcial: entra na conta quando você completar o tanque.", style = body(15, Cream))
            novo == null -> Text("Preencha o km do painel e os litros para ver a conta.", style = body(15, Cream))
            else -> Text("Primeiro tanque cheio: a média aparece no próximo tanque cheio.", style = body(15, Cream))
        }
    }

    PixelButton("Salvar abastecimento", {
        when {
            o == null -> aviso = "Informe o km do painel."
            l == null -> aviso = "Informe os litros (ou o valor pago e o preço do litro)."
            lista.any { it.odometro == o && abs(it.litros - l) < 0.001 } ->
                aviso = "Esse abastecimento já está registrado (mesmo km e mesmos litros)."
            o < ultimoOdo -> aviso = "O km está menor que o último registro (${fmtInt(ultimoOdo.toInt())}). Confira."
            else -> portao.passar(o.toInt(), ultimoVisto, dias) { certo ->
                salvar(
                    Abastecimento(
                        data = System.currentTimeMillis(), km = 0.0, litros = l, preco = p ?: 0.0,
                        odometro = certo.toDouble(), cheio = cheio, valorPago = t ?: 0.0,
                    ),
                    kmDaFoto,
                )
                kmDaFoto = false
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

    corrigindo?.let { a ->
        JanelaCorrigirKm(a, lista, estranhos, { corrigindo = null }) { km -> corrigirKms(mapOf(a.data to km)); corrigindo = null }
    }

    if (lista.isNotEmpty()) {
        val df = remember { SimpleDateFormat("dd/MM", java.util.Locale("pt", "BR")) }
        val porFim = trechos(bons).associateBy { it.fimData }
        Text("Últimos abastecimentos", style = pixel(20))
        lista.takeLast(10).reversed().forEach { a ->
            PixelCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        df.format(Date(a.data)) + if (a.odometro > 0) " · ${fmtInt(a.odometro.toInt())} km" else "",
                        style = body(13, Slate),
                    )
                    Text(
                        if (estranhos.any { it.data == a.data }) "confira o km" else porFim[a.data]?.let { "${fmt(it.consumo, 1)} km/L" } ?: if (a.cheio) "tanque cheio" else "parcial",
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
                    if (a.odometro > 0) TextButton(onClick = { corrigindo = a }) { Text("Corrigir km", style = body(13, DarkOrange)) }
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
