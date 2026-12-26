package com.painkke.rodae

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.LocalDate
import kotlin.math.roundToInt

/*
 * A aba Revisão. "Peças" mostra a moto com as peças em volta, cada uma com a barrinha do que falta;
 * "Estrada" mostra o que vem pela frente, em km e em dias. As regras ficam em Cuidados.kt.
 */

@Composable
fun TelaRevisao(
    moto: Moto,
    cor: CorMoto,
    itens: List<ItemRevisao>,
    manutencoes: List<Manutencao>,
    abastecimentos: List<Abastecimento>,
    proxima: ResumoPlano?,
    registrar: (Manutencao, List<ItemRevisao>) -> Unit,
    salvarItens: (List<ItemRevisao>) -> Unit,
    mudarKm: (Int, Boolean) -> Unit,
    abrirPlano: (String) -> Unit,
    mudarMoto: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var versao by remember { mutableIntStateOf(0) }
    val hoje = LocalDate.now().toEpochDay()
    val tipo = EstiloMoto.tipo
    val respondeu = remember(versao) { store.revisaoMontada() }
    val perfil = remember(versao, tipo) { store.perfilAtual() }
    val cuidador = remember(versao) { store.loadCuidador() ?: Cuidador() }
    val geral = remember(versao, moto.kmAtual) { store.loadRevisaoGeral(moto.kmAtual) }
    val calibragem = remember(versao) { store.loadCalibragem() }
    val ritmo = remember(versao, manutencoes, abastecimentos, hoje) { store.ritmoAtual(hoje) }
    val agenda = remember(moto.kmAtual, ritmo, hoje, proxima) {
        Agenda(moto.kmAtual, ritmo, hoje, proxima?.let { viagemMarcada(it.id, it.titulo, it.saida, it.km) }?.takeIf { it.dia >= hoje })
    }
    val leituras = remember(versao, moto.kmAtual, hoje) { store.loadKms() }
    val d = DadosDaRevisao(
        moto, cor, itens, manutencoes, abastecimentos, store, respondeu, perfil, cuidador, geral, calibragem, agenda, leituras, mudarKm,
        registrar, salvarItens, { versao++ }, abrirPlano, mudarMoto,
    )

    BackHandler(Oficina.tela != TelaRev.INICIO) { Oficina.voltar() }
    val tela = Oficina.tela
    val assunto = Oficina.assunto
    key(tela, assunto) {
        when (tela) {
            TelaRev.INICIO -> if (Oficina.estrada) AbaEstrada(d) else AbaPecas(d)
            TelaRev.FICHA -> FichaDaPeca(d, assunto)
            TelaRev.HISTORICO -> TelaHistorico(d)
            TelaRev.MOTO -> TelaSuaMoto(d)
            TelaRev.PRAZOS -> TelaPrazos(d)
            TelaRev.PRAZO_OLEO -> TelaPrazoDoOleo(d)
            TelaRev.QUEM -> TelaQuemCuida(d)
            TelaRev.ACERTAR -> TelaAcertar(d)
            TelaRev.GERAL -> TelaRevisaoGeral(d)
            TelaRev.LISTA -> TelaListaPronta(d)
            TelaRev.REGISTRAR -> TelaRegistrar(d, assunto)
            TelaRev.CONFERIR -> TelaConferir(d)
            TelaRev.PAINEL -> TelaPainel(d)
            TelaRev.PROGRESSO -> TelaProgresso(d)
        }
    }
}

/** Peças ou Estrada, no alto das duas. */
@Composable
private fun Alternador() {
    Row(Modifier.clip(FormaPixel).background(Color(0xFF26354B)).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf("Peças" to false, "Estrada" to true).forEach { (nome, valor) ->
            val on = Oficina.estrada == valor
            Box(
                Modifier.clip(FormaPixel).background(if (on) PapelClaro else Color.Transparent)
                    .clickable(role = Role.Tab) { Oficina.estrada = valor }.semantics { selected = on }.heightIn(min = 42.dp).padding(horizontal = 13.dp),
                contentAlignment = Alignment.Center,
            ) { Text(nome, style = body(15, if (on) Navy else Cream, if (on) FontWeight.Bold else FontWeight.SemiBold), maxLines = 1) }
        }
    }
}

// ---------- Peças ----------

@Composable
private fun AbaPecas(d: DadosDaRevisao) {
    val ordem = remember(d.itens, d.agenda) { emOrdem(d.itens, d.agenda) }
    val item = d.itens.firstOrNull { it.id == Oficina.escolhida } ?: ordem.first()
    var fazendo by remember { mutableStateOf<ItemRevisao?>(null) }
    var contando by remember { mutableStateOf<ItemRevisao?>(null) }
    val rolagem = rememberScrollState()
    val escopo = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().background(Fundo).verticalScroll(rolagem)) {
        CenaDasPecas(d, item.id)
        Column(
            Modifier.fillMaxWidth().subir(8.dp).background(Fundo, FormaFolha).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val semContar = d.itens.count { it.saber == Saber.FALTA }
            if (!d.respondeu) CartaoMontar()
            else if (semContar > 0) {
                FaixaIr(
                    if (semContar == 1) "Falta contar 1 peça" else "Falta contar $semContar peças", "Quando foi a última vez de cada uma", { Oficina.ir(TelaRev.ACERTAR) }, fundo = CartaoEscuro,
                ) { Icone(IC_LISTA, Yellow) }
            }
            CartaoDoKm(d)
            PainelDaPeca(d, item, fazer = { fazendo = item }, contar = { contando = item })
            pioraNoConsumo(d.abastecimentos)?.let { q ->
                Recado("Consumo piorou ${fmt(q * 100, 0)}% no último tanque. Vale olhar calibragem dos pneus, freios presos e filtro de ar.")
            }
            TodasAsPecas(d, ordem) { i -> Oficina.escolhida = i.id; escopo.launch { rolagem.animateScrollTo(0) } }
            FaixaConferir(d)
            CartaoDaRevisao(d)
            Atalhos(d)
        }
    }
    fazendo?.let { JanelaServico(d, it) { fazendo = null } }
    contando?.let { JanelaContar(d, it) { contando = null } }
}

private fun estadoEmPalavras(e: Estado) = when (e) {
    Estado.OK -> "em dia"
    Estado.PERTO -> "está perto da hora"
    Estado.OLHAR -> "olhar o nível"
    Estado.AGORA -> "fazer agora"
    Estado.FALTA_CONTAR -> "falta contar a última vez"
}

/** A moto no meio da oficina e as peças dela em volta. Tocar numa peça escolhe. */
@Composable
private fun CenaDasPecas(d: DadosDaRevisao, escolhida: String) {
    val tipo = EstiloMoto.tipo
    val porId = d.itens.associateBy { it.id }
    val (esq, dir) = remember(d.itens.map { it.id }) { ladosDasPecas(d.itens.map { it.id }) }
    val linhas = maxOf(esq.size, dir.size)
    fun vaga(id: String): Vaga {
        val i = porId.getValue(id)
        val e = d.estado(i)
        return Vaga(arteDaPeca(id, d.perfil), gomos(i.vida(d.km, d.hoje), e), e)
    }
    val lugar = if (escolhida in esq) 0 to esq.indexOf(escolhida) else 1 to dir.indexOf(escolhida)
    val chave = listOf(tipo, d.cor.id, escolhida, d.itens.map { vaga(it.id).let { v -> Triple(v.arte, v.gomos, v.estado) } })
    CenaPixel(
        CenaPecas.alt(linhas), "Sua moto na oficina, com as peças dela em volta", chave, topoLivre = CenaPecas.TOPO - 1,
        pintar = { context ->
            montarPecas(
                fundoDasPecas(context, tipo, d.cor, linhas), linhas, esq.map(::vaga), dir.map(::vaga), lugar, pontosDaMoto(tipo.id)[escolhida],
            ) { ArtesDasPecas.pixels(context, it) }
        },
    ) { esc, dx, dy ->
        val dens = LocalDensity.current
        fun lado(n: Int): Dp = with(dens) { (n * esc).toDp() }
        // A letra acompanha o tamanho do desenho, para o nome sempre caber embaixo da vaga
        val letra = with(dens) { (7.4f * esc).toSp() }
        TituloEscuro("Revisão", null) { Alternador() }
        listOf(esq to CenaPecas.ESQ, dir to CenaPecas.DIR).forEach { (ids, x) ->
            ids.forEachIndexed { i, id ->
                val e = d.estado(porId.getValue(id))
                val on = id == escolhida
                val tinta = when (e) { Estado.AGORA -> Color(0xFFFFB48A); Estado.PERTO, Estado.OLHAR, Estado.FALTA_CONTAR -> Yellow; Estado.OK -> if (on) Cream else Color(0xFFE3EAF2) }
                Box(
                    Modifier.offset { IntOffset((x - 3) * esc + dx, (CenaPecas.TOPO - 1 + i * CenaPecas.PASSO) * esc + dy) }.size(lado(36), lado(CenaPecas.PASSO))
                        .clickable(role = Role.Button, onClickLabel = "Ver esta peça") { Oficina.escolhida = id }
                        .semantics { contentDescription = "${peca(id).nome}, ${estadoEmPalavras(e)}"; selected = on },
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    TextoJusto(peca(id).curto, TextStyle(fontFamily = Barlow, fontWeight = if (on || e != Estado.OK) FontWeight.Bold else FontWeight.SemiBold, fontSize = letra, color = tinta), Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** A peça escolhida: como ela está, o botão certo e o caminho para a ficha. */
@Composable
private fun PainelDaPeca(d: DadosDaRevisao, i: ItemRevisao, fazer: () -> Unit, contar: () -> Unit) {
    val e = d.estado(i)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(peca(i.id).nome, style = pixel(28), modifier = Modifier.weight(1f))
                if (i.temNivel) EtiquetaDoNivel(i, d) else EtiquetaDoEstado(e)
            }
            if (i.temNivel && !i.mandaOTempo(d.km, d.hoje)) CaminhoDoNivel(i, d) else Caminho(d.andamento(i))
            Text(i.explicacao(d.agenda), style = body(15, Slate))
            naGarantia(i.id, d.manutencoes, d.hoje)?.let { TextoDaGarantia(it) }
        }
        if (e == Estado.OLHAR) BotoesDoNivel(i, d)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (e == Estado.FALTA_CONTAR) PixelButton("Contar", contar, Modifier.weight(1f)) else PixelButton(i.servico.botao, fazer, Modifier.weight(1f), bg = if (e == Estado.OLHAR) Areia else Orange)
            PixelButton("Como fazer", { Oficina.ir(TelaRev.FICHA, i.id) }, Modifier.weight(1f), bg = Areia)
        }
    }
}

/** "Na garantia do Zé até 05/04/2027." */
@Composable
fun TextoDaGarantia(m: Manutencao) {
    val quem = if (m.porQuem.isEmpty()) "Serviço na garantia" else "Na garantia com ${m.porQuem}"
    Text("$quem até ${dataBr(m.garantia)}.", style = body(14, Green, FontWeight.SemiBold))
}

/** Aparece até a pessoa contar como é a moto dela. */
@Composable
private fun CartaoMontar() {
    Column(Modifier.fillMaxWidth().background(CartaoEscuro, FormaPixel).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Monte a revisão da sua moto", style = pixel(22, Cream))
        Text("São umas perguntas rápidas: como ela é, quem cuida dela e quando foi a última vez de cada cuidado.", style = body(15, Color(0xFFC9D4E2)))
        PixelButton("Começar", { Oficina.montando = true; Oficina.ir(TelaRev.MOTO) })
    }
}

/** A conferência antes de viajar, ou antes de sair, quando não tem viagem marcada. */
@Composable
private fun FaixaConferir(d: DadosDaRevisao) {
    val v = d.agenda.viagem
    // A conferência vale por dois dias: depois disso a moto já rodou, e é para olhar de novo
    val feita = remember(d.hoje, v) { d.store.loadConferencia()?.takeIf { d.hoje - it.dia in 0..2 } }
    val quando = when (feita?.dia) { null -> ""; d.hoje -> " hoje"; d.hoje - 1 -> " ontem"; else -> " anteontem" }
    val titulo = when {
        feita != null && feita.falta.isEmpty() -> "Moto conferida$quando"
        feita != null -> "Conferida$quando: falta ${plural(feita.falta.size.toLong(), "cuidado", "cuidados")}"
        v != null -> "Conferir a moto antes da viagem"
        else -> "Conferir a moto antes de sair"
    }
    val detalhe = if (v != null) "${fmtDia(v.saida)}, ${fmtHora(v.saida)}, ${v.origem} a ${v.destino}" else "Óleo, pneus, freios e luzes, passo a passo"
    FaixaIr(titulo, detalhe, { Oficina.ir(TelaRev.CONFERIR) }) { Icone(if (v != null) IC_MAPA else IC_ESCUDO, if (feita != null && feita.falta.isEmpty()) Green else DarkOrange) }
}

/** A próxima revisão geral e quem cuida dela. */
@Composable
private fun CartaoDaRevisao(d: DadosDaRevisao) {
    val falta = d.geral.proxima - d.km
    val quanto = if (falta > 0) "faltam ${fmtInt(falta)} km" else "passou ${fmtInt(-falta)} km"
    FaixaIr("Revisão dos ${fmtInt(d.geral.proxima)}", "$quanto, ${d.cuidador.onde}", { Oficina.ir(TelaRev.GERAL) }) { ArteDaPeca(arteDeQuem(d.cuidador.quem)) }
}

fun arteDeQuem(q: QuemCuida) = when (q) { QuemCuida.MECANICO -> "mecanico"; QuemCuida.CONCESSIONARIA -> "loja"; QuemCuida.EU -> "ferramentas" }

@Composable
private fun Atalhos(d: DadosDaRevisao) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        BotaoIcone(IC_LISTA, "Registrar", { Oficina.registrar(emptySet()) }, Modifier.weight(1f))
        BotaoIcone(IC_DIARIO, "Histórico", { Oficina.ir(TelaRev.HISTORICO) }, Modifier.weight(1f))
        BotaoIcone(IC_SINO, "Prazos", { Oficina.ir(TelaRev.PRAZOS) }, Modifier.weight(1f))
        BotaoIcone(IC_MOTO, "Sua moto", { Oficina.ir(TelaRev.MOTO) }, Modifier.weight(1f))
    }
}

// ---------- Janelas ----------

/** Quem fez o serviço: três botões. Tocar de novo no marcado desmarca. */
@Composable
fun EscolherQuem(c: Cuidador, quem: String, mudar: (String) -> Unit) {
    val nomes = listOf(QuemCuida.EU to "Eu mesmo", QuemCuida.MECANICO to c.chamado.ifEmpty { "Mecânico" }, QuemCuida.CONCESSIONARIA to "Concessionária")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Quem fez?", style = body(16, Tinta, FontWeight.Bold))
        nomes.chunked(2).forEach { linha ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                linha.forEach { (q, nome) -> Opcao(nome, quem == q.id, Modifier.weight(1f)) { mudar(if (quem == q.id) "" else q.id) } }
            }
        }
    }
}

/** Registra os serviços [feitos], guarda quem fez e avisa na tela. */
fun concluirServico(
    context: android.content.Context, d: DadosDaRevisao, feitos: Set<String>, km: Int, valor: Double, quem: String,
    data: Long = System.currentTimeMillis(), garantia: Long = 0L, foto: String = "", geral: Int = 0,
) {
    val (m, novos) = registrarServico(d.itens, feitos, km, valor, data)
    val nome = if (quem == QuemCuida.MECANICO.id) d.cuidador.chamado else ""
    d.registrar(m.copy(quem = quem, nome = nome, garantia = garantia, foto = foto, geral = geral), novos)
    val oque = when { geral > 0 -> "Revisão dos ${fmtInt(geral)} registrada"; feitos.size == 1 -> "${nomeDoFeito(feitos.first())} registrada"; else -> "${feitos.size} serviços registrados" }
    Toast.makeText(context, "$oque com ${fmtInt(km)} km", Toast.LENGTH_SHORT).show()
}

/** Tocar em "Lubrifiquei" abre com o serviço pronto para registrar. */
@Composable
fun JanelaServico(d: DadosDaRevisao, i: ItemRevisao, fechar: () -> Unit) {
    val context = LocalContext.current
    val soCalibrar = i.id == "calibragem"
    val ultimo = d.manutencoes.filter { m -> m.itens.any { pecaDoFeito(it) == i.id } }.maxOfOrNull { it.km }
    var trocou by remember { mutableStateOf(false) }
    var kmTxt by remember { mutableStateOf(d.km.toString()) }
    var valorTxt by remember { mutableStateOf("") }
    var quem by remember { mutableStateOf(if (soCalibrar || i.id == "corrente") QuemCuida.EU.id else d.cuidador.quem.id) }
    var erro by remember { mutableStateOf<String?>(null) }
    val portao = rememberPortaoDoKm()
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(i.servico.pergunta, style = pixel(22)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (i.id == "freio") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Opcao("Só olhei", !trocou, Modifier.weight(1f)) { trocou = false }
                        Opcao("Troquei ${oqueTrocaNoFreio(d.perfil)}", trocou, Modifier.weight(1f)) { trocou = true }
                    }
                }
                naGarantia(i.id, d.manutencoes, d.hoje)?.let { TextoDaGarantia(it) }
                if (!soCalibrar) {
                    Campo("Km na hora", kmTxt, { kmTxt = it; erro = null }, KeyboardType.Number, "km")
                    Campo("Quanto gastou (opcional)", valorTxt, { valorTxt = it }, KeyboardType.Decimal, "R$")
                    EscolherQuem(d.cuidador, quem) { quem = it }
                } else if (d.calibragem.anotada) Text("A pressão certa é ${d.calibragem.texto}.", style = body(15))
                parseInt(kmTxt)?.let { Text(proximaVez(i, it, d), style = body(15, Tinta, FontWeight.SemiBold)) }
                erro?.let { Text(it, style = body(14, DarkOrange)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val km = parseInt(kmTxt)
                when {
                    km == null -> erro = "Informe o km."
                    ultimo != null && km < ultimo -> erro = "O último registro foi com ${fmtInt(ultimo)} km. Confira o número."
                    else -> portao.passar(km, d.km, d.store.diasSemKm()) { certo ->
                        concluirServico(context, d, setOf(if (i.id == "freio" && !trocou) "freio_ok" else i.id), certo, parseNum(valorTxt) ?: 0.0, quem)
                        fechar()
                    }
                }
            }) { Text("Registrar") }
        },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

/** "A próxima fica para 7.802 km ou 23/12/2027." */
private fun proximaVez(i: ItemRevisao, km: Int, d: DadosDaRevisao): String {
    val partes = listOfNotNull(if (i.intervalo > 0) "${fmtInt(km + i.intervalo)} km" else null, if (i.dias > 0) dataBr(d.hoje + i.dias) else null)
    return if (partes.isEmpty()) "" else "A próxima fica para ${partes.joinToString(" ou ")}."
}

/** Pergunta quando foi a última vez de uma peça só. */
@Composable
fun JanelaContar(d: DadosDaRevisao, i: ItemRevisao, fechar: () -> Unit) {
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(i.servico.quando, style = pixel(22)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PerguntaQuando(i, d.agenda) { d.trocarItem(it); fechar() }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

/** As respostas de "quando foi a última vez?". Quem sabe o km digita. */
@Composable
fun PerguntaQuando(i: ItemRevisao, ag: Agenda, responder: (ItemRevisao) -> Unit) {
    var digitando by remember(i.id) { mutableStateOf(false) }
    var txt by remember(i.id) { mutableStateOf("") }
    var erro by remember(i.id) { mutableStateOf<String?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
        opcoesDeQuando(i).forEach { q ->
            if (q == QuandoFoi.SEI && digitando) {
                Campo("Com quantos km foi", txt, { txt = it; erro = null }, KeyboardType.Number, "km")
                erro?.let { Text(it, style = body(14, DarkOrange)) }
                PixelButton("Pronto", {
                    val km = parseInt(txt)
                    if (km == null || km < 0 || km > ag.km) erro = "Digite um km até ${fmtInt(ag.km)}, que é o de hoje." else responder(i.contada(q, ag, km))
                })
            } else {
                Row(
                    Modifier.fillMaxWidth().clip(FormaPixel).background(Areia).clickable(role = Role.Button) { if (q == QuandoFoi.SEI) digitando = true else responder(i.contada(q, ag)) }
                        .heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(q.texto, style = body(17, Tinta, FontWeight.Bold), modifier = Modifier.weight(1f))
                    if (q.detalhe.isNotEmpty()) Text(q.detalhe, style = body(14, Slate))
                }
            }
        }
    }
}

// ---------- Estrada ----------

private val LARG_ESTRADA = 96.dp

@Composable
private fun AbaEstrada(d: DadosDaRevisao) {
    val ag = d.agenda
    val marcos = remember(d.itens, ag, d.geral) { estradaDaRevisao(d.itens, ag, d.geral.proxima) }
    val contar = d.itens.filter { it.saber == Saber.FALTA && it.id != "calibragem" }
    var fazendo by remember { mutableStateOf<ItemRevisao?>(null) }
    var ritmo by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Fundo).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().background(Topo).padding(bottom = 22.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            TituloEscuro("Revisão", null) { Alternador() }
            Text(
                if (ag.ritmo > 0) "${fmtInt(ag.km)} km, rodando uns ${fmtInt(ag.ritmo.roundToInt())} km por dia" else "${fmtInt(ag.km)} km. Toque para contar quanto você roda por dia.",
                style = body(15, if (ag.ritmo > 0) Color(0xFFC9D4E2) else Yellow),
                modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Mudar quantos km por dia") { ritmo = true }.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        Box(Modifier.fillMaxWidth().subir(8.dp).clip(FormaFolha).background(Fundo)) {
            DesenhoDaEstrada(Modifier.matchParentSize())
            Column(Modifier.fillMaxWidth().padding(end = 16.dp, top = 14.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                marcos.forEach { m ->
                    when (m) {
                        is Marco.Agora -> NaEstrada(null) { CartaoAgora(m.itens, d) { fazendo = it } }
                        is Marco.Viagem -> NaEstrada(null, trecho = true, primeiro = m === marcos.first()) { CartaoDaViagem(m) }
                        is Marco.Cuidados -> NaEstrada(m.km) { CartaoDeCuidados(m, d) }
                        is Marco.Geral -> NaEstrada(m.km) {
                            CartaoClaro(arteDeQuem(d.cuidador.quem), m.dia?.let { quando(it, ag.hoje) } ?: "em ${fmtInt(m.km - ag.km)} km", "Revisão dos ${fmtInt(m.km)}", d.cuidador.onde, seta = true) { Oficina.ir(TelaRev.GERAL) }
                        }
                    }
                }
                Column(Modifier.padding(start = LARG_ESTRADA), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (contar.isNotEmpty()) {
                        Text("${contar.joinToString(", ") { nomeNoMeio(it.id) }.replaceFirstChar(Char::uppercase)}: conte quando foi a última vez para aparecer aqui.", style = body(14, Slate))
                        BotaoCurto("Contar", { Oficina.ir(TelaRev.ACERTAR) }, fundo = Areia)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PixelButton("Registrar", { Oficina.registrar(emptySet()) }, Modifier.weight(1f), bg = Areia)
                        PixelButton("Histórico", { Oficina.ir(TelaRev.HISTORICO) }, Modifier.weight(1f), bg = Areia)
                    }
                }
            }
        }
    }
    fazendo?.let { JanelaServico(d, it) { fazendo = null } }
    if (ritmo) JanelaRitmo(d) { ritmo = false }
}

/** O asfalto visto de cima, com a moto no começo. Repete o desenho até o fim da lista. */
@Composable
private fun DesenhoDaEstrada(modifier: Modifier) {
    val context = LocalContext.current
    val noite = Tema.escuro
    val chao = remember(noite) {
        val (px, w, h) = pixelsDoRecurso(context, R.drawable.estrada_revisao)
        if (noite) for (k in px.indices) if ((px[k] ushr 24) > 0) px[k] = misturar(px[k], 0xFF121A29.toInt(), 0.35f)
        imagemDePixels(px, w, h)
    }
    val moto = remember {
        val w = MOTO_DE_CIMA[0].length
        val cores = mapOf('k' to 0x12161F, 'r' to 0xFF4A3D, 'G' to 0x5F6B7E, 'b' to 0x2B56A8, 'o' to 0xF2722B, 'O' to 0xB94A16, 'w' to 0xFFD9B8, 'B' to 0x1C327A, 'S' to 0xC5CCD6, 'y' to 0xFFF3C4)
            .mapValues { it.value or (0xFF shl 24) }
        val px = IntArray(w * MOTO_DE_CIMA.size)
        carimbar(px, w, MOTO_DE_CIMA.size, MOTO_DE_CIMA, cores, 0, 0)
        imagemDePixels(px, w, MOTO_DE_CIMA.size)
    }
    Canvas(modifier) {
        val p = 2.dp.toPx().roundToInt().coerceAtLeast(1)
        val x = 16.dp.roundToPx()
        var y = 0
        while (y < size.height) { imagemPixel(chao, p, x, y); y += chao.height * p }
        imagemPixel(moto, p, x + 8 * p, 6 * p)
    }
}

/** Uma parada na estrada: a placa do km (se tiver) à esquerda e o cartão à direita. */
@Composable
private fun NaEstrada(km: Int?, trecho: Boolean = false, primeiro: Boolean = false, cartao: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth()) {
        if (trecho) {
            // O pedaço laranja no meio do asfalto é a viagem
            Box(Modifier.matchParentSize()) {
                Canvas(Modifier.matchParentSize()) {
                    val p = 2.dp.toPx().roundToInt().coerceAtLeast(1).toFloat()
                    val x = 16.dp.roundToPx() + 13 * p
                    // Sendo a primeira da lista, começa depois da motinho, para não passar por cima dela
                    val y = if (primeiro) 18 * p else 0f
                    drawRect(Navy, androidx.compose.ui.geometry.Offset(x, y), androidx.compose.ui.geometry.Size(4 * p, size.height - y))
                    drawRect(Orange, androidx.compose.ui.geometry.Offset(x + p, y + p), androidx.compose.ui.geometry.Size(2 * p, size.height - y - 2 * p))
                }
            }
        }
        Box(Modifier.offset(x = 76.dp, y = 24.dp).size(20.dp, 4.dp).background(if (Tema.escuro) Slate else Navy))
        if (km != null) {
            Column(
                Modifier.offset(x = 8.dp, y = 6.dp).width(76.dp).background(VerdePlaca, FormaPixel).padding(top = 3.dp, bottom = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("km", style = body(12, Color.White, FontWeight.Bold), maxLines = 1)
                TextoJusto(fmtInt(km), pixel(18, Color.White), Modifier.fillMaxWidth())
            }
        }
        Box(Modifier.fillMaxWidth().padding(start = LARG_ESTRADA).heightIn(min = 60.dp)) { cartao() }
    }
}

/** O que já passou da hora. Um só ganha o botão grande; vários viram uma lista. */
@Composable
private fun CartaoAgora(itens: List<ItemRevisao>, d: DadosDaRevisao, fazer: (ItemRevisao) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Orange, FormaPixel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val um = itens.singleOrNull()
        if (um == null) Text("Agora, ${itens.size} cuidados", style = body(15, Navy, FontWeight.Bold))
        itens.take(4).forEach { i ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.background(PapelClaro, FormaPixel).padding(4.dp)) { ArteDaPeca(arteDaPeca(i.id, d.perfil), if (um != null) 48.dp else 40.dp) }
                Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Ver a ficha") { Oficina.ir(TelaRev.FICHA, i.id) }) {
                    if (um != null) {
                        Text(if (d.estado(i) == Estado.OLHAR) "Agora, com ${fmtInt(d.km - i.ultima)} km rodados" else "Agora, ${i.situacao(d.km, d.hoje).removeSuffix(" do prazo")}", style = body(14, Navy, FontWeight.Bold))
                        Text(i.fazerAgora(d.km, d.hoje), style = pixel(21, Navy))
                    } else {
                        Text(i.fazerAgora(d.km, d.hoje), style = body(16, Navy, FontWeight.Bold))
                        Text(if (d.estado(i) == Estado.OLHAR) "rodou ${fmtInt(d.km - i.ultima)} km" else i.situacao(d.km, d.hoje), style = body(14, Navy))
                    }
                }
                if (um == null) BotaoCurto(if (d.estado(i) == Estado.OLHAR) "Ver" else "Fiz", { if (d.estado(i) == Estado.OLHAR) Oficina.ir(TelaRev.FICHA, i.id) else fazer(i) }, fundo = Navy, tinta = Cream)
            }
        }
        if (itens.size > 4) Text("e mais ${itens.size - 4}, em Peças", style = body(14, Navy, FontWeight.SemiBold))
        if (um != null) BotaoCurto(if (d.estado(um) == Estado.OLHAR) "Olhar agora" else um.servico.botao, { if (d.estado(um) == Estado.OLHAR) Oficina.ir(TelaRev.FICHA, um.id) else fazer(um) }, Modifier.fillMaxWidth(), fundo = Navy, tinta = Cream)
    }
}

@Composable
private fun CartaoDaViagem(m: Marco.Viagem) {
    val v = m.viagem
    Row(
        Modifier.fillMaxWidth().clip(FormaPixel).background(CartaoEscuro).clickable(role = Role.Button, onClickLabel = "Conferir a moto") { Oficina.ir(TelaRev.CONFERIR) }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Viagem, ${fmtDia(v.saida).lowercase()}", style = body(14, Yellow, FontWeight.SemiBold))
            TextoRota(v.origem, v.destino, pixel(21, Cream))
            Text("${fmtInt(v.km)} km${if (v.idaEVolta) ", ida e volta" else ""}.", style = body(14, Color(0xFFC9D4E2)))
            Text(m.recado, style = body(14, if (m.alerta) Color(0xFFFFB48A) else Color(0xFFC9D4E2), if (m.alerta) FontWeight.Bold else FontWeight.Normal))
        }
        Icone(SETA_IR, Yellow, 20.dp)
    }
}

/** O nome da peça no meio de uma frase: "óleo", "filtro de ar". */
private fun nomeNoMeio(id: String): String = when (id) {
    "oleo" -> "óleo"
    "relacao" -> "kit relação"
    "freio" -> "freios"
    else -> peca(id).nome.replaceFirstChar(Char::lowercase)
}

@Composable
private fun CartaoDeCuidados(m: Marco.Cuidados, d: DadosDaRevisao) {
    val nomes = m.itens.map { nomeNoMeio(it.id) }
    val titulo = when (nomes.size) {
        1 -> m.itens[0].servico.fazer
        2 -> "${nomes[0]} e ${nomes[1]}"
        3 -> "${nomes[0]}, ${nomes[1]} e ${nomes[2]}"
        else -> "${nomes[0]}, ${nomes[1]} e mais ${nomes.size - 2}"
    }.replaceFirstChar(Char::uppercase)
    val dia = m.dia?.let { quando(it, d.hoje) }
    val quandoE = when (m.lugar) {
        Marco.Lugar.ANTES_DA_VIAGEM -> "antes da viagem"
        Marco.Lugar.NA_VIAGEM -> "no meio da viagem"
        Marco.Lugar.DEPOIS_DA_VIAGEM -> listOfNotNull(dia, "depois da viagem").joinToString(", ")
        Marco.Lugar.NORMAL -> dia ?: "em ${fmtInt(m.km - d.km)} km"
    }
    CartaoClaro(arteDaPeca(m.itens[0].id, d.perfil), quandoE, titulo, if (m.itens.size > 1) (if (m.itens.size == 2) "as duas coisas numa parada só" else "tudo numa parada só") else "") {
        if (m.itens.size == 1) Oficina.ir(TelaRev.FICHA, m.itens[0].id) else Oficina.registrar(m.itens.map { it.id }.toSet())
    }
}

@Composable
private fun CartaoClaro(arte: String, quando: String, titulo: String, detalhe: String, seta: Boolean = false, tocar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(FormaPixel).background(Areia).clickable(role = Role.Button, onClick = tocar).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        ArteDaPeca(arte)
        Column(Modifier.weight(1f)) {
            Text(quando, style = body(14, DarkOrange, FontWeight.SemiBold))
            Text(titulo, style = pixel(20))
            if (detalhe.isNotEmpty()) Text(detalhe, style = body(14, Slate))
        }
        if (seta) Icone(SETA_IR, DarkOrange, 20.dp)
    }
}
