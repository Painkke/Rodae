package com.painkke.rodae

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

/** A ordem dos alfinetes na moto e na lista. */
private val ORDEM_PINOS = listOf("oleo", "corrente", "freio", "pneus", "vela", "filtro", "relacao")

/** Quanto ainda falta para a troca, de 0 a 1. */
private fun ItemRevisao.sobra(km: Int): Float = (restante(km).toFloat() / intervalo.coerceAtLeast(1)).coerceIn(0f, 1f)

/** Perto da hora de trocar: menos de 30% do intervalo. */
private fun ItemRevisao.perto(km: Int): Boolean = sobra(km) <= 0.3f

@Composable
fun TelaRevisao(
    moto: Moto,
    cor: CorMoto,
    itens: List<ItemRevisao>,
    manutencoes: List<Manutencao>,
    abastecimentos: List<Abastecimento>,
    registrar: (Manutencao, List<ItemRevisao>) -> Unit,
    salvarItens: (List<ItemRevisao>) -> Unit,
) {
    var registrando by remember { mutableStateOf(false) }
    var editando by remember { mutableStateOf<ItemRevisao?>(null) }
    var historico by remember { mutableStateOf(false) }
    val km = moto.kmAtual
    val ordenados = remember(itens) { itens.sortedBy { i -> ORDEM_PINOS.indexOf(i.id).let { if (it < 0) 99 else it } } }

    Column(Modifier.fillMaxSize().background(Fundo)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            Oficina(ordenados, km, cor, historico) { historico = !historico }
            Column(
                Modifier.fillMaxWidth().subir(8.dp).background(Fundo, FormaFolha).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                pioraNoConsumo(abastecimentos)?.let { q ->
                    Recado("Consumo piorou ${fmt(q * 100, 0)}% no último tanque. Vale olhar calibragem dos pneus, corrente e filtro de ar.")
                }
                if (historico) Historico(manutencoes, itens)
                else {
                    Column { ordenados.forEachIndexed { i, item -> LinhaItem(i + 1, item, km) { editando = item } } }
                    Text("Toque numa peça para ajustar. Os intervalos iniciais são genéricos: confira no manual da sua moto.", style = body(14, Slate))
                }
            }
        }
        PixelButton("Registrar manutenção", { registrando = true }, Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 8.dp))
    }

    if (registrando) {
        DialogoManutencao(moto, ordenados, fechar = { registrando = false }) { m, novos ->
            // A lista volta para a ordem em que fica salva
            registrar(m, itens.map { i -> novos.first { it.id == i.id } })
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

/** A moto na plataforma, com um alfinete em cada peça (amarelo quando está perto da hora). */
@Composable
private fun Oficina(itens: List<ItemRevisao>, km: Int, cor: CorMoto, historico: Boolean, alternar: () -> Unit) {
    val context = LocalContext.current
    val noite = Tema.escuro
    val lugares = pontosDaRevisao(EstiloMoto.tipo)
    val pinos = itens.mapIndexedNotNull { i, item -> lugares[item.id]?.let { Triple(i + 1, it, item.perto(km)) } }
    val imagem by produceState<ImageBitmap?>(null, pinos, cor, EstiloMoto.tipo, noite) {
        value = withContext(Dispatchers.Default) {
            val (fundo) = pixelsDoRecurso(context, if (noite) R.drawable.oficina_noite else R.drawable.oficina_dia)
            val moto = bitmapMoto(context, EstiloMoto.tipo, cor)
            imagemDePixels(montarOficina(fundo, pixelsDoBitmap(moto), moto.width, moto.height, pinos, noite), Cena.LARG, Cena.OFICINA_ALT)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().background(Color(0xFF121A29))) {
        val esc = escalaDaCena(constraints.maxWidth)
        val dx = (constraints.maxWidth - Cena.LARG * esc) / 2
        val alt = with(LocalDensity.current) { (Cena.OFICINA_ALT * esc).toDp() }
        Canvas(Modifier.fillMaxWidth().height(alt).clipToBounds().semantics { contentDescription = "Sua moto na oficina, com um alfinete numerado em cada peça da lista" }) {
            imagem?.let { imagemPixel(it, esc, dx) }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Revisão", style = pixel(31, Cream))
            BotaoCurto(if (historico) "Peças" else "Histórico", alternar, fundo = Color(0xFF26354B), tinta = Cream)
        }
    }
}

@Composable
private fun LinhaItem(numero: Int, item: ItemRevisao, km: Int, tocar: () -> Unit) {
    val restante = item.restante(km)
    val perto = item.perto(km)
    Row(
        Modifier.fillMaxWidth().pontilhado(Borda).clickable(role = Role.Button, onClickLabel = "Ajustar", onClick = tocar).heightIn(min = 54.dp).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Alfinete(numero, alerta = perto)
        Column(Modifier.weight(1f)) {
            Text(item.nome, style = body(16, Tinta, FontWeight.Bold))
            Text(
                if (restante > 0) "faltam ${fmtInt(restante)} de ${fmtInt(item.intervalo)} km" else "vencido há ${fmtInt(-restante)} km",
                style = if (perto) body(14, DarkOrange, FontWeight.Bold) else body(14, Slate),
            )
        }
        PixelBar(item.sobra(km), if (perto) DarkOrange else Green, Modifier.width(98.dp))
    }
}

@Composable
private fun Historico(manutencoes: List<Manutencao>, itens: List<ItemRevisao>) {
    val df = remember { SimpleDateFormat("dd/MM/yy", Locale("pt", "BR")) }
    val nomes = itens.associate { it.id to it.nome }
    Text("Histórico", style = pixel(22))
    if (manutencoes.isEmpty()) Text("Nada registrado ainda. O que você registrar aparece aqui, com o km e o valor.", style = body(15, Slate))
    Column {
        manutencoes.takeLast(30).reversed().forEach { m ->
            Column(Modifier.fillMaxWidth().pontilhado(Borda).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("${df.format(Date(m.data))}, ${fmtInt(m.km)} km", style = body(14, Slate))
                    if (m.valor > 0) Text(reais(m.valor), style = pixel(18))
                }
                Text(m.itens.joinToString(", ") { nomes[it] ?: it }, style = body(16, Tinta, FontWeight.SemiBold))
            }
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
