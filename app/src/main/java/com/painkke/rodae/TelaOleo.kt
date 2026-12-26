package com.painkke.rodae

import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/*
 * O óleo com dois prazos na tela: a barra com as duas marcas, os botões do nível e a escolha dos prazos.
 * As regras estão em Nivel.kt.
 */

/** Anota a olhada e avisa na tela. */
fun anotarNivel(context: android.content.Context, d: DadosDaRevisao, i: ItemRevisao, completou: Boolean) {
    d.trocarItem(i.comNivel(d.km, completou, System.currentTimeMillis()))
    Toast.makeText(context, "${if (completou) "Completou o óleo" else "Óleo no nível"}, com ${fmtInt(d.km)} km", Toast.LENGTH_SHORT).show()
}

@Composable
fun BotoesDoNivel(i: ItemRevisao, d: DadosDaRevisao) {
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        PixelButton("Está no nível", { anotarNivel(context, d, i, false) }, Modifier.weight(1f))
        PixelButton("Completei", { anotarNivel(context, d, i, true) }, Modifier.weight(1f))
    }
}

@Composable
fun EtiquetaDoNivel(i: ItemRevisao, d: DadosDaRevisao) = when (d.estado(i)) {
    Estado.AGORA -> Etiqueta(if (i.faltaKm(d.km) == 0) "chegou no limite" else "passou do limite", VermelhoLimite, Color.White)
    Estado.OLHAR -> Etiqueta("${fmtInt(d.km - i.ultima)} km", Yellow, Navy)
    Estado.PERTO -> Etiqueta("perto do limite", Yellow, Navy)
    else -> Etiqueta("em dia", VerdeCerto, Color.White)
}

/** O alto da ficha do óleo: como está, a barra, o que fazer e o aviso de quem completa demais. */
@Composable
fun ComoEstaOOleo(i: ItemRevisao, d: DadosDaRevisao) {
    val e = d.estado(i)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(i.tituloDoNivel(d.km, d.hoje), style = pixel(24), modifier = Modifier.weight(1f))
            EtiquetaDoNivel(i, d)
        }
        if (i.mandaOTempo(d.km, d.hoje)) Caminho(d.andamento(i)) else CaminhoDoNivel(i, d)
        Text(i.fraseDoNivel(d.km, d.hoje), style = body(15, Slate))
        i.fraseDaOlhada(d.hoje)?.let { frase ->
            Text(frase, style = body(15, if (e == Estado.OK) Green else Slate, FontWeight.SemiBold))
            // Tocou no botão errado: dá para tirar no mesmo dia
            if (diaDe(i.olhadas.last().data) == d.hoje) {
                Text(
                    "Anotei errado, apagar", style = body(15, DarkOrange, FontWeight.SemiBold),
                    modifier = Modifier.clickable(role = Role.Button) { d.trocarItem(i.copy(niveis = i.olhadas.dropLast(1))) }.padding(vertical = 8.dp),
                )
            }
        } ?: Text(i.fraseDaUltima(d.hoje), style = body(15, Slate))
        val vezes = i.vezesQueCompletou
        if (vezes >= COMPLETOU_DEMAIS) Recado("Você completou $vezes vezes desde a última troca. A moto está baixando óleo: veja se tem vazamento embaixo e peça para o mecânico olhar.")
    }
}

/** A barra até a troca, com uma marca em cada prazo. Azul até a hora de olhar, amarelo depois, vermelho no limite. */
@Composable
fun CaminhoDoNivel(i: ItemRevisao, d: DadosDaRevisao) {
    val rodou = (d.km - i.ultima).coerceAtLeast(0)
    val meio = i.olhar.toFloat() / i.intervalo
    val ate = (rodou.toFloat() / i.intervalo).coerceIn(0f, 1f)
    val vazio = if (Tema.escuro) Color(0xFF33425A) else Color(0xFFDDD2B8)
    val azul = AzulRodado
    val marca = Tinta
    val passou = rodou >= i.intervalo
    val cor = body(14, Slate)
    Column(Modifier.padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Canvas(Modifier.fillMaxWidth().height(22.dp).semantics { contentDescription = "Rodou ${fmtInt(rodou)} km. Olhar o nível aos ${fmtInt(i.olhar)}, trocar aos ${fmtInt(i.intervalo)}." }) {
            val p = 2.dp.toPx().toInt().coerceAtLeast(1).toFloat()
            fun x(f: Float) = (size.width * f / p).toInt() * p
            val y = 5.dp.toPx()
            val alto = size.height - 2 * y
            drawRect(vazio, Offset(0f, y), Size(size.width, alto))
            drawRect(azul, Offset(0f, y), Size(x(minOf(ate, meio)), alto))
            if (ate > meio) drawRect(if (passou) VermelhoLimite else Yellow, Offset(x(meio), y), Size((if (passou) size.width else x(ate)) - x(meio), alto))
            drawRect(marca, Offset(x(meio) - p, 0f), Size(2 * p, size.height))
            drawRect(VermelhoLimite, Offset(size.width - 2 * p, 0f), Size(2 * p, size.height))
        }
        // O nome fica embaixo da marca quando cabe; senão, um de cada lado
        val cabe = meio in 0.3f..0.6f && LocalDensity.current.fontScale <= 1.1f && !Tema.grande
        if (cabe) {
            Box(Modifier.fillMaxWidth()) {
                Text("olhar: ${fmtInt(i.olhar)} km", style = cor, maxLines = 1, modifier = Modifier.align(BiasAlignment(meio * 2 - 1, 0f)))
                Text("trocar: ${fmtInt(i.intervalo)}", style = cor, maxLines = 1, modifier = Modifier.align(Alignment.CenterEnd))
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("olhar: ${fmtInt(i.olhar)} km", style = cor, modifier = Modifier.weight(1f))
                Text("trocar: ${fmtInt(i.intervalo)} km", style = cor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            }
        }
    }
}

/** Como estava o óleo? Com [trocou], também dá para registrar a troca (é o que a garagem usa). */
@Composable
fun JanelaDoNivel(fechar: () -> Unit, trocou: (() -> Unit)? = null, olhou: (Boolean) -> Unit) {
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(if (trocou != null) "O que você fez?" else "Como estava o nível?", style = pixel(22)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PixelButton(if (trocou != null) "Olhei, está no nível" else "Está no nível", { olhou(false); fechar() }, Modifier.fillMaxWidth())
                PixelButton("Completei", { olhou(true); fechar() }, Modifier.fillMaxWidth())
                if (trocou != null) PixelButton("Troquei o óleo", { trocou(); fechar() }, Modifier.fillMaxWidth(), bg = Areia)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

// ---------- Escolher os prazos ----------

@Composable
fun TelaPrazoDoOleo(d: DadosDaRevisao) {
    val i = d.itens.firstOrNull { it.id == "oleo" } ?: return
    var p by remember { mutableStateOf(i.prazosDoOleo()) }
    var meses by remember { mutableStateOf(diasEmMeses(i.dias)) }
    var nota by remember { mutableStateOf(i.nota) }
    var origem by remember { mutableStateOf(if (i.origem == Origem.SUGESTAO) Origem.MEU else i.origem) }
    TelaComFolha(
        alto = { AltoEscuro("Prazo do óleo", "Cada moto e cada uso pede um. Confira no manual da sua.") },
        rodape = {
            PixelButton("Salvar", {
                d.trocarItem(i.copy(intervalo = p.trocar, olhar = if (p.olhar < p.trocar) p.olhar else 0, dias = mesesEmDias(meses), nota = nota.trim(), origem = origem))
                Oficina.voltar()
            })
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Escolha("Olhar o nível a cada", "Aviso amarelo. Olha, completa se precisar e segue.", "${fmtInt(p.olhar)} km", p.olhar, "km", { p = p.comOlhar(menosQuinhentos(p.olhar)) }, { p = p.comOlhar(maisQuinhentos(p.olhar)) }) { p = p.comOlhar(it) }
            Escolha("Trocar no máximo com", "Aviso vermelho. Hora de óleo novo.", "${fmtInt(p.trocar)} km", p.trocar, "km", { p = p.comTrocar(menosQuinhentos(p.trocar)) }, { p = p.comTrocar(maisQuinhentos(p.trocar)) }) { p = p.comTrocar(it) }
            Escolha("Ou depois de", "De 1 em 1 mês. Vale o que chegar primeiro.", if (meses == 0) "não contar" else plural(meses.toLong(), "mês", "meses"), meses, "meses", { meses = (meses - 1).coerceAtLeast(0) }, { meses = (meses + 1).coerceAtMost(60) }) { meses = it.coerceIn(0, 60) }
        }
        Text(
            if (p.olhar == p.trocar) "Os dois estão iguais: o app avisa só da troca, aos ${fmtInt(p.trocar)}\u00A0km." else "Prefere trocar direto, sem completar? Deixe os dois primeiros iguais.",
            style = body(15, Slate),
        )
        peca("oleo").anotar?.let { Campo("$it (opcional)", nota, { nota = it }, KeyboardType.Text) }
        EscolherOrigem(origem) { origem = it }
        BotaoCurto("Voltar para a sugestão do app", {
            d.trocarItem(i.copy(intervalo = d.moto.intervaloOleo, olhar = 0, dias = peca("oleo").dias, origem = Origem.SUGESTAO)); Oficina.voltar()
        }, fundo = Areia)
    }
}

@Composable
private fun Sinal(sinal: String, oque: String, tocar: () -> Unit) {
    Box(
        Modifier.width(60.dp).clip(FormaPixel).background(Areia).clickable(role = Role.Button, onClick = tocar).heightIn(min = 54.dp).clearAndSetSemantics { contentDescription = oque },
        contentAlignment = Alignment.Center,
    ) { Text(sinal, style = pixel(34)) }
}

/** Um número com − e +. Tocar nele abre para digitar. */
@Composable
private fun Escolha(titulo: String, texto: String, valor: String, numero: Int, unidade: String, menos: () -> Unit, mais: () -> Unit, digitou: (Int) -> Unit) {
    var digitando by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().background(CartaoFundo, FormaPixel).padding(14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(titulo, style = body(17, Tinta, FontWeight.Bold))
        Text(texto, style = body(14, Slate))
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Sinal("−", "Diminuir: ${titulo.lowercase()}", menos)
            Box(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Digitar o número") { digitando = true }.heightIn(min = 48.dp), contentAlignment = Alignment.Center) { Text(valor, style = pixel(28), textAlign = TextAlign.Center) }
            Sinal("+", "Aumentar: ${titulo.lowercase()}", mais)
        }
    }
    if (digitando) {
        var txt by remember { mutableStateOf(if (numero > 0) numero.toString() else "") }
        AlertDialog(
            onDismissRequest = { digitando = false },
            title = { Text(titulo, style = pixel(22)) },
            text = { Campo(titulo, txt, { txt = it }, KeyboardType.Number, unidade) },
            confirmButton = { TextButton(onClick = { parseInt(txt)?.takeIf { it >= 0 }?.let(digitou); digitando = false }) { Text("Pronto") } },
            dismissButton = { TextButton(onClick = { digitando = false }) { Text("Cancelar") } },
        )
    }
}
