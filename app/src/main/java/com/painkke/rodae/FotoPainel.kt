package com.painkke.rodae

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * A foto do painel na aba Revisão: uma foto só, o app lê o km, e a conta de todas as peças anda de uma vez.
 * As regras ficam em Progresso.kt.
 */

/** O que a peça já tinha rodado na leitura passada. O que rodou desde ela é laranja. */
val AzulRodado: Color get() = if (Tema.escuro) Color(0xFF86A0C6) else Color(0xFF33475F)

/** Lê o km da foto: pela IA, se a pessoa ligou, ou no próprio celular. Devolve null quando não achou o número. */
fun lerPainelDaFoto(context: Context, store: Store, uri: Uri, ultimoKm: Int, ok: (Int?) -> Unit, erro: (String) -> Unit) {
    val chave = store.loadChave()
    if (chave.isNotBlank()) {
        Gemini.ler(
            context, chave, uri, Gemini.PROMPT_PAINEL,
            ok = { json -> ok(json.numero("km")?.let { lerHodometro(it.toLong().toString(), ultimoKm) }) }, erro = erro,
        )
    } else {
        lerTexto(context, uri, ok = { ok(lerHodometro(it, ultimoKm)) }, erro = erro)
    }
}

/** Os números do painel, um em cada janelinha. O tamanho não muda com a letra do celular: é um desenho. */
@Composable
fun Hodometro(km: Int, alto: Dp = 34.dp, modifier: Modifier = Modifier) {
    val letra = with(LocalDensity.current) { (alto * 0.74f).toSp() }
    val numeros = km.coerceAtLeast(0).toString().padStart(5, '0')
    val zeros = numeros.indexOfFirst { it != '0' }.let { if (it < 0) numeros.length - 1 else it }
    Row(
        modifier.background(Color(0xFF05080D)).padding(3.dp).clearAndSetSemantics { contentDescription = "${fmtInt(km)} km" },
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        numeros.forEachIndexed { i, c ->
            Box(Modifier.size(alto * 0.64f, alto).background(Color(0xFF1B222E)), contentAlignment = Alignment.Center) {
                Text("$c", style = TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = letra, lineHeight = letra, color = if (i < zeros) Color(0xFF8C98A8) else Color(0xFFF4F6FA)))
            }
        }
    }
}

/** A barra do caminho: o que já tinha rodado, o que rodou agora e o que falta. */
@Composable
fun BarraDoCaminho(a: Andamento, altura: Dp = 12.dp, modifier: Modifier = Modifier) {
    val vazio = if (Tema.escuro) Color(0xFF33425A) else Color(0xFFDDD2B8)
    val azul = AzulRodado
    Canvas(modifier.fillMaxWidth().height(altura)) {
        // Pontos de 2 dp, como no resto dos desenhos
        val p = 2.dp.toPx().toInt().coerceAtLeast(1)
        val x1 = (size.width * a.antes / p).toInt() * p.toFloat()
        val x2 = if (a.antes + a.novo >= 0.999f) size.width else ((size.width * (a.antes + a.novo) / p).toInt() * p.toFloat()).coerceAtLeast(x1)
        drawRect(vazio, Offset(0f, 0f), size)
        drawRect(azul, Offset(0f, 0f), Size(if (a.antes >= 0.999f) size.width else x1, size.height))
        if (a.novo > 0f) drawRect(Orange, Offset(x1, 0f), Size((x2 - x1).coerceAtLeast(p.toFloat()), size.height))
    }
}

/** A barra com o que rodou de um lado e o que falta do outro. Quando é o tempo que manda, só a barra. */
@Composable
fun Caminho(a: Andamento) {
    if (a.curto == "contar") return
    Column(Modifier.padding(vertical = 3.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        BarraDoCaminho(a)
        if (a.rodou != null && a.falta != null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("rodou ${fmtInt(a.rodou)} km", style = body(15, Tinta, FontWeight.SemiBold))
                Text(textoDaFalta(a.falta), style = body(15, if (a.falta <= 0) DarkOrange else Tinta, FontWeight.Bold))
            }
        }
    }
}

/** O quadradinho laranja que explica o pedaço laranja das barras. */
@Composable
private fun Legenda(d: DadosDaRevisao, cor: Color) {
    val a = d.anterior ?: return
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(12.dp).background(Orange))
        Text("${fmtInt(d.km - a.second)} km desde ${diaPassado(a.first, d.hoje)}", style = body(14, cor, FontWeight.SemiBold))
    }
}

// ---------- Tirar a foto ----------

/** Os três jeitos de contar o km: câmera, galeria e digitar. */
private class JeitosDeLer(val camera: () -> Unit, val galeria: () -> Unit)

@Composable
private fun rememberJeitos(): JeitosDeLer {
    val context = LocalContext.current
    // Guardado de um jeito que sobrevive se o celular fechar o app enquanto a câmera está aberta
    var pendente by rememberSaveable { mutableStateOf("") }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok && pendente.isNotEmpty()) Oficina.lerPainel(pendente) }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) Oficina.lerPainel(uri.toString()) }
    return JeitosDeLer(
        camera = { novaFoto(context).let { pendente = it.toString(); camera.launch(it) } },
        galeria = { galeria.launch("image/*") },
    )
}

/** O km da moto e o botão da foto, no alto das peças. */
@Composable
fun CartaoDoKm(d: DadosDaRevisao) {
    val jeitos = rememberJeitos()
    val dia = d.leituras.filter { it.second == d.km }.maxOfOrNull { it.first }
    Column(Modifier.fillMaxWidth().background(CartaoEscuro, FormaPixel).padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Hodometro(d.km, 32.dp)
                Text(if (dia == null) "km da moto" else if (dia == d.hoje) "km de hoje" else "km de ${diaPassado(dia, d.hoje)}", style = body(14, Color(0xFFC9D4E2)))
            }
            PixelButton("Foto do painel", jeitos.camera, Modifier.weight(1f), icon = IC_CAMERA)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            LinkClaro("Escolher da galeria", jeitos.galeria)
            LinkClaro("Digitar o km") { Oficina.lerPainel("") }
        }
    }
}

@Composable
private fun LinkClaro(texto: String, tocar: () -> Unit) {
    Box(Modifier.clickable(role = Role.Button, onClick = tocar).heightIn(min = 48.dp).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        Text(texto, style = body(15, Yellow, FontWeight.SemiBold))
    }
}

/** O app lê a foto, a pessoa confere, e o km vale para todas as peças. Sem foto, é só digitar. */
@Composable
fun TelaPainel(d: DadosDaRevisao) {
    val context = LocalContext.current
    val jeitos = rememberJeitos()
    val foto = Oficina.fotoDoPainel
    var lendo by remember(foto) { mutableStateOf(foto.isNotEmpty()) }
    var lido by remember(foto) { mutableStateOf<Int?>(null) }
    var recado by remember(foto) { mutableStateOf<String?>(null) }
    var digitando by remember(foto) { mutableStateOf(foto.isEmpty()) }
    var txt by remember(foto) { mutableStateOf("") }
    // Guarda o "antes" para a lista não mudar embaixo do dedo na hora de confirmar
    val antes = remember(foto) { d.km }
    val dia = remember(foto) { d.leituras.filter { it.second == d.km }.maxOfOrNull { it.first } }

    LaunchedEffect(foto) {
        if (foto.isEmpty()) return@LaunchedEffect
        // A resposta de uma foto antiga não pode aparecer na nova
        fun daMesma(faz: () -> Unit) { if (Oficina.fotoDoPainel == foto) { lendo = false; faz() } }
        lerPainelDaFoto(
            context, d.store, Uri.parse(foto), antes,
            ok = { km -> daMesma { if (km != null) lido = km else { recado = "Não achei o km nesta foto. Tire outra mais de perto ou digite."; digitando = true } } },
            erro = { e -> daMesma { recado = e; digitando = true } },
        )
    }

    val portao = rememberPortaoDoKm()
    val km = if (digitando) parseInt(txt)?.takeIf { it in 1..999_999 } else lido
    TelaComFolha(
        alto = { if (foto.isEmpty()) AltoEscuro("Km da moto", "Digite o número do painel, sem a casa decimal.") else FotoNoAlto(foto) },
        rodape = {
            PixelButton("Está certo", {
                portao.passar(km!!, antes, d.store.diasSemKm()) { certo ->
                    // O mesmo km também é uma leitura: marca que hoje ela ainda estava com ele
                    if (certo == antes) { d.store.anotarKm(antes); d.mudou() }
                    if (certo != antes || foto.isNotEmpty()) d.mudarKm(certo, foto.isNotEmpty())
                    Oficina.trocar(TelaRev.PROGRESSO)
                }
            }, enabled = km != null)
            if (!lendo) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!digitando) PixelButton("Corrigir", { txt = lido?.toString() ?: ""; digitando = true }, Modifier.weight(1f), bg = Areia)
                    PixelButton(if (foto.isEmpty()) "Tirar foto" else "Tirar outra", jeitos.camera, Modifier.weight(1f), bg = Areia)
                }
            }
        },
    ) {
        if (lendo) Text("Lendo o painel…", style = pixel(22))
        recado?.let { Recado(it) }
        if (digitando) Campo("Km no painel", txt, { txt = it }, KeyboardType.Number, "km")
        if (km != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Hodometro(km, 48.dp)
                Column(Modifier.weight(1f)) {
                    Text(if (km > antes) "Rodou ${fmtInt(km - antes)} km" else if (km == antes) "O mesmo km" else "${fmtInt(antes - km)} km a menos", style = pixel(22))
                    val ultima = if (dia != null && dia < d.hoje) diaPassado(dia, d.hoje) else "a última leitura"
                    Text(if (km >= antes) "desde $ultima" else if (ultima.startsWith("a ")) "que n$ultima" else "que em $ultima", style = body(14, Slate))
                }
            }
            avisoDoKm(km, antes)?.let { Recado(it) }
            MudancaDasPecas(d, antes, km)
        }
    }
}

/** A foto no alto da tela, com o título por cima de uma faixa escura. */
@Composable
private fun FotoNoAlto(foto: String) {
    val context = LocalContext.current
    val img by produceState<Bitmap?>(null, foto) {
        value = withContext(Dispatchers.Default) { try { carregarBitmap(context, Uri.parse(foto), 1080) } catch (e: Exception) { null } }
    }
    Column(Modifier.fillMaxWidth().background(Topo)) {
        TituloEscuro("Foto do painel", Oficina::voltar)
        Box(Modifier.fillMaxWidth().padding(top = 5.dp).height(210.dp).background(Color.Black)) {
            img?.let { Image(it.asImageBitmap(), "A foto do painel", Modifier.fillMaxWidth().height(210.dp), contentScale = ContentScale.Crop) }
        }
    }
}

private val SETINHA = listOf(".......", "...k...", "...kk..", "kkkkkkk", "...kk..", "...k...", ".......")

/** O que muda em cada peça que conta por km: quanto faltava e quanto falta. */
@Composable
private fun MudancaDasPecas(d: DadosDaRevisao, antes: Int, km: Int) {
    val pecas = d.itens.filter { it.intervalo > 0 && it.saber != Saber.FALTA && it.saber != Saber.NAO_LEMBRA }.sortedBy { it.faltaKm(km) }
    if (pecas.isEmpty()) return
    Column {
        TituloDaParte("Vale para todas as peças")
        pecas.forEach { i ->
            val falta = i.faltaKm(km)!!
            Row(Modifier.fillMaxWidth().pontilhado(Borda).heightIn(min = 44.dp).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ArteDaPeca(arteDaPeca(i.id, d.perfil), 24.dp)
                Text(peca(i.id).nome, style = body(16, Tinta, FontWeight.Bold), modifier = Modifier.weight(1f))
                if (km != antes) {
                    Text(i.faltaKm(antes)!!.let { if (it < 0) "passou ${fmtInt(-it)}" else fmtInt(it) }, style = body(14, Slate))
                    Icone(SETINHA, DarkOrange, 14.dp)
                }
                Text(if (i.estado(km, d.hoje) == Estado.OLHAR) "olhar o nível" else textoDaFalta(falta), style = pixel(17, if (falta <= 0) DarkOrange else Tinta))
            }
        }
    }
}

// ---------- O caminho das peças ----------

/** Todas as peças em duas colunas, com a barra de cada uma. Tocar escolhe a peça; "Ver tudo" abre a lista. */
@Composable
fun TodasAsPecas(d: DadosDaRevisao, ordem: List<ItemRevisao>, escolher: (ItemRevisao) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Ver quanto cada peça já rodou") { Oficina.ir(TelaRev.PROGRESSO) }.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { TituloDaParte("Todas as peças"); Legenda(d, Slate) }
            Text("Ver tudo", style = body(15, DarkOrange, FontWeight.SemiBold))
            Icone(SETA_IR, DarkOrange, 20.dp)
        }
        ordem.chunked(2).forEach { par ->
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                par.forEach { i ->
                    val a = d.andamento(i)
                    Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Escolher esta peça") { escolher(i) }.heightIn(min = 48.dp).padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(peca(i.id).curto, style = body(15, Tinta, FontWeight.Bold), maxLines = 1, modifier = Modifier.weight(1f))
                            Text(a.curto.removePrefix("faltam ").removePrefix("falta "), style = body(14, if (d.estado(i) == Estado.AGORA) DarkOrange else Slate, FontWeight.SemiBold), maxLines = 1)
                        }
                        BarraDoCaminho(a, 8.dp)
                    }
                }
                if (par.size == 1) Box(Modifier.weight(1f))
            }
        }
    }
}

/** "Quanto já rodou": a lista de todas as peças, do último serviço de cada uma até o próximo. */
@Composable
fun TelaProgresso(d: DadosDaRevisao) {
    val ordem = remember(d.itens, d.agenda) { emOrdem(d.itens, d.agenda) }
    val primeira = ordem.firstOrNull { d.estado(it) == Estado.AGORA }
    var fazendo by remember { mutableStateOf<ItemRevisao?>(null) }
    val rodape: (@Composable ColumnScope.() -> Unit)? = if (primeira != null) {
        { PixelButton(primeira.servico.botaoLongo, { fazendo = primeira }) }
    } else {
        null
    }
    TelaComFolha(
        alto = {
            AltoEscuro("Quanto já rodou") {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Hodometro(d.km)
                    Legenda(d, Cream)
                }
            }
        },
        rodape = rodape,
    ) {
        Column {
            ordem.forEach { i ->
                val a = d.andamento(i)
                val agora = d.estado(i) == Estado.AGORA
                Row(
                    Modifier.fillMaxWidth().pontilhado(Borda).clickable(role = Role.Button, onClickLabel = "Abrir a ficha") { Oficina.ir(TelaRev.FICHA, i.id) }.heightIn(min = 72.dp).padding(vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    ArteDaPeca(arteDaPeca(i.id, d.perfil))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(peca(i.id).nome, style = body(17, Tinta, FontWeight.Bold), modifier = Modifier.weight(1f))
                            Text(a.curto, style = pixel(18, if (agora) DarkOrange else Tinta))
                        }
                        BarraDoCaminho(a)
                        Text(i.fraseDoCaminho(a) ?: i.fraseDaUltima(d.hoje), style = body(14, Slate))
                        if (i.venceNaViagem(d.agenda)) Text("Vence no meio da viagem. Faça antes de sair.", style = body(14, DarkOrange, FontWeight.SemiBold))
                    }
                }
            }
        }
        if (d.anterior == null) Text("Na próxima foto do painel, o que você rodar daqui até lá aparece em laranja.", style = body(14, Slate))
    }
    fazendo?.let { JanelaServico(d, it) { fazendo = null } }
}

/** Na ficha: o último serviço, as leituras do painel no meio do caminho e o próximo. */
@Composable
fun DesdeOUltimo(i: ItemRevisao, paradas: List<PontoDoCaminho>, d: DadosDaRevisao) {
    val s = i.servico
    val feito = d.manutencoes.filter { m -> m.km == i.ultima && m.itens.any { pecaDoFeito(it) == i.id } }.maxByOrNull { it.data }
    val linha = if (Tema.escuro) Color(0xFF33425A) else Color(0xFFDDD2B8)
    Column {
        TituloDaParte(if (i.ultima == 0) "Desde o primeiro km" else "Desde a ${s.ultima.replaceFirstChar(Char::lowercase)}")
        paradas.forEachIndexed { n, p ->
            val passou = p.tipo == PontoDoCaminho.Tipo.PROXIMO && p.km <= d.km
            val quando = p.dia?.let { dia -> if (p.tipo == PontoDoCaminho.Tipo.PROXIMO || p.tipo == PontoDoCaminho.Tipo.OLHAR) laPor(dia, d.hoje) else if (dia == d.hoje) "hoje" else diaPassado(dia, d.hoje) }
            val (nome, detalhe) = when (p.tipo) {
                PontoDoCaminho.Tipo.SERVICO -> (if (i.ultima == 0) "Moto nova" else s.registro) to listOfNotNull(quando, feito?.porQuem?.ifEmpty { null }?.let { if (it == "Você mesmo") "você mesmo" else it }).joinToString(", ")
                PontoDoCaminho.Tipo.AGORA, PontoDoCaminho.Tipo.LEITURA -> "Rodou ${fmtInt(p.km - i.ultima)} km" to (quando ?: "")
                PontoDoCaminho.Tipo.NIVEL -> (if (p.completou) "Completou o óleo" else "Estava no nível") to listOfNotNull(quando, "rodou ${fmtInt(p.km - i.ultima)} km").joinToString(", ")
                PontoDoCaminho.Tipo.OLHAR -> (if (i.olhadas.isEmpty()) "Olhar o nível" else "Olhar o nível de novo") to (quando ?: "")
                PontoDoCaminho.Tipo.PROXIMO -> if (i.temNivel) (if (passou) "Era o limite" else s.fazer) to listOfNotNull("no máximo".takeIf { !passou }, quando).joinToString(", ") else (if (passou) "Era a hora de ${s.verbo.lowercase()}" else "${s.verbo} de novo") to (quando ?: "")
            }
            val cor = when (p.tipo) { PontoDoCaminho.Tipo.SERVICO -> VerdeCerto; PontoDoCaminho.Tipo.LEITURA -> AzulRodado; PontoDoCaminho.Tipo.AGORA -> if (i.temNivel) AzulRodado else Orange; PontoDoCaminho.Tipo.NIVEL -> if (p.completou) Orange else VerdeCerto; PontoDoCaminho.Tipo.OLHAR -> Yellow; PontoDoCaminho.Tipo.PROXIMO -> if (passou) (if (i.temNivel) VermelhoLimite else DarkOrange) else linha }
            Row(
                Modifier.fillMaxWidth().fioAteAProxima(if (n < paradas.size - 1) linha else null).heightIn(min = 56.dp).padding(vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(20.dp).background(cor, FormaPixel))
                Column(Modifier.weight(1f)) {
                    Text(nome, style = body(16, Tinta, FontWeight.Bold))
                    if (detalhe.isNotEmpty()) Text(detalhe, style = body(14, Slate))
                }
                if (p.tipo == PontoDoCaminho.Tipo.PROXIMO || p.tipo == PontoDoCaminho.Tipo.OLHAR) Text("${fmtInt(p.km)} km", style = pixel(18, if (passou) DarkOrange else Slate)) else Hodometro(p.km, 26.dp)
            }
        }
    }
}

/** O fio que liga uma parada à de baixo, atrás dos pontos. */
private fun Modifier.fioAteAProxima(cor: Color?): Modifier = if (cor == null) this else drawBehind {
    val l = 4.dp.toPx()
    drawRect(cor, Offset(10.dp.toPx() - l / 2, size.height / 2), Size(l, size.height))
}
