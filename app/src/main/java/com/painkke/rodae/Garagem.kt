package com.painkke.rodae

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/*
 * A tela inicial: a garagem. A moto fica no meio, o mapa do estado na parede (com a próxima viagem
 * riscada e os municípios visitados acesos) e cada objeto em volta é um botão.
 */

/** Dados do mapa em pixel, lidos do app uma vez só. */
object MapaAp {
    @Volatile private var guardado: DadosMapa? = null
    fun dados(context: Context): DadosMapa = guardado ?: synchronized(this) {
        guardado ?: DadosMapa.ler(context.resources.openRawResource(R.raw.mapa_ap).bufferedReader().use { it.readText() }).also { guardado = it }
    }
}

/** De onde as viagens saem: a origem do plano, senão o começo da última viagem gravada, senão a capital. */
fun casaDaGaragem(context: Context, dados: DadosMapa, rota: RotaPlano?): Ponto {
    rota?.pontos?.firstOrNull()?.takeIf { dados.cobre(listOf(it)) }?.let { return it }
    val ultima = Store(context).loadViagens().maxByOrNull { it.inicio }
    ultima?.let { lerPercurso(context, it.id).firstOrNull() }?.takeIf { dados.cobre(listOf(it)) }?.let { return it }
    return dados.municipio(dados.capital)!!.sede
}

/** Tudo que muda o desenho da garagem. Enquanto nada disto muda, o desenho pronto é reaproveitado. */
private data class ChaveCena(
    val noite: Boolean, val tipo: TipoMoto, val cor: String, val medalhas: Int, val visitados: Set<String>,
    val plano: String?, val versaoPlanos: Int, val fotos: List<String>,
)

private class CenaPronta(val imagem: ImageBitmap, val destino: Pair<Int, Int>?, val rota: List<Pair<Int, Int>>)

private var cenaGuardada: Pair<ChaveCena, CenaPronta>? = null

/** Uma foto de verdade reduzida a 11 x 9 pontos, para pendurar na parede. */
private fun fotoEmPixels(caminho: String): IntArray? = try {
    val m = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(caminho, m)
    val passo = minOf(m.outWidth / (Cena.FOTO_W * 4), m.outHeight / (Cena.FOTO_H * 4)).coerceAtLeast(1)
    val b = BitmapFactory.decodeFile(caminho, BitmapFactory.Options().apply { inSampleSize = passo })
    val larg = minOf(b.width, b.height * Cena.FOTO_W / Cena.FOTO_H).coerceAtLeast(1)
    val alt = minOf(b.height, b.width * Cena.FOTO_H / Cena.FOTO_W).coerceAtLeast(1)
    val corte = Bitmap.createBitmap(b, (b.width - larg) / 2, (b.height - alt) / 2, larg, alt)
    pixelsDoBitmap(Bitmap.createScaledBitmap(corte, Cena.FOTO_W, Cena.FOTO_H, true)).map { it or (0xFF shl 24) }.toIntArray()
} catch (e: Exception) {
    null
}

private fun prepararCena(context: Context, k: ChaveCena, cor: CorMoto): CenaPronta {
    val dados = MapaAp.dados(context)
    val rota = k.plano?.let { rotaDoPlano(context, it) }
    val cabe = rota != null && dados.cobre(rota.pontos)
    val m = desenharMapa(dados, Vista.canto(-55.02, 4.66, 22.6, Cena.MAPA_W, Cena.MAPA_H), k.visitados)
    val v = m.vista
    if (rota != null && cabe) riscarRota(m, rota.pontos, rota.kms, rota.terra) else riscarVias(m)
    val casa = casaDaGaragem(context, dados, if (cabe) rota else null)
    m.figura(FIG_PINO, v.x(casa), v.y(casa), 5, 11)
    val fim = if (cabe) rota!!.pontos.last() else null
    if (fim != null) m.figura(FIG_CHEGADA, v.x(fim), v.y(fim), 1, 13)
    val (fundo) = pixelsDoRecurso(context, if (k.noite) R.drawable.garagem_noite else R.drawable.garagem_dia)
    val moto = bitmapMoto(context, k.tipo, cor)
    val px = montarGaragem(fundo, m, pixelsDoBitmap(moto), moto.width, moto.height, k.medalhas, k.fotos.mapNotNull { fotoEmPixels(it) }, k.noite)
    return CenaPronta(
        imagemDePixels(px, Cena.LARG, Cena.ALT), fim?.let { v.x(it) to v.y(it) },
        if (cabe) pixelsDaRota(v, rota!!.pontos) else emptyList(),
    )
}

@Composable
fun TelaGaragem(
    moto: Moto,
    lista: List<Abastecimento>,
    itens: List<ItemRevisao>,
    docs: Documentos,
    cor: CorMoto,
    novas: List<Conquista>,
    medalhas: Int,
    visitados: Set<String>,
    proxima: ResumoPlano?,
    salvar: (Moto) -> Unit,
    trocarOleo: (Int) -> Unit,
    fecharNovas: () -> Unit,
    /** Olhou o nível do óleo; verdadeiro se completou. */
    anotarNivel: (Boolean) -> Unit,
    estranhos: List<KmEstranho>,
    arrumarKm: (Map<Long, Int>) -> Unit,
    aceitarKm: (Long) -> Unit,
    irConsumo: () -> Unit,
    irChecklist: () -> Unit,
    irConquistas: () -> Unit,
    irDiario: () -> Unit,
    irRevisao: () -> Unit,
    irMapa: () -> Unit,
    irGravar: () -> Unit,
    irEmergencia: () -> Unit,
    irViagem: (String) -> Unit,
    planejar: () -> Unit,
) {
    var editarKm by remember { mutableStateOf(false) }
    var confirmarOleo by remember { mutableStateOf(false) }
    val autonomia = consumoMedio(moto, lista) * moto.tanque
    val hoje = LocalDate.now().toEpochDay()
    val oleo = itens.firstOrNull { it.id == "oleo" }
    val vencendo = itensPertoDeVencer(itens, moto.kmAtual, hoje)
    val avisos = vencendo.map { it.aviso(moto.kmAtual, hoje) } + documentosPertoDeVencer(docs).map { (nome, dias) -> textoPrazo(nome, dias) } +
        listOfNotNull(pioraNoConsumo(lista)?.let { "Consumo piorou ${fmt(it * 100, 0)}% no último tanque" })

    Column(Modifier.fillMaxSize().background(Fundo).verticalScroll(rememberScrollState())) {
        CenaDaGaragem(
            moto, cor, medalhas, visitados, proxima,
            editarKm = { editarKm = true }, trocarOleo = { confirmarOleo = true },
            irConsumo, irChecklist, irConquistas, irDiario, irRevisao, irMapa, irEmergencia,
        )
        Column(
            Modifier.fillMaxWidth().offset(y = (-8).dp).background(Fundo, FormaFolha).padding(start = 16.dp, end = 16.dp, top = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CartaoKmEstranho(estranhos, arrumarKm, aceitarKm) { irConsumo() }
            if (novas.isNotEmpty()) ConquistaNova(novas, irConquistas, fecharNovas)
            if (avisos.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().clip(FormaPixel).background(AvisoFundo)
                        .clickable(role = Role.Button, onClickLabel = "Abrir a revisão", onClick = irRevisao).padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icone(IC_ALERTA, DarkOrange, 28.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) { avisos.forEach { Text(it, style = body(15, Tinta, FontWeight.SemiBold)) } }
                }
            }
            ProximaViagem(proxima, irViagem, planejar)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Dado("${fmt(autonomia, 0)} km", "com tanque cheio", Modifier.clickable(onClickLabel = "Ver o consumo", onClick = irConsumo))
                DadoDoOleo(oleo, moto, hoje, Modifier.clickable(onClickLabel = "Registrar o óleo") { confirmarOleo = true })
                Dado(
                    if (vencendo.isEmpty()) "Em dia" else "${vencendo.size} ${if (vencendo.size == 1) "item" else "itens"}",
                    if (vencendo.isEmpty()) "revisões" else "para revisar",
                    Modifier.clickable(onClickLabel = "Abrir a revisão", onClick = irRevisao), if (vencendo.isEmpty()) Green else DarkOrange,
                )
            }
            PixelButton(if (TrajetoAtual.pausada) "Viagem pausada: ${fmt(TrajetoAtual.km, 1)} km" else if (TrajetoAtual.gravando) "Gravando: ${fmt(TrajetoAtual.km, 1)} km" else "Gravar viagem", irGravar)
        }
    }

    if (editarKm) {
        var txt by remember { mutableStateOf(moto.kmAtual.toString()) }
        val portao = rememberPortaoDoKm()
        val contextoDoKm = LocalContext.current
        AlertDialog(
            onDismissRequest = { editarKm = false },
            title = { Text("Hodômetro", style = pixel(22)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = txt, onValueChange = { txt = it }, singleLine = true,
                        label = { Text("Km atual") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    parseInt(txt)?.takeIf { it != moto.kmAtual }?.let { Text("Vai ficar ${fmtInt(it)} km.", style = body(15)) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val km = parseInt(txt)?.takeIf { it > 0 }
                    if (km == null) editarKm = false
                    else portao.passar(km, moto.kmAtual, Store(contextoDoKm).diasSemKm()) { salvar(moto.copy(kmAtual = it)); editarKm = false }
                }) { Text("Salvar") }
            },
            dismissButton = { TextButton(onClick = { editarKm = false }) { Text("Cancelar") } },
        )
    }

    if (confirmarOleo && oleo != null && oleo.temNivel) {
        JanelaDoNivel({ confirmarOleo = false }, trocou = { trocarOleo(moto.kmAtual) }) { completou -> anotarNivel(completou) }
    } else if (confirmarOleo) {
        val intervalo = oleo?.intervalo ?: moto.intervaloOleo
        AlertDialog(
            onDismissRequest = { confirmarOleo = false },
            title = { Text("Trocou o óleo?", style = pixel(22)) },
            text = { Text("Registrar a troca com ${fmtInt(moto.kmAtual)} km? A próxima fica para ${fmtInt(moto.kmAtual + intervalo)} km.", style = body(15)) },
            confirmButton = {
                TextButton(onClick = { trocarOleo(moto.kmAtual); confirmarOleo = false }) { Text("Registrar") }
            },
            dismissButton = { TextButton(onClick = { confirmarOleo = false }) { Text("Cancelar") } },
        )
    }
}

/** Quanto falta para trocar o óleo, em km ou em dias, o que vencer primeiro. */
@Composable
private fun DadoDoOleo(oleo: ItemRevisao?, moto: Moto, hoje: Long, modifier: Modifier) {
    val porTempo = oleo?.mandaOTempo(moto.kmAtual, hoje) == true
    val resta = if (oleo == null) oleoRestante(moto) else if (porTempo) oleo.faltaDias(hoje)!! else oleo.faltaKm(moto.kmAtual) ?: 0
    when {
        oleo?.saber == Saber.FALTA -> Dado("Óleo", "conte a última troca", modifier, DarkOrange)
        oleo?.estado(moto.kmAtual, hoje) == Estado.OLHAR -> Dado("Olhar", "nível do óleo", modifier)
        oleo?.saber == Saber.NAO_LEMBRA || resta <= 0 -> Dado("Vencida", "troca de óleo", modifier, DarkOrange)
        else -> Dado(if (porTempo) tempo(resta) else "${fmtInt(resta)} km", "até trocar o óleo", modifier)
    }
}

/** Quanto falta para a saída, em palavras. */
fun faltaParaSair(saida: Long): String {
    val dia = Instant.ofEpochMilli(saida).atZone(ZoneId.systemDefault()).toLocalDate()
    return when (val dias = ChronoUnit.DAYS.between(LocalDate.now(), dia)) {
        0L -> "é hoje, às ${fmtHora(saida)}"
        1L -> "é amanhã, às ${fmtHora(saida)}"
        else -> if (dias < 0) "saiu ${fmtDia(saida).lowercase()}" else "${fmtDia(saida).lowercase()} às ${fmtHora(saida)}"
    }
}

@Composable
private fun ProximaViagem(proxima: ResumoPlano?, abrir: (String) -> Unit, planejar: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (proxima != null) {
                Text("Próxima viagem, ${faltaParaSair(proxima.saida)}", style = body(14, DarkOrange, FontWeight.SemiBold))
                val (de, ate) = proxima.titulo.split(" → ").let { it.first() to it.last() }
                TextoRota(de, ate, pixel(25))
            } else {
                Text("Nenhuma viagem marcada", style = body(14, DarkOrange, FontWeight.SemiBold))
                Text("Para onde vamos?", style = pixel(25))
            }
        }
        if (proxima != null) BotaoCurto("Ver plano", { abrir(proxima.id) }, fundo = if (Tema.escuro) Areia else Navy)
        else BotaoCurto("Planejar", planejar, fundo = if (Tema.escuro) Areia else Navy)
    }
}

@Composable
private fun ConquistaNova(novas: List<Conquista>, abrir: () -> Unit, fechar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(FormaPixel).background(CartaoEscuro).clickable(role = Role.Button, onClickLabel = "Ver as medalhas", onClick = abrir).padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        MedalhaImagem(novas.first(), true, 56.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (novas.size == 1) "Medalha nova na prateleira" else "${novas.size} medalhas novas na prateleira", style = body(14, Yellow, FontWeight.SemiBold))
            Text(novas.joinToString(", ") { it.nome }, style = pixel(22, Cream))
        }
        BotaoFechar(fechar, Color(0xFFC3CADB))
    }
}

@Composable
private fun CenaDaGaragem(
    moto: Moto,
    cor: CorMoto,
    medalhas: Int,
    visitados: Set<String>,
    proxima: ResumoPlano?,
    editarKm: () -> Unit,
    trocarOleo: () -> Unit,
    irConsumo: () -> Unit,
    irChecklist: () -> Unit,
    irConquistas: () -> Unit,
    irDiario: () -> Unit,
    irRevisao: () -> Unit,
    irMapa: () -> Unit,
    irEmergencia: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val fotos = remember { store.loadNotas().filter { it.foto != null }.sortedByDescending { it.quando }.take(4).mapNotNull { it.foto } }
    val chave = ChaveCena(Tema.escuro, EstiloMoto.tipo, cor.id, medalhas, visitados, proxima?.id, Planejador.versaoLista, fotos)
    val cena by produceState(cenaGuardada?.second, chave) {
        val pronta = cenaGuardada?.takeIf { it.first == chave }?.second
        value = pronta ?: withContext(Dispatchers.Default) { prepararCena(context, chave, cor) }.also { cenaGuardada = chave to it }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().background(Color(0xFF121A29))) {
        val larg = constraints.maxWidth
        val esc = escalaDaCena(larg)
        val dx = (larg - Cena.LARG * esc) / 2
        val dens = LocalDensity.current
        fun px(ax: Int) = ax * esc + dx
        fun lado(n: Int) = with(dens) { (n * esc).toDp() }

        Canvas(Modifier.fillMaxWidth().height(lado(Cena.ALT)).clipToBounds().semantics { contentDescription = "Sua garagem, com a moto no meio e o mapa do Amapá na parede" }) {
            cena?.let { imagemPixel(it.imagem, esc, dx, 0) }
        }

        // O mapa da parede: toca e entra nele
        val medidor = rememberTextMeasurer()
        val nomeDestino = proxima?.titulo?.substringAfter(" → ") ?: ""
        val kmDestino = proxima?.let { "${fmtInt(it.km.toInt())} km" } ?: ""
        val etiqueta = remember(cena, esc, nomeDestino, Tema.escala) {
            val (x, y) = cena?.destino ?: return@remember null
            val a = medidor.measure(nomeDestino, estiloEtiqueta(), maxLines = 1).size
            val b = medidor.measure(kmDestino, estiloEtiquetaMenor(), maxLines = 1).size
            val folga = with(dens) { 16.dp.roundToPx() to 6.dp.roundToPx() }
            val pedido = PedidoEtiqueta("destino", x, y - 6, (maxOf(a.width, b.width) + folga.first) / esc + 1, (a.height + b.height + folga.second) / esc + 1, 5)
            colocarEtiquetas(listOf(pedido), Cena.MAPA_W, Cena.MAPA_H, listOf(Caixa(x - 2, y - 14, 15, 16), Caixa(4, Cena.MAPA_H - 54, 46, 54)), cena!!.rota)["destino"]
        }
        Box(
            Modifier.offset { IntOffset(px(Cena.MAPA_X), Cena.MAPA_Y * esc) }.size(lado(Cena.MAPA_W), lado(Cena.MAPA_H))
                .clickable(role = Role.Button, onClickLabel = "Abrir o mapa", onClick = irMapa),
        ) {
            etiqueta?.let { EtiquetaMapa(nomeDestino, kmDestino, Modifier.offset { IntOffset(it.x * esc, it.y * esc) }) }
            Column(
                Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 12.dp).background(Navy, FormaPixel).padding(horizontal = 9.dp, vertical = 7.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text("${visitados.size} de 16", style = pixel(17, Cream))
                Text("municípios", style = body(12, Cream))
                Quadradinhos(visitados.size, 16)
            }
        }

        @Composable
        fun Objeto(nome: String, acao: String, x: Int, y: Int, w: Int, h: Int, tocar: () -> Unit) {
            Box(
                Modifier.offset { IntOffset(px(Cena.X0 + x), y * esc) }.size(lado(w), lado(h))
                    .clickable(role = Role.Button, onClickLabel = acao, onClick = tocar),
                contentAlignment = Alignment.BottomCenter,
            ) { Placa(nome, Modifier.wrapContentWidth(unbounded = true)) }
        }
        Objeto("Medalhas", "Ver as conquistas", 0, if (medalhas >= 6) 30 else 52, 34, if (medalhas >= 6) 62 else 40, irConquistas)
        Objeto("Diário", "Abrir o diário de viagem", 0, 104, 34, 38, irDiario)
        Objeto("Revisão", "Abrir a revisão", 162, 42, 34, 67, irRevisao)
        Objeto("Checklist", "Abrir o checklist", 162, 114, 34, 35, irChecklist)
        Objeto("Abasteci", "Registrar abastecimento", 0, 218, 34, 37, irConsumo)
        Objeto("Óleo", "Registrar troca de óleo", 166, 220, 30, 35, trocarOleo)

        // A luminária acende e apaga o modo noturno
        Box(
            Modifier.offset { IntOffset(px(Cena.X0 + 78), 0) }.size(lado(40), lado(26))
                .clickable(role = Role.Switch, onClickLabel = if (Tema.escuro) "Acender a luz" else "Apagar a luz") {
                    Tema.modo = if (Tema.escuro) "claro" else "escuro"
                    store.salvarTexto("tema", Tema.modo)
                }.semantics { contentDescription = "Luz da garagem (modo noturno)" },
        )
        Placa("Luz", Modifier.offset { IntOffset(px(Cena.X0 + 118), 6 * esc) }.clickable(role = Role.Switch) {
            Tema.modo = if (Tema.escuro) "claro" else "escuro"
            store.salvarTexto("tema", Tema.modo)
        })

        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                androidx.compose.foundation.Image(ImageBitmap.imageResource(R.drawable.marca_capacete), null, Modifier.size(34.dp), filterQuality = FilterQuality.None)
                Text("RODAÊ", style = marca(23, Cream))
            }
            BotaoSos(irEmergencia)
        }

        Text(
            "${moto.modelo}, ${fmtInt(moto.kmAtual)} km", style = body(15, Cream, FontWeight.SemiBold), maxLines = 1,
            modifier = Modifier.centroEm(px(Cena.X0 + 98), 252 * esc, larg).clip(FormaPixel).background(Navy)
                .clickable(role = Role.Button, onClickLabel = "Atualizar o hodômetro", onClick = editarKm).padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}
