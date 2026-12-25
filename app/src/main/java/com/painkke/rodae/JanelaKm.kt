package com.painkke.rodae

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

private class PedidoDeKm(val km: Int, val ultimo: Int, val dias: Long, val ok: (Int) -> Unit)

/** Todo km digitado ou lido passa por aqui: o que combina entra direto, o que pula demais pergunta antes. */
class PortaoDoKm {
    private var pedido by mutableStateOf<PedidoDeKm?>(null)

    fun passar(km: Int, ultimo: Int, dias: Long, ok: (Int) -> Unit) {
        if (pulouDemais(km, ultimo, dias)) pedido = PedidoDeKm(km, ultimo, dias, ok) else ok(km)
    }

    @Composable
    fun Janela() {
        val p = pedido ?: return
        val certo = semCasaDecimal(p.km, p.ultimo, p.dias)
        fun responder(km: Int) { pedido = null; p.ok(km) }
        AlertDialog(
            onDismissRequest = { pedido = null },
            title = { Text("Esse km está certo?", style = pixel(22)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("São ${fmtInt(p.km)} km, e da última vez eram ${fmtInt(p.ultimo)}. Dá ${fmtInt(p.km - p.ultimo)} km a mais.", style = body(16))
                    if (certo != null) {
                        Text("O último número do painel costuma ser a casa decimal.", style = body(15, Slate))
                        PixelButton("São ${fmtInt(certo)} km", { responder(certo) }, Modifier.fillMaxWidth())
                    }
                    PixelButton("São ${fmtInt(p.km)} mesmo", { responder(p.km) }, Modifier.fillMaxWidth(), bg = Areia)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pedido = null }) { Text("Voltar e corrigir") } },
        )
    }
}

@Composable
fun rememberPortaoDoKm(): PortaoDoKm = remember { PortaoDoKm() }.also { it.Janela() }

/** Achou um km antigo que não combina: mostra qual é e conserta com um toque. */
@Composable
fun CartaoKmEstranho(estranhos: List<KmEstranho>, arrumar: (Map<Long, Int>) -> Unit, aceitar: (Long) -> Unit, corrigir: (KmEstranho) -> Unit) {
    val e = estranhos.firstOrNull() ?: return
    Column(Modifier.fillMaxWidth().background(CartaoFundo, FormaPixel).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icone(IC_BOMBA, DarkOrange, 28.dp)
            Text("Tem um km que parece errado", style = pixel(20), modifier = Modifier.weight(1f))
        }
        Text("O abastecimento de ${dataBr(diaDe(e.data))} está com ${fmtInt(e.km)} km, e antes a moto tinha ${fmtInt(e.antes)}.", style = body(16))
        if (e.sugestao != null) PixelButton("Era ${fmtInt(e.sugestao)} km", { arrumar(mapOf(e.data to e.sugestao)) }, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PixelButton(if (e.sugestao != null) "Outro km" else "Corrigir", { corrigir(e) }, Modifier.weight(1f), bg = Areia)
            PixelButton("Está certo", { aceitar(e.data) }, Modifier.weight(1f), bg = Areia)
        }
        Text("Enquanto isso, ele não conta para o consumo nem para as medalhas.", style = body(14, Slate))
    }
}

/** Corrige o km de um abastecimento já salvo. */
@Composable
fun JanelaCorrigirKm(a: Abastecimento, lista: List<Abastecimento>, estranhos: List<KmEstranho>, fechar: () -> Unit, pronto: (Int) -> Unit) {
    val dela = estranhos.firstOrNull { it.data == a.data }
    var txt by remember(a.data) { mutableStateOf((dela?.sugestao ?: a.odometro.toInt()).toString()) }
    var erro by remember(a.data) { mutableStateOf<String?>(null) }
    // Tem que caber entre o abastecimento de antes e o de depois
    val bons = lista.filter { b -> b.data != a.data && b.odometro > 0 && estranhos.none { it.data == b.data } }
    val antes = bons.filter { it.data < a.data }.maxOfOrNull { it.odometro.toInt() }
    val depois = bons.filter { it.data > a.data }.minOfOrNull { it.odometro.toInt() }
    val portao = rememberPortaoDoKm()
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text("Corrigir o km", style = pixel(22)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Abastecimento de ${dataBr(diaDe(a.data))}, ${fmt(a.litros, 3)} L.", style = body(15, Slate))
                Campo("Km no painel", txt, { txt = it; erro = null }, KeyboardType.Number, "km")
                parseInt(txt)?.let { Text("Vai ficar ${fmtInt(it)} km.", style = body(15, Tinta, FontWeight.SemiBold)) }
                erro?.let { Text(it, style = body(14, DarkOrange)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val km = parseInt(txt)
                when {
                    km == null || km <= 0 -> erro = "Digite o km do painel."
                    antes != null && km < antes -> erro = "O abastecimento de antes foi com ${fmtInt(antes)} km."
                    depois != null && km > depois -> erro = "O abastecimento de depois foi com ${fmtInt(depois)} km."
                    else -> portao.passar(km, antes ?: dela?.antes ?: 0, if (antes == null) 0 else diaDe(a.data) - bons.filter { it.data < a.data }.maxOf { diaDe(it.data) }, pronto)
                }
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}
