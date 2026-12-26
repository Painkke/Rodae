package com.painkke.rodae

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/*
 * A ficha de uma peça (como ela está, o botão certo, o passo a passo e as últimas vezes)
 * e o histórico de tudo o que já foi feito na moto.
 */

@Composable
fun FichaDaPeca(d: DadosDaRevisao, id: String) {
    val i = d.itens.firstOrNull { it.id == id }
    if (i == null) {
        // A peça saiu da lista (a moto mudou): volta para o começo
        LaunchedEffect(id) { Oficina.inicio() }
        return
    }
    val p = peca(id)
    val e = d.estado(i)
    val passos = passosDaPeca(id, d.perfil)
    val feitas = d.manutencoes.filter { m -> m.itens.any { pecaDoFeito(it) == id } }.sortedBy { it.data }.reversed()
    var fazendo by remember { mutableStateOf(false) }
    var contando by remember { mutableStateOf(false) }
    var prazo by remember { mutableStateOf(false) }
    var olhando by remember { mutableStateOf(false) }
    val contexto = LocalContext.current

    TelaComFolha(alto = { CenaDaPeca(d, id, p.nome) }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (i.temNivel) ComoEstaOOleo(i, d)
            else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(i.titulo(d.km, d.hoje), style = pixel(24, if (e == Estado.AGORA) DarkOrange else Tinta), modifier = Modifier.weight(1f))
                if (e != Estado.AGORA && !i.mandaOTempo(d.km, d.hoje)) i.vence(d.agenda)?.let { Text(laPor(it, d.hoje), style = body(15, Slate)) }
            }
            if (!i.temNivel) {
                Caminho(d.andamento(i))
                Text(i.fraseDaUltima(d.hoje), style = body(15, Slate))
            }
            naGarantia(id, d.manutencoes, d.hoje)?.let { TextoDaGarantia(it) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (e == Estado.FALTA_CONTAR) PixelButton("Contar a última vez", { contando = true })
            if (e == Estado.OLHAR) BotoesDoNivel(i, d)
            PixelButton(i.servico.botaoLongo, { fazendo = true }, bg = if (e == Estado.FALTA_CONTAR || i.temNivel && (e == Estado.OK || e == Estado.OLHAR)) Areia else Orange)
            if (i.temNivel && (e == Estado.OK || e == Estado.PERTO)) PixelButton(if (i.olhadas.isEmpty()) "Olhei o nível" else "Olhei o nível de novo", { olhando = true }, bg = Areia)
            // Corrente e calibragem são do dia a dia; o resto pode ir para quem cuida da moto
            if (d.cuidador.quem != QuemCuida.EU && id != "corrente" && id != "calibragem") {
                PixelButton("Pedir para ${d.paraQuem}", { Oficina.mandar(mensagemDeServico(d.cuidador, d.moto.modelo, d.agenda, i.servico.fazer + if (i.nota.isBlank()) "" else " (${i.nota})")) }, bg = Areia)
            }
        }
        i.caminho(d.leituras, d.agenda).takeIf { it.isNotEmpty() }?.let { DesdeOUltimo(i, it, d) }
        if (passos.isNotEmpty()) {
            Column {
                TituloDaParte("Como fazer")
                p.separe?.let { Text(it, style = body(15, Slate), modifier = Modifier.padding(top = 3.dp)) }
                passos.forEachIndexed { n, (t, x) -> PassoNumerado(n + 1, t, x) }
            }
        }
        CartaoDoPrazo(i, d) { if (id == "oleo") Oficina.ir(TelaRev.PRAZO_OLEO) else prazo = true }
        if (feitas.isNotEmpty()) UltimasVezes(feitas, d.hoje)
    }
    if (fazendo) JanelaServico(d, i) { fazendo = false }
    if (contando) JanelaContar(d, i) { contando = false }
    if (olhando) JanelaDoNivel({ olhando = false }) { completou -> anotarNivel(contexto, d, i, completou) }
    if (prazo) { if (id == "calibragem") JanelaCalibragem(d, i) { prazo = false } else JanelaPrazo(d, i) { prazo = false } }
}

/** A peça de perto. A corrente tem um desenho só dela, com o lugar de medir a folga. */
@Composable
private fun CenaDaPeca(d: DadosDaRevisao, id: String, nome: String) {
    val tipo = EstiloMoto.tipo
    val corrente = id == "corrente"
    val historico: @Composable () -> Unit = { BotaoCurto("Histórico", { Oficina.ir(TelaRev.HISTORICO) }, fundo = Color(0xFF26354B), tinta = Cream) }
    CenaPixel(
        if (corrente) 140 else CenaPerto.ALT,
        if (corrente) "A corrente de perto, com o lugar de medir a folga: no meio do trecho de baixo" else "$nome na sua moto, de perto",
        listOf(id, tipo, d.cor.id),
        pintar = { c ->
            if (corrente) pixelsDoRecurso(c, R.drawable.corrente_perto).first
            else cenaComMoto(c, R.drawable.oficina_dia, tipo, d.cor) { f, m, w, h -> montarPerto(f, m, w, h, pontosDaMoto(tipo.id)[id] ?: (64 to 60)) }
        },
    ) { esc, dx, _ ->
        TituloEscuro(nome, Oficina::voltar, historico)
        if (corrente) {
            Etiqueta("folga", Navy, Yellow, Modifier.offset { IntOffset((Cena.X0 + 36) * esc + dx, 108 * esc) })
        } else {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 22.dp).background(Navy, FormaPixel).padding(6.dp)) { ArteDaPeca(arteDaPeca(id, d.perfil), 60.dp) }
        }
    }
}

/** O prazo, de onde ele veio e o que mais foi anotado do manual. */
@Composable
private fun CartaoDoPrazo(i: ItemRevisao, d: DadosDaRevisao, mudar: () -> Unit) {
    val calibrar = i.id == "calibragem"
    Row(
        Modifier.fillMaxWidth().background(Areia, FormaPixel).padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("${i.prazoPorExtenso().replaceFirstChar(Char::uppercase)}, ${if (i.origem == Origem.SUGESTAO) "sugestão do app" else i.origem.texto}", style = body(16, Tinta, FontWeight.Bold))
            if (calibrar && d.calibragem.anotada) Text("${d.calibragem.texto}.", style = body(15))
            if (i.nota.isNotBlank()) Text("${peca(i.id).anotar ?: "Anotado"}: ${i.nota}", style = body(15))
            if (i.origem == Origem.SUGESTAO) Text("Anote aqui o que diz o seu manual.", style = body(14, Slate))
        }
        BotaoCurto(if (i.origem == Origem.SUGESTAO) "Anotar" else "Mudar", mudar, fundo = Fundo)
    }
}

@Composable
private fun UltimasVezes(feitas: List<Manutencao>, hoje: Long) {
    // Só conta o gasto dos registros em que esta peça foi sozinha: numa revisão inteira o valor é de tudo
    val sozinhas = feitas.filter { it.itens.size == 1 && it.valor > 0 }
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TituloDaParte("Últimas vezes")
            if (sozinhas.size > 1) Text("${reais(sozinhas.sumOf { it.valor })} em ${sozinhas.size} vezes", style = body(14, Slate))
        }
        feitas.take(4).forEach { m ->
            Row(Modifier.fillMaxWidth().pontilhado(Borda).padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${fmtInt(m.km)} km", style = body(16, Tinta, FontWeight.Bold))
                    Text(listOf(diaPassado(diaDe(m.data), hoje), m.porQuem).filter { it.isNotEmpty() }.joinToString(", "), style = body(14, Slate))
                }
                if (m.valor > 0) Text(reais(m.valor), style = pixel(18))
            }
        }
    }
}

// ---------- Histórico ----------

@Composable
fun TelaHistorico(d: DadosDaRevisao) {
    val lista = remember(d.manutencoes) { d.manutencoes.sortedBy { it.data }.reversed() }
    val ano = LocalDate.now().year
    val gasto = lista.filter { LocalDate.ofEpochDay(diaDe(it.data)).year == ano }.sumOf { it.valor }
    var mostrar by remember { mutableStateOf(30) }
    var foto by remember { mutableStateOf<String?>(null) }
    TelaComFolha(alto = { AltoEscuro("Histórico", if (gasto > 0) "${reais(gasto)} em cuidados com a moto em $ano." else "Tudo o que já foi feito na sua moto.") }) {
        if (lista.isEmpty()) {
            Text("Nada registrado ainda. O que você registrar aparece aqui, com o km, o valor e quem fez.", style = body(15, Slate))
            PixelButton("Registrar um serviço", { Oficina.registrar(emptySet()) })
        }
        Column {
            lista.take(mostrar).forEach { m ->
                Column(Modifier.fillMaxWidth().pontilhado(Borda).padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("${dataBr(diaDe(m.data))}, ${fmtInt(m.km)} km", style = body(14, Slate), modifier = Modifier.weight(1f))
                        if (m.valor > 0) Text(reais(m.valor), style = pixel(18))
                    }
                    if (m.geral > 0) Text("Revisão dos ${fmtInt(m.geral)}", style = pixel(20))
                    Text(
                        m.itens.mapIndexed { n, id -> nomeDoFeito(id).let { if (n == 0) it else it.replaceFirstChar(Char::lowercase) } }.joinToString(", "),
                        style = body(16, Tinta, if (m.geral > 0) FontWeight.Normal else FontWeight.SemiBold),
                    )
                    val rodape = listOf(m.porQuem, if (m.garantia > 0) "garantia até ${dataBr(m.garantia)}" else "").filter { it.isNotEmpty() }.joinToString(", ")
                    if (rodape.isNotEmpty()) Text(rodape, style = body(14, if (m.garantia >= d.hoje) Green else Slate))
                    if (m.foto.isNotEmpty()) MiniaturaDaNota(m.foto) { foto = m.foto }
                }
            }
        }
        if (lista.size > mostrar) BotaoCurto("Mostrar mais", { mostrar += 30 }, fundo = Areia)
    }
    foto?.let { caminho ->
        val grande = remember(caminho) { miniatura(caminho, 1200) }
        AlertDialog(
            onDismissRequest = { foto = null },
            confirmButton = { TextButton(onClick = { foto = null }) { Text("Fechar") } },
            text = { if (grande != null) Image(grande.asImageBitmap(), "Foto da nota", Modifier.fillMaxWidth(), contentScale = ContentScale.Fit) else Text("Não achei mais essa foto no celular.") },
        )
    }
}

@Composable
private fun MiniaturaDaNota(caminho: String, abrir: () -> Unit) {
    val mini = remember(caminho) { miniatura(caminho, 160) }
    Row(
        Modifier.clickable(role = Role.Button, onClickLabel = "Ver a foto da nota", onClick = abrir).heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (mini != null) Image(mini.asImageBitmap(), null, Modifier.size(48.dp), contentScale = ContentScale.Crop)
        Text("Foto da nota", style = body(15, DarkOrange, FontWeight.SemiBold))
    }
}
