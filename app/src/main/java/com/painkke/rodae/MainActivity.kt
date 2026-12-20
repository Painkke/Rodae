package com.painkke.rodae

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val BR = Locale("pt", "BR")
fun fmt(n: Double, casas: Int): String = NumberFormat.getNumberInstance(BR).apply {
    minimumFractionDigits = casas; maximumFractionDigits = casas
}.format(n)
fun fmtInt(n: Int): String = NumberFormat.getIntegerInstance(BR).format(n)
fun reais(n: Double) = "R$ " + fmt(n, 2)

/** Inteiro aceitando "12.480" ou "12480". */
fun parseInt(s: String): Int? = s.trim().replace(".", "").replace(",", "").toIntOrNull()

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Navy, secondary = Orange, background = Cream)) {
                RodaeApp()
            }
        }
    }
}

enum class Aba(val titulo: String, val icone: List<String>) {
    PAINEL("Painel", ICON_HOME), MOTO("Moto", ICON_MOTO), CONSUMO("Consumo", ICON_FUEL)
}

@Composable
fun RodaeApp() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var moto by remember { mutableStateOf(store.loadMoto()) }
    var lista by remember { mutableStateOf(store.loadAbastecimentos()) }
    var aba by remember { mutableStateOf(if (store.loadMoto().kmAtual == 0) Aba.MOTO else Aba.PAINEL) }

    fun salvarMoto(m: Moto) { moto = m; store.saveMoto(m) }

    Column(Modifier.fillMaxSize().background(Cream)) {
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (aba) {
                Aba.PAINEL -> Painel(moto, lista, ::salvarMoto) { aba = Aba.CONSUMO }
                Aba.MOTO -> TelaMoto(moto) { salvarMoto(it); aba = Aba.PAINEL }
                Aba.CONSUMO -> TelaConsumo(moto, lista) { a, somar ->
                    val nova = lista + a
                    lista = nova
                    store.saveAbastecimentos(nova)
                    if (somar) salvarMoto(moto.copy(kmAtual = moto.kmAtual + a.km.toInt()))
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color.White)
                .border(width = 3.dp, color = Navy)
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Aba.values().forEach { a ->
                val on = a == aba
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Tab) { aba = a },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    PixelSprite(a.icone, 2.dp, if (on) Orange else Slate)
                    Spacer(Modifier.height(4.dp))
                    Text(a.titulo, style = pixel(12, if (on) DarkOrange else Slate))
                }
            }
        }
    }
}

@Composable
fun Titulo(t: String, sub: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(t, style = pixel(30))
        if (sub != null) Text(sub, style = body(14, Slate))
    }
}

@Composable
fun Painel(moto: Moto, lista: List<Abastecimento>, salvar: (Moto) -> Unit, irConsumo: () -> Unit) {
    var editarKm by remember { mutableStateOf(false) }
    var confirmarOleo by remember { mutableStateOf(false) }
    val consumo = consumoMedio(moto, lista)
    val autonomia = consumo * moto.tanque
    val restante = oleoRestante(moto)
    val usado = 1f - restante.toFloat() / moto.intervaloOleo.coerceAtLeast(1)

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("RODAÊ", style = pixel(26))
        Text("Fase 1 · protótipo", style = pixel(13, DarkOrange))
    }

    PixelCard {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.background(Cream).border(2.dp, Navy).padding(10.dp).semantics { contentDescription = "Sua moto em pixel art" }) {
                PixelSprite(MOTO, 4.dp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Minha moto", style = body(13, Slate))
                Text(moto.modelo, style = pixel(22))
                Text("${fmtInt(moto.kmAtual)} km no hodômetro", style = body(14))
            }
        }
        TextButton(onClick = { editarKm = true }) { Text("Atualizar hodômetro", style = body(14, DarkOrange)) }
    }

    if (restante <= 100) {
        Box(Modifier.fillMaxWidth().background(Color(0xFFFFE7D6)).border(3.dp, DarkOrange).padding(12.dp)) {
            Text(
                if (restante <= 0) "Troca de óleo vencida há ${fmtInt(-restante)} km. Hora de trocar!"
                else "Faltam só ${fmtInt(restante)} km para a troca de óleo.",
                style = body(14),
            )
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PixelCard(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelSprite(ICON_FUEL, 2.dp, Orange)
                Text("Autonomia", style = body(13, Slate))
            }
            Text("${fmt(autonomia, 0)} km", style = pixel(26))
            Text("${fmt(consumo, 1)} km/L de média", style = body(12, Slate))
        }
        PixelCard(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelSprite(ICON_DROP, 2.dp, Navy)
                Text("Troca de óleo", style = body(13, Slate))
            }
            Text("${fmtInt(restante.coerceAtLeast(0))} km", style = pixel(26))
            PixelBar(usado, if (usado < 0.8f) Green else if (usado < 0.95f) Gold else DarkOrange)
            Text("para a próxima troca", style = body(12, Slate))
        }
    }

    PixelButton("Registrar abastecimento", irConsumo, bg = Orange, icon = ICON_FUEL)
    PixelButton("Troquei o óleo", { confirmarOleo = true }, bg = Color.White, icon = ICON_DROP)

    if (editarKm) {
        var txt by remember { mutableStateOf(moto.kmAtual.toString()) }
        AlertDialog(
            onDismissRequest = { editarKm = false },
            title = { Text("Hodômetro", style = pixel(22)) },
            text = {
                OutlinedTextField(
                    value = txt, onValueChange = { txt = it }, singleLine = true,
                    label = { Text("Km atual") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    parseInt(txt)?.let { salvar(moto.copy(kmAtual = it)) }
                    editarKm = false
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { editarKm = false }) { Text("Cancelar") } },
        )
    }

    if (confirmarOleo) {
        AlertDialog(
            onDismissRequest = { confirmarOleo = false },
            title = { Text("Troca de óleo", style = pixel(22)) },
            text = { Text("Registrar a troca com ${fmtInt(moto.kmAtual)} km? A próxima fica para ${fmtInt(moto.kmAtual + moto.intervaloOleo)} km.") },
            confirmButton = {
                TextButton(onClick = { salvar(moto.copy(kmUltimaTroca = moto.kmAtual)); confirmarOleo = false }) { Text("Registrar") }
            },
            dismissButton = { TextButton(onClick = { confirmarOleo = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
fun Campo(label: String, valor: String, onChange: (String) -> Unit, tipo: KeyboardType, sufixo: String? = null, modifier: Modifier = Modifier) {
    val suf: (@Composable () -> Unit)? = if (sufixo != null) {
        { Text(sufixo) }
    } else {
        null
    }
    OutlinedTextField(
        value = valor,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        suffix = suf,
        keyboardOptions = KeyboardOptions(keyboardType = tipo),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun TelaMoto(moto: Moto, salvar: (Moto) -> Unit) {
    var modelo by remember { mutableStateOf(moto.modelo) }
    var tanque by remember { mutableStateOf(fmt(moto.tanque, 1)) }
    var consumo by remember { mutableStateOf(fmt(moto.consumoPadrao, 0)) }
    var km by remember { mutableStateOf(if (moto.kmAtual > 0) moto.kmAtual.toString() else "") }
    var intervalo by remember { mutableStateOf(moto.intervaloOleo.toString()) }
    var ultimaTroca by remember { mutableStateOf(if (moto.kmUltimaTroca > 0) moto.kmUltimaTroca.toString() else "") }

    Titulo("Minha moto", "Esses dados calculam autonomia e alertas.")
    PixelCard {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Box(Modifier.background(Cream).border(2.dp, Navy).padding(vertical = 16.dp, horizontal = 28.dp)) {
                PixelSprite(MOTO, 6.dp)
            }
        }
        Text("Em breve: tire uma foto da sua moto e ela vira pixel art.", style = body(12, Slate))
    }
    PixelCard {
        Campo("Modelo", modelo, { modelo = it }, KeyboardType.Text)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Campo("Tanque", tanque, { tanque = it }, KeyboardType.Decimal, "L", Modifier.weight(1f))
            Campo("Consumo", consumo, { consumo = it }, KeyboardType.Decimal, "km/L", Modifier.weight(1f))
        }
        Campo("Km atual", km, { km = it }, KeyboardType.Number, "km")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Campo("Trocar óleo a cada", intervalo, { intervalo = it }, KeyboardType.Number, "km", Modifier.weight(1f))
            Campo("Última troca", ultimaTroca, { ultimaTroca = it }, KeyboardType.Number, "km", Modifier.weight(1f))
        }
        Text("Use o intervalo de troca do manual da sua moto.", style = body(12, Slate))
    }
    PixelButton("Salvar", {
        salvar(
            moto.copy(
                modelo = modelo.ifBlank { "Minha moto" },
                tanque = parseNum(tanque) ?: moto.tanque,
                consumoPadrao = parseNum(consumo) ?: moto.consumoPadrao,
                kmAtual = parseInt(km) ?: moto.kmAtual,
                intervaloOleo = parseInt(intervalo)?.takeIf { it > 0 } ?: moto.intervaloOleo,
                kmUltimaTroca = parseInt(ultimaTroca) ?: (parseInt(km) ?: moto.kmUltimaTroca),
            )
        )
    })
}

@Composable
fun Resultado(label: String, valor: String, grande: Boolean = false, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = body(12, Color(0xFFC3CADB)))
        Text(valor, style = pixel(if (grande) 40 else 20, Cream))
    }
}

@Composable
fun TelaConsumo(moto: Moto, lista: List<Abastecimento>, salvar: (Abastecimento, Boolean) -> Unit) {
    var km by remember { mutableStateOf("") }
    var litros by remember { mutableStateOf("") }
    var preco by remember { mutableStateOf("") }
    var somar by remember { mutableStateOf(true) }
    var aviso by remember { mutableStateOf<String?>(null) }

    val k = parseNum(km)
    val l = parseNum(litros)
    val p = parseNum(preco)
    val c = if (k != null && l != null) k / l else null

    Titulo("Consumo", "Preencha e o resultado aparece na hora.")
    PixelCard {
        Campo("Km rodados desde o último tanque cheio", km, { km = it; aviso = null }, KeyboardType.Decimal, "km")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Campo("Litros", litros, { litros = it; aviso = null }, KeyboardType.Decimal, "L", Modifier.weight(1f))
            Campo("Preço do litro", preco, { preco = it; aviso = null }, KeyboardType.Decimal, "R$", Modifier.weight(1f))
        }
    }

    Column(
        Modifier
            .fillMaxWidth()
            .background(Navy)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PixelSprite(ICON_FUEL, 2.dp, Yellow)
            Text("SEU CONSUMO", style = pixel(14, Yellow))
        }
        Resultado("Quilômetros por litro", if (c != null) "${fmt(c, 1)} km/L" else "-- km/L", grande = true)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Resultado("Gasto", if (l != null && p != null) reais(l * p) else "R$ --", modifier = Modifier.weight(1f))
            Resultado("Custo por km", if (c != null && p != null) reais(p / c) else "R$ --", modifier = Modifier.weight(1f))
            Resultado("Autonomia", if (c != null) "${fmt(c * moto.tanque, 0)} km" else "-- km", modifier = Modifier.weight(1f))
        }
    }

    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { somar = !somar },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = somar, onCheckedChange = { somar = it }, colors = CheckboxDefaults.colors(checkedColor = Orange))
        Text("Somar esses km ao hodômetro", style = body(14))
    }

    PixelButton("Salvar abastecimento", {
        if (k == null || l == null) {
            aviso = "Preencha pelo menos os km rodados e os litros."
        } else {
            salvar(Abastecimento(System.currentTimeMillis(), k, l, p ?: 0.0), somar)
            km = ""; litros = ""; preco = ""
            aviso = "Abastecimento salvo!"
        }
    })
    aviso?.let { Text(it, style = body(14, DarkOrange)) }

    Text(
        "Como medir certo: encha o tanque até a boca e anote o km. No próximo abastecimento, encha até a boca de novo: os litros que couberem são o que você gastou nos km rodados.",
        style = body(13, Slate),
    )

    if (lista.isNotEmpty()) {
        Text("Últimos abastecimentos", style = pixel(20))
        val df = remember { SimpleDateFormat("dd/MM", BR) }
        lista.takeLast(10).reversed().forEach { a ->
            PixelCard {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(df.format(Date(a.data)), style = body(13, Slate))
                    Text("${fmt(a.consumo, 1)} km/L", style = pixel(18))
                }
                Text(
                    "${fmt(a.km, 0)} km · ${fmt(a.litros, 2)} L" + if (a.preco > 0) " · ${reais(a.total)}" else "",
                    style = body(13),
                )
            }
        }
    }
}
