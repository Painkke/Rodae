package com.painkke.rodae

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
 * O que as telas da revisão têm em comum: o caminho entre elas, os dados, os desenhos das peças,
 * as cenas em pixel e as linhas das listas.
 */

/** As telas de dentro da revisão. */
enum class TelaRev { INICIO, FICHA, HISTORICO, MOTO, PRAZOS, QUEM, ACERTAR, GERAL, LISTA, REGISTRAR, CONFERIR, PAINEL, PROGRESSO, PRAZO_OLEO }

/**
 * Onde a pessoa está na aba Revisão. Fica fora das telas para o plano da viagem abrir direto a conferência,
 * e para o "voltar" saber o caminho.
 */
object Oficina {
    private val caminho = mutableStateListOf<Pair<TelaRev, String>>()
    val tela: TelaRev get() = caminho.lastOrNull()?.first ?: TelaRev.INICIO
    /** A peça da ficha ou, na tela de registrar, de onde ela foi aberta. */
    val assunto: String get() = caminho.lastOrNull()?.second ?: ""
    /** Peças (falso) ou Estrada (verdadeiro). */
    var estrada by mutableStateOf(false)
    /** A peça escolhida em volta da moto. Vazio: a mais urgente. */
    var escolhida by mutableStateOf("")
    /** Os serviços que já vêm marcados na tela de registrar. */
    var marcados by mutableStateOf(setOf<String>())
    /** A lista pronta para mandar ao mecânico. */
    var mensagem by mutableStateOf("")
    /** A foto do painel que está sendo lida. Vazio: a pessoa vai digitar o km. */
    var fotoDoPainel by mutableStateOf("")
    /** A pessoa está montando a revisão pela primeira vez: cada tela leva à próxima. */
    var montando by mutableStateOf(false)

    fun ir(t: TelaRev, assunto: String = "") { caminho.add(t to assunto) }
    fun voltar() {
        if (caminho.isNotEmpty()) caminho.removeAt(caminho.size - 1)
        if (caminho.isEmpty()) montando = false
    }
    fun inicio() { caminho.clear(); montando = false }
    fun registrar(ids: Set<String>, assunto: String = "") { marcados = ids; ir(TelaRev.REGISTRAR, assunto) }
    /** Abre a leitura do painel. Tirar outra foto não empilha telas. */
    fun lerPainel(foto: String) { fotoDoPainel = foto; if (tela != TelaRev.PAINEL) ir(TelaRev.PAINEL) }
    fun trocar(t: TelaRev) { if (caminho.isNotEmpty()) caminho.removeAt(caminho.size - 1); ir(t) }
    fun mandar(texto: String) { mensagem = texto; ir(TelaRev.LISTA) }
}

/** Tudo o que as telas da revisão precisam saber e fazer. */
class DadosDaRevisao(
    val moto: Moto,
    val cor: CorMoto,
    val itens: List<ItemRevisao>,
    val manutencoes: List<Manutencao>,
    val abastecimentos: List<Abastecimento>,
    val store: Store,
    /** A pessoa já respondeu como é a moto dela? */
    val respondeu: Boolean,
    val perfil: PerfilMoto,
    val cuidador: Cuidador,
    val geral: PlanoDeRevisao,
    val calibragem: Calibragem,
    val agenda: Agenda,
    /** O hodômetro de cada dia em que ele mudou. */
    val leituras: List<LeituraKm>,
    /** Guarda o km lido do painel, que vale para todas as peças. */
    /** O km novo, e se ele foi visto numa foto do painel. */
    val mudarKm: (Int, Boolean) -> Unit,
    val registrar: (Manutencao, List<ItemRevisao>) -> Unit,
    val salvarItens: (List<ItemRevisao>) -> Unit,
    /** Alguma coisa guardada mudou: ler de novo. */
    val mudou: () -> Unit,
    val abrirPlano: (String) -> Unit,
    val mudarMoto: () -> Unit,
) {
    val km: Int get() = agenda.km
    val hoje: Long get() = agenda.hoje
    fun estado(i: ItemRevisao): Estado = i.estado(km, hoje)
    /** A leitura antes da de agora: o que rodou desde ela aparece em laranja. */
    val anterior: LeituraKm? = leituraAnterior(leituras, agenda.km, agenda.hoje)
    fun andamento(i: ItemRevisao): Andamento = i.andamento(km, hoje, anterior?.second)
    fun trocarItem(novo: ItemRevisao) = salvarItens(itens.map { if (it.id == novo.id) novo else it })
    /** "Zé" ou "o mecânico", para os botões. */
    val paraQuem: String get() = when {
        cuidador.quem == QuemCuida.CONCESSIONARIA -> "a concessionária"
        cuidador.chamado.isEmpty() -> "o mecânico"
        else -> "o ${cuidador.chamado}"
    }
}

/** Azul-escuro do alto das telas, igual ao do alto das cenas. */
val Topo = Color(0xFF121A29)
val VerdePlaca = Color(0xFF0B6B3A)
/** Verde dos botões e das marcas de "certo", com letra branca. */
val VerdeCerto = Color(0xFF1E7A50)
/** O limite do óleo: passou daqui, é óleo novo. */
val VermelhoLimite = Color(0xFFC0392B)

// ---------- Desenhos das peças ----------

/** Os desenhos das peças, lidos do app uma vez só. */
object ArtesDasPecas {
    private var folha: Pair<IntArray, Int>? = null
    private val pontos = HashMap<String, IntArray>()
    private val imagens = HashMap<String, ImageBitmap>()

    @Synchronized
    fun pixels(context: Context, nome: String): IntArray = pontos.getOrPut(nome) {
        val (px, w) = folha ?: pixelsDoRecurso(context, R.drawable.pecas).let { it.first to it.second }.also { folha = it }
        recortarArte(px, w, nome)
    }

    @Synchronized
    fun imagem(context: Context, nome: String): ImageBitmap = imagens.getOrPut(nome) { imagemDePixels(pixels(context, nome), ARTE_LADO, ARTE_LADO) }
}

/** O desenho [arte] de uma peça, com os pontos sempre inteiros. É enfeite: o nome está escrito ao lado. */
@Composable
fun ArteDaPeca(arte: String, lado: Dp = 48.dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val img = remember(arte) { ArtesDasPecas.imagem(context, arte) }
    Canvas(modifier.size(lado)) {
        val p = (size.minDimension / ARTE_LADO).toInt().coerceAtLeast(1)
        imagemPixel(img, p, ((size.width - p * ARTE_LADO) / 2).toInt(), ((size.height - p * ARTE_LADO) / 2).toInt())
    }
}

// ---------- Cenas ----------

private var holofoteGuardado: Pair<String, IntArray>? = null

/** A moto no holofote, sem as peças. Só muda com o tipo, a cor e o tamanho da cena. */
fun fundoDasPecas(context: Context, tipo: TipoMoto, cor: CorMoto, linhas: Int): IntArray {
    val chave = "${tipo.id}-${cor.id}-${CenaPecas.alt(linhas)}"
    holofoteGuardado?.let { (k, px) -> if (k == chave) return px }
    val (fundo) = pixelsDoRecurso(context, if (linhas <= 4) R.drawable.revisao_4 else R.drawable.revisao_5)
    val moto = bitmapMoto(context, tipo, cor)
    return montarHolofote(fundo, linhas, pixelsDoBitmap(moto), moto.width, moto.height).also { holofoteGuardado = chave to it }
}

/** Monta uma cena com a moto da pessoa em cima do desenho [fundo]. */
fun cenaComMoto(context: Context, fundo: Int, tipo: TipoMoto, cor: CorMoto, montar: (fundo: IntArray, moto: IntArray, w: Int, h: Int) -> IntArray): IntArray {
    val moto = bitmapMoto(context, tipo, cor)
    return montar(pixelsDoRecurso(context, fundo).first, pixelsDoBitmap(moto), moto.width, moto.height)
}

/**
 * Uma cena em pixel na largura da tela, com [alt] pontos de altura (aparecem os primeiros [corte]) e o que vier
 * por cima. [pintar] roda fora da tela, e só de novo quando a [chave] muda. Com [topoLivre], a cena desce o que
 * for preciso para o título caber nesses pontos vazios do alto (em tela pequena ele cobriria o desenho).
 */
@Composable
fun CenaPixel(alt: Int, descricao: String, chave: Any?, pintar: (Context) -> IntArray, corte: Int = alt, topoLivre: Int? = null, porCima: @Composable BoxWithConstraintsScope.(esc: Int, dx: Int, dy: Int) -> Unit) {
    val context = LocalContext.current
    val imagem by produceState<ImageBitmap?>(null, chave) {
        value = withContext(Dispatchers.Default) { imagemDePixels(pintar(context), Cena.LARG, alt) }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().background(Topo)) {
        val esc = escalaDaCena(constraints.maxWidth)
        val dx = (constraints.maxWidth - Cena.LARG * esc) / 2
        val dens = LocalDensity.current
        val dy = if (topoLivre == null) 0 else with(dens) { (56.dp.roundToPx() - topoLivre * esc).coerceAtLeast(0) }
        val altura = with(dens) { (corte * esc + dy).toDp() }
        Canvas(Modifier.fillMaxWidth().height(altura).clipToBounds().semantics { contentDescription = descricao }) { imagem?.let { imagemPixel(it, esc, dx, dy) } }
        porCima(esc, dx, dy)
    }
}

// ---------- Pedaços das telas ----------

/** Uma tela de dentro da revisão: rola inteira, com o alto escuro (ou uma cena) e a folha por cima dele. */
@Composable
fun TelaComFolha(alto: @Composable () -> Unit, rodape: (@Composable ColumnScope.() -> Unit)? = null, folha: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(Fundo)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            alto()
            Column(
                Modifier.fillMaxWidth().subir(8.dp).background(Fundo, FormaFolha).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp), content = folha,
            )
        }
        if (rodape != null) {
            Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = rodape)
        }
    }
}

/** O título com a seta de voltar, em cima do escuro. [direita] fica na outra ponta. */
@Composable
fun TituloEscuro(titulo: String, voltar: (() -> Unit)?, direita: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (voltar != null) 4.dp else 16.dp, end = 16.dp, top = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (voltar != null) BotaoVoltar(voltar, Cream)
        Box(Modifier.weight(1f).padding(end = 8.dp)) { TextoJusto(titulo, pixel(28, Cream)) }
        direita?.invoke()
    }
}

/** O alto escuro das telas sem cena, com uma explicação curta. */
@Composable
fun AltoEscuro(titulo: String, explicacao: String? = null, voltar: () -> Unit = Oficina::voltar, extra: (@Composable () -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().background(Topo).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TituloEscuro(titulo, voltar)
        if (explicacao != null) Text(explicacao, style = body(15, Color(0xFFC9D4E2)), modifier = Modifier.padding(horizontal = 16.dp))
        extra?.invoke()
    }
}

/** Uma etiqueta pequena: "Fazer agora", "sugestão", "do manual". */
@Composable
fun Etiqueta(texto: String, fundo: Color, tinta: Color, modifier: Modifier = Modifier) {
    Text(texto, style = body(13, tinta, FontWeight.Bold), maxLines = 1, modifier = modifier.background(fundo, FormaPixel).padding(start = 9.dp, end = 9.dp, top = 3.dp, bottom = 4.dp))
}

@Composable
fun EtiquetaDoEstado(e: Estado) = when (e) {
    Estado.AGORA -> Etiqueta("Fazer agora", Orange, Navy)
    Estado.PERTO -> Etiqueta("Está perto", Yellow, Navy)
    Estado.OLHAR -> Etiqueta("Olhar o nível", Yellow, Navy)
    Estado.OK -> Etiqueta("Em dia", Areia, Tinta)
    Estado.FALTA_CONTAR -> Etiqueta("Falta contar", Areia, Tinta)
}

@Composable
fun TituloDaParte(texto: String) = Text(texto, style = pixel(20))

/** Uma linha de lista com o desenho da peça, o nome, um detalhe e o que ficar na ponta. */
@Composable
fun LinhaDePeca(arte: String, nome: String, detalhe: String, tocar: (() -> Unit)? = null, acao: String? = null, papel: Role = Role.Button, forte: Boolean = false, ponta: @Composable () -> Unit = {}) {
    val base = Modifier.fillMaxWidth().pontilhado(Borda)
    Row(
        (if (tocar != null) base.clickable(role = papel, onClickLabel = acao, onClick = tocar) else base).heightIn(min = 58.dp).padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ArteDaPeca(arte)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(nome, style = body(16, Tinta, FontWeight.Bold))
            if (detalhe.isNotEmpty()) Text(detalhe, style = body(14, if (forte) Tinta else Slate))
        }
        ponta()
    }
}

val CERTO = listOf("........", ".......k", "......kk", "k....kk.", "kk..kk..", ".kkkk...", "..kk....", "........")

/** A caixinha de marcar em pixel. */
@Composable
fun Marca(marcada: Boolean, lado: Dp = 28.dp) {
    Box(Modifier.size(lado).background(if (marcada) VerdeCerto else Slate, FormaPixel), contentAlignment = Alignment.Center) {
        if (marcada) Icone(CERTO, Color.White, lado * 0.65f) else Box(Modifier.size(lado - 6.dp).background(Fundo, FormaPixel))
    }
}

/** O sinal de certo, verde, para as listas do que já foi conferido. */
@Composable
fun SinalDeCerto() = Icone(CERTO, Green, 22.dp)

/** Um passo do "Como fazer": o número, o que fazer e o porquê. */
@Composable
fun PassoNumerado(numero: Int, titulo: String, texto: String) {
    Row(Modifier.fillMaxWidth().pontilhado(Borda).padding(vertical = 9.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(28.dp).background(CartaoEscuro, FormaPixel), contentAlignment = Alignment.Center) { Text("$numero", style = pixel(16, Cream)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(titulo, style = body(16, Tinta, FontWeight.Bold))
            Text(texto, style = body(14, Slate))
        }
    }
}

/** Uma faixa que leva a outro lugar: desenho, duas linhas e a seta. */
@Composable
fun FaixaIr(titulo: String, detalhe: String, tocar: () -> Unit, fundo: Color = Areia, desenho: @Composable () -> Unit) {
    val claro = fundo == CartaoEscuro
    Row(
        Modifier.fillMaxWidth().clip(FormaPixel).background(fundo).clickable(role = Role.Button, onClick = tocar).heightIn(min = 62.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        desenho()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(titulo, style = body(16, if (claro) Cream else Tinta, FontWeight.Bold))
            Text(detalhe, style = body(14, if (claro) Color(0xFFC9D4E2) else Slate))
        }
        Icone(SETA_IR, if (claro) Yellow else DarkOrange, 20.dp)
    }
}

/** Uma barrinha por passo, no alto das telas passo a passo. */
@Composable
fun BarraDePassos(feitos: Int, total: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(total) { Box(Modifier.weight(1f).height(8.dp).background(if (it < feitos) Yellow else Color(0xFF3A4C68))) }
    }
}
