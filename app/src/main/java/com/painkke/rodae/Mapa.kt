package com.painkke.rodae

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** O que a aba Mapa está mostrando. A entrada é o mapa do estado; o resto se abre a partir dela. */
enum class ModoMapa { INICIO, PERTO, PLANEJAR, GRAVAR }

/**
 * A última busca de pontos de apoio. Fica guardada enquanto o app está aberto: voltar ao mapa ou trocar
 * de "Postos" para "Oficinas" não pergunta tudo de novo ao serviço do mapa.
 */
object Perto {
    var categorias by mutableStateOf(Categoria.values().toSet())
    var raio by mutableIntStateOf(5)
    var lugares by mutableStateOf<List<Lugar>>(emptyList())
    var status by mutableStateOf<String?>(null)
    var buscando by mutableStateOf(false)
    var minhaPos by mutableStateOf<Ponto?>(null)
    /** Onde foi a última busca (nulo = ainda não buscou). */
    var buscouEm by mutableStateOf<Ponto?>(null)
    private var pendente: Ponto? = null

    fun buscar(p: Ponto) {
        // Se já tem uma busca rodando, guarda o pedido e faz logo depois (ex.: trocou o raio no meio).
        if (buscando) { pendente = p; return }
        buscando = true
        val r = raio
        status = "Buscando pontos de apoio em $r km… (pode levar alguns segundos)"
        fun seguir() { buscando = false; pendente?.let { prox -> pendente = null; buscar(prox) } }
        Rede.fundo(
            { buscarPerto(p, r) },
            ok = { l ->
                lugares = l
                buscouEm = p
                val aqui = minhaPos
                val onde = if (aqui != null && distanciaKm(p, aqui) > 1) "do centro do mapa" else "de você"
                status = if (l.isEmpty()) "Nada encontrado em $r km. Aumente o raio." else "${l.size} lugares em até $r km $onde."
                seguir()
            },
            erro = { msg ->
                // Se já tem lugares na tela, deixa claro que eles continuam valendo.
                status = if (lugares.isNotEmpty())
                    "Mostrando a busca anterior (${lugares.size} lugares). O serviço do mapa está ocupado para atualizar; tente de novo em 1 minuto."
                else msg
                seguir()
            },
        )
    }
}

@Composable
fun TelaMapa(
    modo: ModoMapa,
    mudarModo: (ModoMapa) -> Unit,
    moto: Moto,
    abastecimentos: List<Abastecimento>,
    cor: CorMoto,
    visitados: Set<String>,
    carimbos: Map<String, Long>,
    proxima: ResumoPlano?,
    irGaragem: () -> Unit,
    planejar: (String) -> Unit,
    abrirPlano: (String) -> Unit,
    abrirEmergencia: () -> Unit,
    abrirViagens: () -> Unit,
    abrirChecklist: () -> Unit,
    conferirMoto: () -> Unit,
    somarKm: (Double) -> Unit,
    voltar: () -> Unit,
) {
    val context = LocalContext.current
    var permitido by remember { mutableStateOf(temLocalizacao(context)) }
    var localizando by remember { mutableStateOf(false) }
    /** Muda quando é para o mapa de ruas ir até onde a pessoa está. */
    var pedidoCentro by remember { mutableIntStateOf(0) }

    val pedirLocal = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permitido = temLocalizacao(context)
    }
    fun permitir() = pedirLocal.launch(
        buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray(),
    )

    fun localizar(depois: (Ponto) -> Unit = {}) {
        localizando = true
        localizacaoAtual(context) { l ->
            localizando = false
            if (l != null) {
                Perto.minhaPos = l.ponto()
                pedidoCentro++
                depois(l.ponto())
            } else if (modo == ModoMapa.PERTO) {
                Perto.status = "Não consegui sua localização. Ligue o GPS."
            }
        }
    }

    // A entrada do mapa não usa a localização: ela só é pedida quando faz falta.
    LaunchedEffect(permitido, modo) {
        if (!permitido || modo == ModoMapa.INICIO) return@LaunchedEffect
        localizar { p ->
            val ja = Perto.buscouEm
            if (modo == ModoMapa.PERTO && (ja == null || distanciaKm(ja, p) > 2)) Perto.buscar(p)
        }
    }

    when (modo) {
        ModoMapa.INICIO -> MapaInicio(
            visitados, carimbos, proxima, irGaragem, planejar,
            perto = { c -> Perto.categorias = setOf(c); mudarModo(ModoMapa.PERTO) },
            abrirPlano = abrirPlano,
            verPlanos = { planejar("") },
            gravar = { mudarModo(ModoMapa.GRAVAR) },
            sos = abrirEmergencia,
        )
        ModoMapa.PERTO -> TelaPerto(permitido, ::permitir, localizando, pedidoCentro, { localizar() }, { localizar { Perto.buscar(it) } }, voltar, abrirEmergencia)
        ModoMapa.PLANEJAR -> {
            val plano = Planejador.plano
            if (plano != null && !Planejador.editando) {
                TelaPlano(
                    plano, moto,
                    comecar = { p ->
                        Store(context).salvarPlanoAtivo(p, kmInicialDeHoje(p.roteiro))
                        if (!permitido) permitir() else if (!TrajetoAtual.gravando) TrajetoService.iniciar(context)
                        mudarModo(ModoMapa.GRAVAR)
                    },
                    abrirChecklist = abrirChecklist, conferirMoto = conferirMoto, voltar = voltar,
                )
            } else {
                TelaFormViagem(moto, abastecimentos, permitido, ::permitir, voltar, abrirEmergencia)
            }
        }
        ModoMapa.GRAVAR -> TelaGravar(permitido, ::permitir, cor, visitados, pedidoCentro, somarKm, abrirViagens, voltar, abrirEmergencia)
    }
}

/** Pontos de apoio em volta: o mapa de ruas em cima e a lista embaixo. */
@Composable
private fun TelaPerto(
    permitido: Boolean,
    permitir: () -> Unit,
    localizando: Boolean,
    pedidoCentro: Int,
    localizar: () -> Unit,
    localizarEBuscar: () -> Unit,
    voltar: () -> Unit,
    sos: () -> Unit,
) {
    val lugares = Perto.lugares.filter { it.categoria in Perto.categorias }
    var tocado by remember { mutableStateOf<Lugar?>(null) }
    var foco by remember { mutableStateOf<Ponto?>(null) }
    var centroDoMapa by remember { mutableStateOf<Ponto?>(null) }
    var pedidos by remember { mutableIntStateOf(0) }
    // "Voltar para onde estou" desfaz o foco num lugar da lista
    LaunchedEffect(pedidoCentro) { foco = null; pedidos++ }

    Column(Modifier.fillMaxSize().background(Fundo)) {
        CabecalhoEscuro(Perto.categorias.singleOrNull()?.let { "${it.nome} perto" } ?: "Perto de você", voltar, sos)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            MapaOsm(
                Modifier.fillMaxSize(), foco ?: Perto.minhaPos,
                lugares.map { Marcador(it.ponto, it.nome, "${it.categoria.nome} · ${fmt(it.distanciaKm, 1)} km", it.categoria.cor) },
                emptyList(), Perto.minhaPos,
                aoMover = { centroDoMapa = it }, pedidoCentro = pedidos,
                aoTocar = { mk -> tocado = lugares.firstOrNull { it.ponto == mk.ponto } },
            )
            if (permitido) BotaoOndeEstou(localizando, localizar, Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 18.dp))
        }
        Column(
            Modifier.fillMaxWidth().offset(y = (-8).dp).heightIn(max = 350.dp).background(Fundo, FormaFolha)
                .verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!permitido) PedirLocalizacao("Para mostrar o que tem perto, o app precisa da sua localização.", permitir)
            ListaPerto(
                lugares,
                buscar = { (centroDoMapa ?: Perto.minhaPos)?.let { Perto.buscar(it) } ?: localizarEBuscar() },
                focar = { foco = it.ponto; pedidos++ },
                escolher = { tocado = it },
            )
        }
    }
    tocado?.let { l -> JanelaRota(l) { tocado = null } }
}

@Composable
fun PedirLocalizacao(motivo: String, permitir: () -> Unit) {
    Text(motivo, style = body(15))
    PixelButton("Permitir localização", permitir, icon = IC_MAPA)
}

/** Leva o mapa de ruas de volta para onde a pessoa está. */
@Composable
fun BotaoOndeEstou(localizando: Boolean, tocar: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.size(50.dp).clip(FormaPixel).background(CartaoFundo)
            .clickable(role = Role.Button, onClickLabel = "Voltar para onde estou", onClick = tocar)
            .semantics { contentDescription = "Voltar para onde estou" },
        contentAlignment = Alignment.Center,
    ) { Icone(IC_MAPA, if (localizando) Orange else Tinta) }
}

@Composable
private fun ListaPerto(lugares: List<Lugar>, buscar: () -> Unit, focar: (Lugar) -> Unit, escolher: (Lugar) -> Unit) {
    val buscando = Perto.buscando
    Categoria.values().toList().chunked(3).forEach { linha ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            linha.forEach { c ->
                val on = c in Perto.categorias
                Row(
                    Modifier.weight(1f).clip(FormaPixel).background(if (on) Areia else Apagado)
                        .clickable(role = Role.Checkbox) { Perto.categorias = if (on) Perto.categorias - c else Perto.categorias + c }
                        .semantics { selected = on }.heightIn(min = 44.dp).padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    // Cheio = aparece no mapa; vazio = escondido
                    Box(Modifier.size(12.dp).background(if (on) Color(c.cor) else Color.Transparent).border(2.dp, if (on) Tinta else Slate))
                    Text(c.nome, style = body(13, if (on) Tinta else Slate, if (on) FontWeight.SemiBold else FontWeight.Normal), maxLines = 1)
                }
            }
        }
    }
    // Raio: só escolhe. Quem busca é o botão grande (assim cada toque faz uma coisa só).
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Raio", style = body(14, Slate, FontWeight.SemiBold))
        listOf(5, 20, 50).forEach { r -> Opcao("$r km", r == Perto.raio, Modifier.weight(1f), ativa = !buscando) { Perto.raio = r } }
    }
    var segundos by remember { mutableIntStateOf(0) }
    LaunchedEffect(buscando) {
        segundos = 0
        while (buscando) { delay(1000); segundos++ }
    }
    PixelButton(if (buscando) "Buscando… ${segundos}s" else "Buscar em ${Perto.raio} km aqui", buscar, enabled = !buscando)
    Perto.status?.let { Text(it, style = body(13, Slate)) }
    var mostrar by remember(lugares) { mutableIntStateOf(25) }
    lugares.take(mostrar).forEach { l ->
        Row(
            Modifier.fillMaxWidth().clip(FormaPixel).background(CartaoFundo).clickable(role = Role.Button, onClickLabel = "Ver no mapa") { focar(l) }
                .padding(start = 12.dp, top = 6.dp, bottom = 6.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(12.dp).background(Color(l.categoria.cor)).border(1.dp, Tinta))
            Column(Modifier.weight(1f)) {
                Text(l.nome, style = body(15, Tinta, FontWeight.SemiBold), maxLines = 1)
                Text("${l.categoria.nome} · ${fmt(l.distanciaKm, 1)} km", style = body(13, Slate))
            }
            BotaoCurto("Ir", { escolher(l) }, fundo = Areia)
        }
    }
    if (lugares.size > mostrar) {
        TextButton(onClick = { mostrar += 25 }) { Text("Mostrar mais (${lugares.size - mostrar} mais longe)", style = body(15, DarkOrange, FontWeight.SemiBold)) }
    }
    Text("Toque numa bolinha do mapa para traçar a rota até ela.", style = body(13, Slate))
    Text("Dados do OpenStreetMap, um mapa colaborativo: pode faltar lugar.", style = body(12, Slate))
}

/** Janela com o lugar escolhido e os botões de rota (Google Maps ou Waze). */
@Composable
fun JanelaRota(l: Lugar, fechar: () -> Unit) =
    JanelaRotaPonto(l.nome, "${l.categoria.nome} · ${fmt(l.distanciaKm, 1)} km", l.ponto, fechar)

/** Janela com um lugar e os botões de rota até ele (Google Maps ou Waze). */
@Composable
fun JanelaRotaPonto(nome: String, detalhe: String, ponto: Ponto, fechar: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text(nome, style = pixel(22)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(detalhe, style = body(15, Slate))
                PixelButton("Rota no Waze", { rotaNoWaze(context, ponto); fechar() }, Modifier.fillMaxWidth(), bg = Areia, icon = IC_SETA)
                PixelButton("Rota no Google Maps", { rotaNoGoogleMaps(context, ponto); fechar() }, Modifier.fillMaxWidth(), bg = Areia, icon = IC_MAPA)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = fechar) { Text("Fechar") } },
    )
}
