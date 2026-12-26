package com.painkke.rodae

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/*
 * O que a pessoa conta para a revisão servir na moto dela: como ela é, os prazos do manual,
 * quem cuida e quando foi a última vez de cada cuidado.
 */

// ---------- Como é a moto ----------

@Composable
fun TelaSuaMoto(d: DadosDaRevisao) {
    var p by remember { mutableStateOf(d.perfil) }
    val tipo = EstiloMoto.tipo
    TelaComFolha(
        alto = {
            CenaPixel(Cena.OFICINA_ALT, "Sua moto na oficina", listOf(tipo, d.cor.id), corte = 118, pintar = { c ->
                cenaComMoto(c, R.drawable.oficina_dia, tipo, d.cor) { f, m, w, h -> montarRetrato(f, m, w, h) }
            }) { _, _, _ -> TituloEscuro("Sua moto", Oficina::voltar) }
        },
        rodape = {
            PixelButton(if (Oficina.montando) "Continuar" else "Pronto", {
                d.store.savePerfil(p)
                d.store.salvarTexto("perfilDoCadastro", "")
                d.salvarItens(d.store.loadItens(d.moto))
                d.mudou()
                if (Oficina.montando) Oficina.ir(TelaRev.QUEM) else Oficina.voltar()
            })
        },
    ) {
        Text(if (d.respondeu) "As peças da revisão saem daqui." else "As peças da revisão saem daqui. Já vem marcado o mais comum numa ${tipo.nome.lowercase()}, é só conferir.", style = body(15, Slate))
        Pergunta("Transmissão") {
            Transmissao.values().forEach { t -> Opcao(t.nome, p.transmissao == t, Modifier.weight(1f)) { p = p.copy(transmissao = t) } }
        }
        Pergunta("Freio da frente") {
            Opcao("Disco", p.discoFrente, Modifier.weight(1f)) { p = p.copy(discoFrente = true) }
            Opcao("Tambor", !p.discoFrente, Modifier.weight(1f)) { p = p.copy(discoFrente = false) }
        }
        Pergunta("Freio de trás") {
            Opcao("Disco", p.discoTras, Modifier.weight(1f)) { p = p.copy(discoTras = true) }
            Opcao("Tambor", !p.discoTras, Modifier.weight(1f)) { p = p.copy(discoTras = false) }
        }
        Pergunta("Motor") {
            Opcao("Esfria no ar", !p.radiador, Modifier.weight(1f)) { p = p.copy(radiador = false) }
            Opcao("Tem radiador", p.radiador, Modifier.weight(1f)) { p = p.copy(radiador = true) }
        }
        Pergunta("Embreagem") {
            Opcao("Com manete", p.manete, Modifier.weight(1f)) { p = p.copy(manete = true) }
            Opcao("Automática", !p.manete, Modifier.weight(1f)) { p = p.copy(manete = false) }
        }
        TextButton(onClick = d.mudarMoto) { Text("Mudar o tipo, a cor ou o modelo da moto", style = body(15, DarkOrange, FontWeight.SemiBold)) }
    }
}

@Composable
private fun Pergunta(texto: String, opcoes: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(texto, style = body(16, Tinta, FontWeight.Bold))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), content = opcoes)
    }
}

// ---------- Prazos ----------

@Composable
fun TelaPrazos(d: DadosDaRevisao) {
    var mudando by remember { mutableStateOf<ItemRevisao?>(null) }
    var escolhendo by remember { mutableStateOf(false) }
    var geral by remember { mutableStateOf(false) }
    var ritmo by remember { mutableStateOf(false) }
    TelaComFolha(
        alto = { AltoEscuro("Prazos da sua moto", "Abra o manual na tabela de manutenção e copie o que tiver. O que ficar sem anotar usa a sugestão do app.") },
        rodape = {
            PixelButton("Escolher outras peças", { escolhendo = true }, bg = Areia)
            PixelButton("Pronto", Oficina::voltar)
        },
    ) {
        Column {
            d.itens.forEach { i ->
                val calibrada = i.id == "calibragem" && d.calibragem.anotada
                val manual = i.origem != Origem.SUGESTAO || calibrada
                LinhaDePeca(
                    arteDaPeca(i.id, d.perfil), i.nome, listOfNotNull(if (calibrada) d.calibragem.texto else null, i.prazoPorExtenso(), i.nota.ifBlank { null }).joinToString("; "),
                    tocar = { if (i.id == "oleo") Oficina.ir(TelaRev.PRAZO_OLEO) else mudando = i }, acao = "Mudar o prazo", forte = manual,
                ) { TagDoPrazo(if (calibrada && i.origem == Origem.SUGESTAO) Origem.MANUAL else i.origem) }
            }
            LinhaDePeca(
                arteDeQuem(d.cuidador.quem), "Revisão geral", "a cada ${fmtInt(d.geral.cada)} km. A próxima é a dos ${fmtInt(d.geral.proxima)}", tocar = { geral = true }, acao = "Mudar a revisão geral",
            ) { Icone(SETA_IR, DarkOrange, 20.dp) }
            LinhaDePeca(
                "pneu", "Quanto você roda", if (d.agenda.ritmo > 0) "uns ${fmtInt(d.agenda.ritmo.roundToInt())} km por dia" else "conte para o app dizer as datas", tocar = { ritmo = true }, acao = "Mudar quantos km por dia",
            ) { Icone(SETA_IR, DarkOrange, 20.dp) }
        }
    }
    mudando?.let { i -> if (i.id == "calibragem") JanelaCalibragem(d, i) { mudando = null } else JanelaPrazo(d, i) { mudando = null } }
    if (escolhendo) JanelaPecas(d) { escolhendo = false }
    if (geral) JanelaRevisaoCada(d) { geral = false }
    if (ritmo) JanelaRitmo(d) { ritmo = false }
}

@Composable
private fun TagDoPrazo(o: Origem) = when (o) {
    Origem.MANUAL -> Etiqueta(o.texto, VerdeCerto, Color.White)
    Origem.MEU -> Etiqueta("seu prazo", CartaoEscuro, Cream)
    Origem.SUGESTAO -> Etiqueta(o.texto, Areia, Tinta)
}

/** "Do manual" ou "Eu que decidi": de onde veio o prazo. */
@Composable
fun EscolherOrigem(o: Origem, mudar: (Origem) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("De onde veio esse prazo?", style = body(15, Tinta, FontWeight.Bold))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Opcao("Do manual", o == Origem.MANUAL, Modifier.weight(1f)) { mudar(Origem.MANUAL) }
            Opcao("Eu escolhi", o == Origem.MEU, Modifier.weight(1f)) { mudar(Origem.MEU) }
        }
    }
}

/** Meses digitados em dias: 12 meses são um ano certinho. */
fun mesesEmDias(m: Int) = if (m % 12 == 0) m / 12 * 365 else m * 30
fun diasEmMeses(dias: Int) = if (dias % 365 == 0) dias / 365 * 12 else (dias / 30f).roundToInt()

@Composable
fun JanelaPrazo(d: DadosDaRevisao, i: ItemRevisao, fechar: () -> Unit) {
    val p = peca(i.id)
    var km by remember { mutableStateOf(if (i.intervalo > 0) i.intervalo.toString() else "") }
    var meses by remember { mutableStateOf(if (i.dias > 0) diasEmMeses(i.dias).toString() else "") }
    var nota by remember { mutableStateOf(i.nota) }
    var origem by remember { mutableStateOf(if (i.origem == Origem.SUGESTAO) Origem.MANUAL else i.origem) }
    var erro by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(i.nome, style = pixel(22)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Preencha o que o manual pedir. Se tiver os dois, vale o que chegar primeiro.", style = body(14, Slate))
                Campo(i.servico.aCada, km, { km = it; erro = null }, KeyboardType.Number, "km")
                Campo("Ou a cada (meses)", meses, { meses = it; erro = null }, KeyboardType.Number, "meses")
                p.anotar?.let { Campo("$it (opcional)", nota, { nota = it }, KeyboardType.Text) }
                EscolherOrigem(origem) { origem = it }
                erro?.let { Text(it, style = body(14, DarkOrange)) }
                BotaoCurto("Voltar para a sugestão do app", {
                    d.trocarItem(i.copy(intervalo = if (i.id == "oleo") d.moto.intervaloOleo else p.km, dias = p.dias, origem = Origem.SUGESTAO)); fechar()
                }, fundo = Areia)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val k = parseInt(km) ?: 0
                val m = parseInt(meses) ?: 0
                when {
                    k <= 0 && m <= 0 -> erro = "Preencha os km ou os meses."
                    k > 200_000 || m > 120 -> erro = "Confira o número: ficou grande demais."
                    else -> { d.trocarItem(i.copy(intervalo = k.coerceAtLeast(0), dias = mesesEmDias(m.coerceAtLeast(0)), nota = nota.trim(), origem = origem)); fechar() }
                }
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

@Composable
fun JanelaCalibragem(d: DadosDaRevisao, i: ItemRevisao, fechar: () -> Unit) {
    fun t(n: Int) = if (n > 0) n.toString() else ""
    var frente by remember { mutableStateOf(t(d.calibragem.frente)) }
    var tras by remember { mutableStateOf(t(d.calibragem.tras)) }
    var garupa by remember { mutableStateOf(t(d.calibragem.garupa)) }
    var dias by remember { mutableStateOf(i.dias.toString()) }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text("Calibragem", style = pixel(22)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("A pressão está no manual e no adesivo da moto, em libras (psi).", style = body(14, Slate))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Campo("Na frente", frente, { frente = it }, KeyboardType.Number, "psi", Modifier.weight(1f))
                    Campo("Atrás", tras, { tras = it }, KeyboardType.Number, "psi", Modifier.weight(1f))
                }
                Campo("Atrás, com garupa (opcional)", garupa, { garupa = it }, KeyboardType.Number, "psi")
                Campo("Lembrar a cada", dias, { dias = it }, KeyboardType.Number, "dias")
            }
        },
        confirmButton = {
            TextButton(onClick = {
                fun psi(s: String) = (parseInt(s) ?: 0).coerceIn(0, 80)
                d.store.saveCalibragem(Calibragem(psi(frente), psi(tras), psi(garupa)))
                val n = (parseInt(dias) ?: i.dias).coerceIn(1, 90)
                if (n != i.dias) d.trocarItem(i.copy(dias = n, origem = Origem.MEU))
                d.mudou()
                fechar()
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

/** Quais peças ficam em volta da moto. */
@Composable
private fun JanelaPecas(d: DadosDaRevisao, fechar: () -> Unit) {
    val possiveis = remember { pecasPossiveis(d.perfil) }
    var marcadas by remember { mutableStateOf(d.itens.map { it.id }.toSet()) }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text("Peças da revisão", style = pixel(22)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("${marcadas.size} escolhidas. Cabem $MAX_PECAS em volta da moto.", style = body(14, if (marcadas.size == MAX_PECAS) DarkOrange else Slate))
                possiveis.forEach { id ->
                    val on = id in marcadas
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { if (on) { if (marcadas.size > 1) marcadas = marcadas - id } else if (marcadas.size < MAX_PECAS) marcadas = marcadas + id }
                            .semantics { selected = on }.heightIn(min = 52.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ArteDaPeca(arteDaPeca(id, d.perfil), 40.dp)
                        Text(peca(id).nome, style = body(16, Tinta, FontWeight.SemiBold), modifier = Modifier.weight(1f))
                        Marca(on, 26.dp)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                // Na ordem de sempre; igual às peças da moto, volta a acompanhar o perfil sozinho
                val ids = possiveis.filter { it in marcadas }
                d.store.savePecas(if (ids.toSet() == pecasPadrao(d.perfil).toSet()) emptyList() else ids)
                d.salvarItens(d.store.loadItens(d.moto))
                d.mudou()
                fechar()
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

@Composable
private fun JanelaRevisaoCada(d: DadosDaRevisao, fechar: () -> Unit) {
    var cada by remember { mutableStateOf(d.geral.cada.toString()) }
    var ultima by remember { mutableStateOf(d.geral.feita.toString()) }
    var erro by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text("Revisão geral", style = pixel(22)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("É a revisão da moto inteira. O manual traz a tabela; sem ele, o app sugere a cada ${fmtInt(REVISAO_CADA)} km.", style = body(14, Slate))
                Campo("Fazer a cada", cada, { cada = it; erro = null }, KeyboardType.Number, "km")
                Campo("A última foi a dos", ultima, { ultima = it; erro = null }, KeyboardType.Number, "km")
                val c = parseInt(cada) ?: 0
                val u = parseInt(ultima)
                if (c > 0 && u != null) Text("A próxima é a dos ${fmtInt(proximaRevisao(u, c))}.", style = body(15, Tinta, FontWeight.SemiBold))
                erro?.let { Text(it, style = body(14, DarkOrange)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val c = parseInt(cada) ?: 0
                val u = parseInt(ultima) ?: 0
                if (c < 500 || c > 100_000 || u < 0) erro = "Confira os números." else { d.store.saveRevisaoGeral(PlanoDeRevisao(c, u)); d.mudou(); fechar() }
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

private val RITMOS = listOf(10 to "Uns 10 km", 30 to "Uns 30 km", 60 to "Uns 60 km", 120 to "Mais de 100 km")

@Composable
fun JanelaRitmo(d: DadosDaRevisao, fechar: () -> Unit) {
    val contado = d.store.loadRitmo()
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text("Quanto você roda por dia?", style = pixel(22)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Em média. Com uma semana de registros do hodômetro, o app passa a fazer essa conta sozinho.", style = body(14, Slate))
                RITMOS.forEach { (km, nome) -> Opcao(nome, contado == km, Modifier.fillMaxWidth()) { d.store.saveRitmo(km); d.mudou(); fechar() } }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

// ---------- Quem cuida ----------

/** Lê o contato que a pessoa escolheu na agenda. O app não precisa de permissão: só vê esse. */
private fun lerContato(context: Context, uri: Uri): Pair<String, String>? = try {
    context.contentResolver.query(
        uri, arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null,
    )?.use { c -> if (c.moveToFirst()) (c.getString(0) ?: "") to (c.getString(1) ?: "") else null }
} catch (e: Exception) {
    null
}

@Composable
fun TelaQuemCuida(d: DadosDaRevisao) {
    val context = LocalContext.current
    var c by remember { mutableStateOf(d.cuidador) }
    val agenda = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null) lerContato(context, uri)?.let { (nome, fone) -> c = c.copy(nome = nome, fone = fone) }
    }
    TelaComFolha(
        alto = { AltoEscuro("Quem cuida dela?", "Dá para misturar, serviço por serviço.") },
        rodape = {
            PixelButton(if (Oficina.montando) "Continuar" else "Pronto", {
                d.store.saveCuidador(c.copy(nome = c.nome.trim(), fone = c.fone.trim(), lugar = c.lugar.trim()))
                d.mudou()
                if (Oficina.montando) Oficina.ir(TelaRev.ACERTAR) else Oficina.voltar()
            })
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            CartaoQuem(QuemCuida.MECANICO, "a lista da revisão vai direto para ele", c.quem) { c = c.copy(quem = it) }
            CartaoQuem(QuemCuida.CONCESSIONARIA, "segue os prazos da garantia da moto", c.quem) { c = c.copy(quem = it) }
            CartaoQuem(QuemCuida.EU, "com o passo a passo do app", c.quem) { c = c.copy(quem = it) }
        }
        if (c.quem != QuemCuida.EU) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.weight(1f)) { TituloDaParte(if (c.quem == QuemCuida.MECANICO) "Seu mecânico" else "Sua concessionária") }
                    BotaoCurto("Pegar dos contatos", {
                        val i = Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE)
                        try { agenda.launch(i) } catch (e: Exception) { Toast.makeText(context, "Não achei o app de contatos.", Toast.LENGTH_SHORT).show() }
                    }, fundo = Areia)
                }
                Campo("Nome", c.nome, { c = c.copy(nome = it) }, KeyboardType.Text)
                Campo("WhatsApp com DDD", c.fone, { c = c.copy(fone = it) }, KeyboardType.Phone)
                Campo("Oficina ou endereço (opcional)", c.lugar, { c = c.copy(lugar = it) }, KeyboardType.Text)
            }
        }
        if (c.quem != QuemCuida.CONCESSIONARIA) Text("Moto na garantia de fábrica? O manual costuma exigir as revisões na concessionária.", style = body(14, Slate))
    }
}

@Composable
private fun CartaoQuem(q: QuemCuida, detalhe: String, atual: QuemCuida, escolher: (QuemCuida) -> Unit) {
    val on = q == atual
    Row(
        Modifier.fillMaxWidth().clip(FormaPixel).background(if (on) Orange else Areia).clickable(role = Role.RadioButton) { escolher(q) }.semantics { selected = on }
            .heightIn(min = 66.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.background(if (on) PapelClaro else Fundo, FormaPixel).padding(4.dp)) { ArteDaPeca(arteDeQuem(q)) }
        Column(Modifier.weight(1f)) {
            Text(q.nome, style = body(17, if (on) Navy else Tinta, FontWeight.Bold))
            Text(detalhe, style = body(14, if (on) Navy else Slate))
        }
    }
}

// ---------- Acertar a última vez de cada peça ----------

/** Uma pergunta por vez: quando foi a última vez de cada cuidado e, no fim, quanto a pessoa roda por dia. */
@Composable
fun TelaAcertar(d: DadosDaRevisao) {
    val context = LocalContext.current
    val ordem = remember { pecasPadrao(d.perfil) }
    val ids = remember { d.itens.filter { it.saber == Saber.FALTA }.map { it.id }.sortedBy { ordem.indexOf(it).let { n -> if (n < 0) 99 else n } } }
    val pedeRitmo = remember { d.agenda.ritmo <= 0 }
    val total = ids.size + if (pedeRitmo) 1 else 0
    var n by remember { mutableIntStateOf(0) }

    fun terminar() {
        Oficina.inicio()
        Oficina.escolhida = ""
        Toast.makeText(context, "Revisão montada para a sua moto", Toast.LENGTH_SHORT).show()
    }
    fun seguir() { if (n + 1 >= total) terminar() else n++ }
    BackHandler(n > 0) { n-- }

    // O ritmo vem primeiro: ele ajuda a calcular o km de "faz umas semanas"
    val id = if (pedeRitmo) ids.getOrNull(n - 1) else ids.getOrNull(n)
    val tipo = EstiloMoto.tipo
    TelaComFolha(
        alto = {
            val alvo = id ?: "pneus"
            CenaPixel(CenaPerto.ALT, "Sua moto na oficina, de perto", listOf(alvo, tipo, d.cor.id), pintar = { c ->
                cenaComMoto(c, R.drawable.oficina_dia, tipo, d.cor) { f, m, w, h -> montarPerto(f, m, w, h, pontosDaMoto(tipo.id)[alvo] ?: (64 to 60)) }
            }) { _, _, _ ->
                Column {
                    TituloEscuro("Acertar a revisão", { if (n > 0) n-- else Oficina.voltar() }) { if (total > 0) Text("${n + 1} de $total", style = pixel(20, Cream)) }
                    if (total > 0) BarraDePassos(n + 1, total, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
            }
        },
    ) {
        if (total == 0) {
            Text("Está tudo contado", style = pixel(26))
            Text("O app já sabe quando foi a última vez de cada cuidado.", style = body(15, Slate))
            PixelButton("Ver a revisão", ::terminar)
        } else if (id == null) {
            Text("Quanto você roda por dia?", style = pixel(26))
            Text("Em média. Assim o app diz em que dia cada cuidado deve vencer.", style = body(15, Slate))
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                RITMOS.forEach { (km, nome) -> Opcao(nome, false, Modifier.fillMaxWidth(), papel = Role.Button) { d.store.saveRitmo(km); d.mudou(); seguir() } }
            }
        } else {
            val i = d.itens.firstOrNull { it.id == id }
            if (i != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    ArteDaPeca(arteDaPeca(id, d.perfil), 72.dp)
                    Text(i.servico.quando, style = pixel(25), modifier = Modifier.weight(1f))
                }
                if (n == 0 || pedeRitmo && n == 1) Text("Assim as barrinhas começam certas, e não todas cheias.", style = body(15, Slate))
                PerguntaQuando(i, d.agenda) { d.trocarItem(it); seguir() }
                Text("Se não lembrar, a peça entra na lista para conferir logo.", style = body(14, Slate))
                TextButton(onClick = ::seguir) { Text("Pular esta", style = body(15, Slate, FontWeight.SemiBold)) }
            }
        }
    }
}
