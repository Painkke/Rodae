package com.painkke.rodae

import android.app.DatePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Datas de vencimento (dia, contado desde 1970) de cada documento. */
data class Documentos(val ipva: Long? = null, val licenciamento: Long? = null, val cnh: Long? = null)

val CHECKLIST = listOf(
    "Pneus calibrados",
    "Óleo no nível",
    "Corrente lubrificada e esticada",
    "Freios funcionando",
    "Luzes, farol e setas",
    "Retrovisores ajustados",
    "CNH e documento da moto",
    "Capa de chuva",
    "Kit de ferramentas e câmara/remendo",
    "Celular carregado e carregador",
)

private val FORMATO_DIA = DateTimeFormatter.ofPattern("dd/MM/yyyy")
fun dataBr(dia: Long): String = LocalDate.ofEpochDay(dia).format(FORMATO_DIA)

/** Documentos vencidos ou que vencem em até 30 dias: (nome, dias restantes). */
fun documentosPertoDeVencer(d: Documentos): List<Pair<String, Long>> {
    val hoje = LocalDate.now().toEpochDay()
    return listOf("IPVA" to d.ipva, "Licenciamento" to d.licenciamento, "CNH" to d.cnh)
        .mapNotNull { (nome, dia) -> dia?.let { nome to (it - hoje) } }
        .filter { it.second <= 30 }
}

fun textoPrazo(nome: String, dias: Long): String = when {
    dias < 0 -> "$nome vencido há ${-dias} dia(s)"
    dias == 0L -> "$nome vence hoje"
    else -> "$nome vence em $dias dia(s)"
}

@Composable
fun TelaChecklist(store: Store, mudou: () -> Unit, voltar: () -> Unit) {
    val context = LocalContext.current
    var marcados by remember { mutableStateOf(store.loadChecklist()) }
    var docs by remember { mutableStateOf(store.loadDocumentos()) }

    fun alternar(i: Int) {
        marcados = if (i in marcados) marcados - i else marcados + i
        store.saveChecklist(marcados)
        if (marcados.size == CHECKLIST.size && !store.checklistJaCompleto()) {
            store.marcarChecklistCompleto()
            mudou()
        }
    }

    fun escolherData(atual: Long?, salvar: (Long) -> Unit) {
        val base = atual?.let { LocalDate.ofEpochDay(it) } ?: LocalDate.now()
        DatePickerDialog(context, { _, a, m, d -> salvar(LocalDate.of(a, m + 1, d).toEpochDay()) }, base.year, base.monthValue - 1, base.dayOfMonth).show()
    }

    fun salvarDocs(novo: Documentos) {
        docs = novo
        store.saveDocumentos(novo)
        mudou()
    }

    TextButton(onClick = voltar) { Text("‹ Voltar ao painel", style = body(14, DarkOrange)) }
    Titulo("Antes de sair", "${marcados.size} de ${CHECKLIST.size} itens conferidos")
    PixelBar(marcados.size.toFloat() / CHECKLIST.size, Green)

    PixelCard {
        CHECKLIST.forEachIndexed { i, item ->
            Row(
                Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(role = Role.Checkbox) { alternar(i) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = i in marcados, onCheckedChange = { alternar(i) }, colors = CheckboxDefaults.colors(checkedColor = Orange))
                Text(item, style = body(15))
            }
        }
        TextButton(onClick = { marcados = emptySet(); store.saveChecklist(marcados) }) {
            Text("Desmarcar tudo para a próxima viagem", style = body(13, Slate))
        }
    }

    PixelCard {
        Text("Documentos e prazos", style = pixel(19))
        Text("Toque para escolher a data. O app avisa 30 dias antes.", style = body(12, Slate))
        LinhaDoc("Vencimento do IPVA", docs.ipva) { escolherData(docs.ipva) { salvarDocs(docs.copy(ipva = it)) } }
        LinhaDoc("Vencimento do licenciamento", docs.licenciamento) { escolherData(docs.licenciamento) { salvarDocs(docs.copy(licenciamento = it)) } }
        LinhaDoc("Validade da CNH", docs.cnh) { escolherData(docs.cnh) { salvarDocs(docs.copy(cnh = it)) } }
        documentosPertoDeVencer(docs).forEach { (nome, dias) ->
            Text(textoPrazo(nome, dias), style = body(14, DarkOrange))
        }
    }
}

@Composable
private fun LinhaDoc(nome: String, dia: Long?, escolher: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = escolher),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(nome, style = body(14))
        }
        Text(dia?.let { dataBr(it) } ?: "definir data", style = pixel(16, if (dia == null) DarkOrange else Navy))
    }
}
