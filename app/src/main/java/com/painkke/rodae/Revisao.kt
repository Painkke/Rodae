package com.painkke.rodae

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Um item da revisão: troca a cada [intervalo] km; a última foi com [ultima] km. */
data class ItemRevisao(val id: String, val nome: String, val intervalo: Int, val ultima: Int) {
    fun restante(kmAtual: Int): Int = ultima + intervalo - kmAtual
    fun usado(kmAtual: Int): Float = ((kmAtual - ultima).toFloat() / intervalo.coerceAtLeast(1)).coerceIn(0f, 1.2f)
}

data class Manutencao(
    val data: Long,
    val km: Int,
    val itens: List<String>,
    val valor: Double = 0.0,
    val noPrazo: List<String> = emptyList(),
)

/**
 * Itens iniciais. Os intervalos são só um ponto de partida genérico:
 * a pessoa ajusta pelo manual da moto. O óleo vem do cadastro da moto.
 */
fun itensPadrao(moto: Moto): List<ItemRevisao> {
    val base = moto.kmAtual
    return listOf(
        ItemRevisao("oleo", "Óleo do motor", moto.intervaloOleo, if (moto.kmUltimaTroca > 0) moto.kmUltimaTroca else base),
        ItemRevisao("corrente", "Lubrificar corrente", 500, base),
        ItemRevisao("relacao", "Kit relação", 15000, base),
        ItemRevisao("freio", "Freios (lona/pastilha)", 8000, base),
        ItemRevisao("pneus", "Pneus", 12000, base),
        ItemRevisao("vela", "Vela de ignição", 10000, base),
        ItemRevisao("filtro", "Filtro de ar", 10000, base),
    )
}

fun corDoUso(usado: Float): Color = when {
    usado < 0.8f -> Green
    usado < 1f -> Gold
    else -> DarkOrange
}

fun estadoDoItem(restante: Int, intervalo: Int): String = when {
    restante <= 0 -> "VENCIDO"
    restante <= intervalo * 0.2 -> "ATENÇÃO"
    else -> "EM DIA"
}

/** Itens vencidos ou perto de vencer (até 100 km ou 10% do intervalo), para avisos. */
fun itensPertoDeVencer(itens: List<ItemRevisao>, kmAtual: Int): List<ItemRevisao> =
    itens.filter { it.restante(kmAtual) <= maxOf(100, it.intervalo / 10) }

/**
 * Aviso de piora no consumo: o último trecho medido ficou 15% ou mais abaixo
 * da média dos anteriores. Precisa de pelo menos 3 trechos.
 */
fun pioraNoConsumo(lista: List<Abastecimento>): Double? {
    val t = trechos(lista)
    if (t.size < 3) return null
    val ultimo = t.last().consumo
    val anteriores = t.dropLast(1).takeLast(4)
    val media = anteriores.sumOf { it.km } / anteriores.sumOf { it.litros }
    val queda = 1 - ultimo / media
    return if (queda >= 0.15) queda else null
}

@Composable
fun TelaRevisao(
    moto: Moto,
    itens: List<ItemRevisao>,
    manutencoes: List<Manutencao>,
    abastecimentos: List<Abastecimento>,
    registrar: (Manutencao, List<ItemRevisao>) -> Unit,
    salvarItens: (List<ItemRevisao>) -> Unit,
) {
    var registrando by remember { mutableStateOf(false) }
    var editando by remember { mutableStateOf<ItemRevisao?>(null) }
    val km = moto.kmAtual

    Titulo("Revisão", "Alertas por quilometragem. Você registra, o app acompanha.")

    pioraNoConsumo(abastecimentos)?.let { q ->
        Box(Modifier.fillMaxWidth().background(Color(0xFFFFE7D6)).border(3.dp, DarkOrange).padding(12.dp)) {
            Text(
                "Consumo piorou ${fmt(q * 100, 0)}% no último tanque. Vale olhar calibragem dos pneus, corrente e filtro de ar.",
                style = body(14),
            )
        }
    }

    itens.forEach { item ->
        val restante = item.restante(km)
        val usado = item.usado(km)
        val cor = corDoUso(usado)
        PixelCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(item.nome, style = pixel(18))
                Text(estadoDoItem(restante, item.intervalo), style = body(12, cor))
            }
            PixelBar(usado, cor)
            Text(
                if (restante >= 0) "Faltam ${fmtInt(restante)} km · a cada ${fmtInt(item.intervalo)} km"
                else "Vencido há ${fmtInt(-restante)} km · a cada ${fmtInt(item.intervalo)} km",
                style = body(13, Slate),
            )
            TextButton(onClick = { editando = item }) { Text("Ajustar intervalo / última troca", style = body(13, DarkOrange)) }
        }
    }

    Text("Os intervalos iniciais são genéricos: ajuste cada item pelo manual da sua moto.", style = body(12, Slate))

    PixelButton("Registrar manutenção", { registrando = true }, icon = ICON_WRENCH)

    if (manutencoes.isNotEmpty()) {
        val df = remember { SimpleDateFormat("dd/MM/yy", Locale("pt", "BR")) }
        val nomes = itens.associate { it.id to it.nome }
        Text("Histórico", style = pixel(20))
        manutencoes.takeLast(15).reversed().forEach { m ->
            PixelCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${df.format(Date(m.data))} · ${fmtInt(m.km)} km", style = body(13, Slate))
                    if (m.valor > 0) Text(reais(m.valor), style = pixel(16))
                }
                Text(m.itens.joinToString(", ") { nomes[it] ?: it }, style = body(14))
            }
        }
    }

    if (registrando) {
        DialogoManutencao(moto, itens, fechar = { registrando = false }) { m, novos ->
            registrar(m, novos)
            registrando = false
        }
    }

    editando?.let { item ->
        DialogoItem(item, fechar = { editando = null }) { novo ->
            salvarItens(itens.map { if (it.id == novo.id) novo else it })
            editando = null
        }
    }
}

@Composable
private fun DialogoManutencao(
    moto: Moto,
    itens: List<ItemRevisao>,
    fechar: () -> Unit,
    salvar: (Manutencao, List<ItemRevisao>) -> Unit,
) {
    var marcados by remember { mutableStateOf(setOf<String>()) }
    var kmTxt by remember { mutableStateOf(moto.kmAtual.toString()) }
    var valorTxt by remember { mutableStateOf("") }
    var erro by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text("Registrar manutenção", style = pixel(20)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("O que você fez?", style = body(14))
                itens.forEach { item ->
                    val on = item.id in marcados
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Checkbox) {
                            marcados = if (on) marcados - item.id else marcados + item.id
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = on,
                            onCheckedChange = { marcados = if (it) marcados + item.id else marcados - item.id },
                            colors = CheckboxDefaults.colors(checkedColor = Orange),
                        )
                        Text(item.nome, style = body(14))
                    }
                }
                Campo("Km na hora", kmTxt, { kmTxt = it }, KeyboardType.Number, "km")
                Campo("Quanto gastou (opcional)", valorTxt, { valorTxt = it }, KeyboardType.Decimal, "R$")
                erro?.let { Text(it, style = body(13, DarkOrange)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val km = parseInt(kmTxt)
                when {
                    marcados.isEmpty() -> erro = "Marque pelo menos um item."
                    km == null -> erro = "Informe o km."
                    else -> {
                        val noPrazo = itens.filter { it.id in marcados && it.restante(km) >= 0 }.map { it.id }
                        val novos = itens.map { if (it.id in marcados) it.copy(ultima = km) else it }
                        salvar(
                            Manutencao(System.currentTimeMillis(), km, marcados.toList(), parseNum(valorTxt) ?: 0.0, noPrazo),
                            novos,
                        )
                    }
                }
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

@Composable
private fun DialogoItem(item: ItemRevisao, fechar: () -> Unit, salvar: (ItemRevisao) -> Unit) {
    var intervalo by remember { mutableStateOf(item.intervalo.toString()) }
    var ultima by remember { mutableStateOf(item.ultima.toString()) }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(item.nome, style = pixel(20)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Campo("Trocar a cada", intervalo, { intervalo = it }, KeyboardType.Number, "km")
                Campo("Última troca com", ultima, { ultima = it }, KeyboardType.Number, "km")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                salvar(
                    item.copy(
                        intervalo = parseInt(intervalo)?.takeIf { it > 0 } ?: item.intervalo,
                        ultima = parseInt(ultima) ?: item.ultima,
                    )
                )
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}
