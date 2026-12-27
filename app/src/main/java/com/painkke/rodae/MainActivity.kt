package com.painkke.rodae

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import java.text.NumberFormat
import java.util.Locale

private val BR = Locale("pt", "BR")
fun fmt(n: Double, casas: Int): String = NumberFormat.getNumberInstance(BR).apply {
    minimumFractionDigits = casas; maximumFractionDigits = casas
}.format(n)
fun fmtInt(n: Int): String = NumberFormat.getIntegerInstance(BR).format(n)
fun reais(n: Double) = "R$ " + fmt(n, 2)

/** "1 dia", "3 dias". */
fun plural(n: Long, um: String, varios: String): String = "$n ${if (n == 1L) um else varios}"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        guardarErros(this)
        val store = Store(this)
        Tema.modo = store.prefsTexto("tema") ?: "claro"
        Tema.grande = store.prefsTexto("grande") == "1"
        EstiloMoto.tipo = tipoMoto(store.prefsTexto("tipoMoto"))
        setContent {
            val sistema = isSystemInDarkTheme()
            SideEffect { Tema.sistemaEscuro = sistema }
            TemaRodae {
                RodaeApp()
                AvisoDeErro()
                JanelaPostar()
            }
        }
    }
}

/** Cores, letras e cantos das peças prontas do Android (janelas, campos, caixinhas de marcar). */
@Composable
fun TemaRodae(conteudo: @Composable () -> Unit) {
    val janela = if (Tema.escuro) Color(0xFF1D2740) else Color(0xFFFFFAEE)
    val esquema = if (Tema.escuro) {
        darkColorScheme(
            primary = Color(0xFFFF9D5C), onPrimary = Navy, secondary = Yellow, onSecondary = Navy,
            background = Fundo, onBackground = Tinta, surface = janela, surfaceTint = janela, onSurface = Tinta, onSurfaceVariant = Slate,
            surfaceVariant = Areia, surfaceContainer = janela, surfaceContainerHigh = janela, surfaceContainerHighest = Areia,
            surfaceContainerLow = janela, outline = Color(0xFF7D8DA6), outlineVariant = Borda,
        )
    } else {
        lightColorScheme(
            primary = Color(0xFFA63F0E), onPrimary = Color.White, secondary = Orange, onSecondary = Navy,
            background = Fundo, onBackground = Tinta, surface = janela, surfaceTint = janela, onSurface = Tinta, onSurfaceVariant = Slate,
            surfaceVariant = Areia, surfaceContainer = janela, surfaceContainerHigh = janela, surfaceContainerHighest = Areia,
            surfaceContainerLow = janela, outline = Color(0xFF8A8168), outlineVariant = Borda,
        )
    }
    val p = Typography()
    val letras = Typography(
        bodyLarge = p.bodyLarge.copy(fontFamily = Barlow),
        bodyMedium = p.bodyMedium.copy(fontFamily = Barlow, fontSize = 16.sp),
        bodySmall = p.bodySmall.copy(fontFamily = Barlow),
        labelLarge = p.labelLarge.copy(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
        labelMedium = p.labelMedium.copy(fontFamily = Barlow),
        labelSmall = p.labelSmall.copy(fontFamily = Barlow),
        titleLarge = p.titleLarge.copy(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold),
        titleMedium = p.titleMedium.copy(fontFamily = Barlow, fontWeight = FontWeight.SemiBold),
        headlineSmall = p.headlineSmall.copy(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold),
    )
    val cantos = Shapes(CutCornerShape(4.dp), CutCornerShape(4.dp), CutCornerShape(6.dp), CutCornerShape(8.dp), CutCornerShape(8.dp))
    MaterialTheme(colorScheme = esquema, typography = letras, shapes = cantos, content = conteudo)
}

enum class Aba(val titulo: String, val icone: List<String>) {
    GARAGEM("Garagem", IC_CASA),
    CONSUMO("Abastecer", IC_BOMBA),
    MAPA("Mapa", IC_MAPA),
    REVISAO("Revisão", IC_CHAVE),
    MAIS("Mais", IC_MAIS),
}

@Composable
fun RodaeApp() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var moto by remember { mutableStateOf(store.loadMoto()) }
    var lista by remember { mutableStateOf(store.loadAbastecimentos()) }
    var itens by remember { mutableStateOf(store.loadItens(store.loadMoto())) }
    var manutencoes by remember { mutableStateOf(store.loadManutencoes()) }
    var conquistas by remember { mutableStateOf(store.loadConquistas()) }
    var carimbos by remember { mutableStateOf(store.loadCarimbos()) }
    var cor by remember { mutableStateOf(corMoto(store.loadCorMoto())) }
    var docs by remember { mutableStateOf(store.loadDocumentos()) }
    var novas by remember { mutableStateOf<List<Conquista>>(emptyList()) }
    var aba by remember { mutableStateOf(if (store.loadMoto().kmAtual == 0) Aba.MAIS else Aba.GARAGEM) }
    var sub by remember { mutableStateOf(if (store.loadMoto().kmAtual == 0) Sub.MOTO else null) }
    var modoMapa by remember { mutableStateOf(ModoMapa.INICIO) }
    /** Entrou no mapa por um botão da garagem: o "voltar" devolve para ela. */
    var mapaDaGaragem by remember { mutableStateOf(false) }
    var viagens by remember { mutableStateOf(store.loadViagens()) }

    var estranhos by remember { mutableStateOf(store.kmsEstranhos(store.loadAbastecimentos())) }

    fun dados() = DadosConquista(
        moto, store.loadKmInicial(), lista.filter { a -> estranhos.none { it.data == a.data } }, manutencoes,
        store.checklistJaCompleto(), docs, viagens, store.loadCarimbos(), store.loadKmProvado() ?: 0,
    )

    /** Tira as medalhas que só existiam por causa de um km errado. */
    fun reverMedalhas(quais: Set<String>): Set<String> {
        val salvas = store.loadConquistas()
        val fora = medalhasSemBase(salvas.keys, dados(), quais)
        if (fora.isEmpty()) return fora
        store.saveConquistas(salvas - fora)
        conquistas = salvas - fora
        novas = novas.filter { it.id !in fora }
        return fora
    }

    /** Confere conquistas novas depois de qualquer mudança. */
    fun conferir() {
        if (store.loadKmInicial() == 0 && moto.kmAtual > 0) {
            val menor = (lista.map { it.odometro.toInt() }.filter { it > 0 } + moto.kmAtual).min()
            store.saveKmInicial(menor)
        }
        // Quem já usava o app: vale o km que combina com as leituras. Medalha ganha com km errado sai aqui
        if (store.loadKmProvado() == null && store.loadKmInicial() > 0) {
            store.saveKmProvado(kmConfiavel(store.loadKmInicial(), store.loadKms() + lista.filter { it.odometro > 0 }.map { diaDe(it.data) to it.odometro.toInt() }))
            reverMedalhas(MEDALHAS_DE_KM + MEDALHAS_DE_TANQUE)
        }
        carimbos = store.loadCarimbos()
        val n = sincronizarConquistas(store, dados())
        if (n.isNotEmpty()) {
            conquistas = store.loadConquistas()
            novas = n
        }
    }

    /** O km apareceu no painel ou veio de uma viagem gravada: conta para as medalhas. */
    fun provarKm(km: Int) { store.saveKmProvado(km); conferir() }

    /** [outraMoto]: o km menor é de outra moto, e não uma correção. */
    fun salvarMoto(m: Moto, outraMoto: Boolean = false) {
        if (m.kmAtual in 1 until (store.loadKmProvado() ?: 0)) {
            store.saveKmProvado(m.kmAtual)
            if (!outraMoto) reverMedalhas(MEDALHAS_DE_KM)
        }
        val primeiraVez = moto.kmAtual == 0 && m.kmAtual > 0
        if (m.kmAtual != moto.kmAtual && m.kmAtual > 0) store.anotarKm(m.kmAtual)
        moto = m
        store.saveMoto(m)
        // As peças da revisão mudam com o tipo da moto
        itens = store.loadItens(m)
        if (primeiraVez && !store.temItens()) store.saveItens(itens)
        conferir()
    }
    fun salvarItens(l: List<ItemRevisao>) { itens = l; store.saveItens(l) }
    fun registrarManutencao(m: Manutencao, novosItens: List<ItemRevisao>) {
        manutencoes = manutencoes + m
        store.saveManutencoes(manutencoes)
        salvarItens(novosItens)
        if (m.km > moto.kmAtual) salvarMoto(moto.copy(kmAtual = m.km)) else conferir()
    }

    /** Leva a correção de um km a tudo que tinha sido contado em cima dele. */
    fun consertar(c: Conserto) {
        if (!c.vazio) {
            manutencoes = manutencoes.map { it.copy(km = c.novo(it.km)) }
            store.saveManutencoes(manutencoes)
            salvarItens(itens.map { i -> i.copy(ultima = c.novo(i.ultima), niveis = i.niveis.map { it.copy(km = c.novo(it.km)) }) })
            store.saveKms(store.loadKms().map { (d, k) -> d to c.novo(k) })
            store.loadKmProvado()?.let { store.saveKmProvado(c.novo(it)) }
            val certo = c.novo(moto.kmAtual)
            store.loadRevisaoGeral(certo).let { g -> if (c.novo(g.feita) != g.feita) store.saveRevisaoGeral(g.copy(feita = revisaoPassada(certo, g.cada))) }
            salvarMoto(moto.copy(kmAtual = certo, kmUltimaTroca = c.novo(moto.kmUltimaTroca)))
        }
        reverMedalhas(MEDALHAS_DE_KM + MEDALHAS_DE_TANQUE)
        conferir()
    }
    fun corrigirKms(novos: Map<Long, Int>) {
        val trocas = lista.mapNotNull { a -> novos[a.data]?.let { a.odometro.toInt() to it } }
        lista = lista.map { a -> novos[a.data]?.let { a.copy(odometro = it.toDouble()) } ?: a }
        store.saveAbastecimentos(lista)
        store.conferiuKm(novos.keys)
        estranhos = store.kmsEstranhos(lista)
        consertar(Conserto(trocas))
    }
    fun aceitarKm(data: Long) { store.conferiuKm(listOf(data)); estranhos = store.kmsEstranhos(lista); conferir() }

    var versaoProvas by remember { mutableIntStateOf(0) }
    var avisoProvas by remember { mutableStateOf(store.prefsTexto("avisoProvas")?.takeIf { it.isNotBlank() }) }
    /** Confere as selfies que faltam, as antigas também. O que saiu do desafio leva junto o carimbo e a medalha que vieram dele. */
    fun conferirProvas(fim: (Int) -> Unit = {}, antes: Int = 0, perguntar: Boolean = false): Unit = Rede.fundo(
        { store.conferirProvas(perguntar) },
        ok = { r ->
            if (r.provas.isNotEmpty()) {
                val medalhas = if (r.carimbosTirados.isEmpty()) emptySet() else reverMedalhas(MEDALHAS_DE_CIDADE)
                conferir()
                avisoDaRevisao(r.sairam, r.carimbosTirados, r.carimbosNovos, CONQUISTAS.filter { it.id in medalhas }.map { it.nome })?.let {
                    // O primeiro aviso ainda pode estar na tela quando o resto chega
                    avisoProvas = listOfNotNull(avisoProvas, it.takeIf { n -> n != avisoProvas }?.let { n -> if (avisoProvas == null) n else n.substringAfter("\n\n") }).joinToString("\n\n")
                    store.salvarTexto("avisoProvas", avisoProvas ?: "")
                }
                versaoProvas++
            }
            // Primeiro o que sai na hora; depois, o que depende da internet
            if (perguntar) fim(antes + r.provas.size) else conferirProvas(fim, r.provas.size, true)
        },
        erro = { fim(antes) },
    )
    avisoProvas?.let { texto ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Conferi suas selfies", style = pixel(24)) },
            text = { Text(texto, style = body(16), modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = { store.salvarTexto("avisoProvas", ""); avisoProvas = null }) { Text("Entendi", style = body(16, DarkOrange, FontWeight.Bold)) } },
        )
    }

    val pedirAviso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        // Grava os itens e a revisão geral na primeira vez (senão a conta andaria junto com o km).
        if (moto.kmAtual > 0) {
            if (!store.temItens()) store.saveItens(itens)
            store.loadRevisaoGeral(moto.kmAtual)
            if (store.loadKms().isEmpty()) store.anotarKm(moto.kmAtual)
        }
        Gravacao.recuperar(context)
        conferir()
        conferirProvas()
        agendarAvisos(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pedirAviso.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    // Quando uma gravação termina, atualiza a lista de viagens e as conquistas.
    LaunchedEffect(TrajetoAtual.ultimaSalva) {
        val v = TrajetoAtual.ultimaSalva ?: return@LaunchedEffect
        viagens = store.loadViagens()
        conferir()
        // Descobre as cidades do percurso e carimba o passaporte (leva uns segundos, em segundo plano).
        TrajetoAtual.carimbosNovos = emptyList()
        Rede.fundo(
            { cidadesDoPercurso(lerPercurso(context, v.id)) },
            ok = { cidades ->
                store.salvarCidadesDaViagem(v.id, cidades.toList())
                TrajetoAtual.carimbosNovos = store.carimbar(cidades, v.inicio)
                conferir()
            },
            erro = { },
        )
    }

    val visitados = remember(carimbos) { municipiosApVisitados(carimbos) }
    val proxima = remember(Planejador.versaoLista, java.time.LocalDate.now()) {
        listarPlanos(context).firstOrNull { it.saida >= System.currentTimeMillis() - 86_400_000L }
    }

    fun abrirSub(s: Sub) { sub = s }
    fun abrirMapa(modo: ModoMapa, daGaragem: Boolean = false) { modoMapa = modo; mapaDaGaragem = daGaragem; aba = Aba.MAPA; sub = null }
    fun abrirPlano(id: String, daGaragem: Boolean) { if (Planejador.abrir(context, id)) abrirMapa(ModoMapa.PLANEJAR, daGaragem) }
    fun novoPlano(destino: String, daGaragem: Boolean) {
        Planejador.novaViagem()
        Planejador.destino = destino
        abrirMapa(ModoMapa.PLANEJAR, daGaragem)
    }
    /** Da viagem planejada direto para conferir a moto, passo a passo. */
    fun conferirMoto() { Oficina.inicio(); Oficina.ir(TelaRev.CONFERIR); aba = Aba.REVISAO; sub = null }
    fun voltarDoMapa() {
        if (modoMapa == ModoMapa.PLANEJAR && Planejador.calculando) { Planejador.cancelarMontagem(); return }
        if (modoMapa == ModoMapa.PLANEJAR && Planejador.editando && Planejador.plano != null) { Planejador.editando = false; return }
        modoMapa = ModoMapa.INICIO
        if (mapaDaGaragem) { mapaDaGaragem = false; aba = Aba.GARAGEM }
    }
    BackHandler(enabled = sub != null || aba != Aba.GARAGEM) {
        when {
            sub != null -> sub = null
            aba == Aba.MAPA && modoMapa != ModoMapa.INICIO -> voltarDoMapa()
            else -> aba = Aba.GARAGEM
        }
    }

    // O plano pronto ocupa a tela inteira: no lugar das abas fica o botão de começar a viagem.
    val planoAberto = sub == null && aba == Aba.MAPA && modoMapa == ModoMapa.PLANEJAR && Planejador.plano != null && !Planejador.editando
    val rodape = if (planoAberto) Parede else Fundo
    val rodapeClaro = !Tema.escuro && !planoAberto
    SideEffect {
        val janela = (context as? Activity)?.window ?: return@SideEffect
        janela.navigationBarColor = rodape.toArgb()
        WindowCompat.getInsetsController(janela, janela.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = rodapeClaro
        }
    }

    Column(Modifier.fillMaxSize().background(Fundo)) {
        Box(Modifier.weight(1f)) {
            val fechar = { sub = null }
            when (sub) {
                Sub.CHECKLIST -> Folha(sub) { TelaChecklist(store, mudou = { docs = store.loadDocumentos(); conferir() }, voltar = fechar) }
                Sub.CONQUISTAS -> Folha(sub) {
                    TelaConquistas(dados(), conquistas, fechar)
                }
                Sub.MOTO -> TelaMoto(moto, cor, voltar = if (moto.kmAtual > 0) fechar else null) { m, perfil, tipo, novaCor ->
                    EstiloMoto.tipo = tipo
                    store.guardarCadastro(perfil, tipo)
                    cor = novaCor
                    store.saveCorMoto(novaCor.id)
                    salvarMoto(m, outraMoto = m.modelo != moto.modelo)
                    sub = null
                    aba = Aba.GARAGEM
                }
                Sub.AJUSTES -> Folha(sub) {
                    Titulo("Ajustes", voltar = fechar)
                    CartaoAparencia()
                    ChaveIa()
                    CartaoBackup()
                }
                Sub.PASSAPORTE -> Folha(sub) { TelaPassaporte(store, mudou = { conferir() }, voltar = fechar) }
                Sub.DESAFIOS -> Folha(sub) { TelaDesafios(store, moto, versaoProvas, { fim -> conferirProvas(fim) }, mudou = { conferir() }, voltar = fechar) }
                Sub.VIAGENS -> Folha(sub) {
                    TelaViagens(
                        viagens, cor, store,
                        apagar = { v ->
                            viagens = viagens.filter { it.id != v.id }
                            store.saveViagens(viagens)
                            apagarPercurso(context, v.id)
                        },
                        voltar = fechar,
                    )
                }
                Sub.EMERGENCIA -> Folha(sub) { TelaEmergencia(store, voltar = fechar) }
                Sub.DIARIO -> Folha(sub) { TelaDiario(store, voltar = fechar) }
                Sub.RETROSPECTIVA -> Folha(sub) { TelaRetrospectiva(store, viagens, lista, manutencoes, conquistas, cor, voltar = fechar) }
                null -> when (aba) {
                    Aba.GARAGEM -> TelaGaragem(
                        moto, lista, itens, docs, cor, novas,
                        medalhas = CONQUISTAS.count { !it.aviso && it.id in conquistas },
                        visitados = visitados, proxima = proxima,
                        salvar = ::salvarMoto,
                        trocarOleo = { km ->
                            registrarServico(itens, setOf("oleo"), km).let { (m, novos) -> registrarManutencao(m, novos) }
                        },
                        fecharNovas = { novas = emptyList() },
                        anotarNivel = { completou -> salvarItens(itens.map { if (it.temNivel) it.comNivel(moto.kmAtual, completou, System.currentTimeMillis()) else it }) },
                        estranhos = estranhos, arrumarKm = ::corrigirKms, aceitarKm = ::aceitarKm,
                        irConsumo = { aba = Aba.CONSUMO },
                        irChecklist = { abrirSub(Sub.CHECKLIST) },
                        irConquistas = { novas = emptyList(); abrirSub(Sub.CONQUISTAS) },
                        irDiario = { abrirSub(Sub.DIARIO) },
                        irRevisao = { aba = Aba.REVISAO },
                        irMapa = { abrirMapa(ModoMapa.INICIO) },
                        irGravar = { abrirMapa(ModoMapa.GRAVAR, daGaragem = true) },
                        irEmergencia = { abrirSub(Sub.EMERGENCIA) },
                        irViagem = { abrirPlano(it, daGaragem = true) },
                        planejar = { novoPlano("", daGaragem = true) },
                    )
                    Aba.CONSUMO -> Folha(aba) {
                        TelaConsumo(
                            moto, lista,
                            estranhos = estranhos, kmInicial = store.loadKmInicial(), corrigirKms = ::corrigirKms, aceitarKm = ::aceitarKm,
                            salvar = { a, daFoto ->
                                val nova = lista + a
                                store.conferiuKm(listOf(a.data)) // passou pela pergunta antes de chegar aqui
                                lista = nova
                                store.saveAbastecimentos(nova)
                                val odo = a.odometro.toInt()
                                if (odo > moto.kmAtual) salvarMoto(moto.copy(kmAtual = odo)) else conferir()
                                if (daFoto) provarKm(odo)
                            },
                            alterar = { nova ->
                                // Apagou um que estava com o km errado: a moto volta para o último km que combina
                                val sairam = estranhos.filter { e -> nova.none { it.data == e.data } }
                                lista = nova
                                store.saveAbastecimentos(nova)
                                estranhos = store.kmsEstranhos(nova)
                                consertar(Conserto(sairam.map { it.km to it.antes }))
                            },
                        )
                    }
                    Aba.MAPA -> TelaMapa(
                        modoMapa, { modoMapa = it }, moto, lista, cor, visitados, carimbos, proxima,
                        irGaragem = { aba = Aba.GARAGEM },
                        planejar = { novoPlano(it, daGaragem = false) },
                        abrirPlano = { abrirPlano(it, daGaragem = false) },
                        abrirEmergencia = { abrirSub(Sub.EMERGENCIA) },
                        abrirViagens = { abrirSub(Sub.VIAGENS) },
                        abrirChecklist = { abrirSub(Sub.CHECKLIST) },
                        conferirMoto = ::conferirMoto,
                        somarKm = { km ->
                            salvarMoto(moto.copy(kmAtual = moto.kmAtual + km.toInt()))
                            provarKm((store.loadKmProvado() ?: store.loadKmInicial()) + km.toInt())
                        },
                        voltar = ::voltarDoMapa,
                    )
                    Aba.REVISAO -> TelaRevisao(
                        moto, cor, itens, manutencoes, lista, proxima, ::registrarManutencao, ::salvarItens,
                        mudarKm = { km, daFoto -> salvarMoto(moto.copy(kmAtual = km)); if (daFoto) provarKm(km) },
                        abrirPlano = { abrirPlano(it, daGaragem = false) }, mudarMoto = { abrirSub(Sub.MOTO) },
                    )
                    Aba.MAIS -> Folha(aba) { TelaMais(::abrirSub) }
                }
            }
        }
        if (!planoAberto) BarraDeAbas(aba) { a ->
            if (a == Aba.MAPA) { modoMapa = ModoMapa.INICIO; mapaDaGaragem = false }
            if (a == Aba.REVISAO) Oficina.inicio()
            aba = a
            sub = null
        }
    }
}

/** Uma tela comum: rola inteira e começa do topo cada vez que a [chave] muda. */
@Composable
private fun Folha(chave: Any?, conteudo: @Composable ColumnScope.() -> Unit) = key(chave) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = conteudo,
    )
}

/** As abas de baixo. A letra não cresce com o modo "letras grandes", para os cinco nomes caberem. */
@Composable
private fun BarraDeAbas(atual: Aba, ir: (Aba) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Fundo).padding(top = 4.dp, bottom = 5.dp)) {
        Aba.values().forEach { a ->
            val on = a == atual
            val tinta = if (!on) Slate else if (Tema.escuro) Yellow else DarkOrange
            Column(
                Modifier.weight(1f).heightIn(min = 56.dp).clickable(role = Role.Tab) { ir(a) }.semantics { selected = on },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
            ) {
                Icone(a.icone, tinta)
                TextoJusto(a.titulo, TextStyle(fontFamily = Barlow, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = tinta))
            }
        }
    }
}

/** Título da tela. Com [voltar], a seta fica na mesma linha. */
@Composable
fun Titulo(t: String, sub: String? = null, voltar: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(if (voltar == null) 4.dp else 0.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // A seta tem 48 dp de área de toque; o desenho dela alinha com a margem da tela
            if (voltar != null) BotaoVoltar(voltar, DarkOrange, Modifier.offset(x = (-14).dp))
            Text(t, style = pixel(30), modifier = if (voltar != null) Modifier.offset(x = (-12).dp) else Modifier)
        }
        if (sub != null) Text(sub, style = body(15, Slate))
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

/** Configuração da leitura das fotos por IA (chave gratuita do Google AI Studio). */
@Composable
fun ChaveIa() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var chave by remember { mutableStateOf(store.loadChave()) }
    var salvo by remember { mutableStateOf<String?>(null) }
    PixelCard {
        Text("Leitura das fotos por IA", style = pixel(19))
        Text(
            "Para o app ler a bomba e o painel, crie uma chave gratuita em aistudio.google.com/apikey (entre com sua conta Google, toque em Create API key) e cole aqui. Ela fica só neste celular.",
            style = body(13, Slate),
        )
        OutlinedTextField(
            value = chave,
            onValueChange = { chave = it; salvo = null },
            label = { Text("Chave da API do Gemini") },
            singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { store.saveChave(chave); salvo = if (chave.isBlank()) "Chave removida." else "Chave salva!" }) {
                Text("Salvar chave", style = body(14, DarkOrange))
            }
            if (chave.isNotBlank()) {
                TextButton(onClick = { chave = ""; store.saveChave(""); salvo = "Chave removida." }) {
                    Text("Remover", style = body(14, Slate))
                }
            }
        }
        salvo?.let { Text(it, style = body(13, Green)) }
    }
}

/** Modo noturno e letras grandes (a escolha fica salva). */
@Composable
fun CartaoAparencia() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    PixelCard {
        Text("Aparência", style = pixel(19))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("auto" to "Automático", "claro" to "Claro", "escuro" to "Noturno").forEach { (id, nome) ->
                val on = Tema.modo == id
                Opcao(nome, on, Modifier.weight(1f)) { Tema.modo = id; store.salvarTexto("tema", id) }
            }
        }
        Text("Automático segue o modo escuro do celular. Na garagem, tocar na luminária também acende e apaga a luz.", style = body(13, Slate))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Switch) {
                Tema.grande = !Tema.grande; store.salvarTexto("grande", if (Tema.grande) "1" else "0")
            },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = Tema.grande, onCheckedChange = {
                Tema.grande = it; store.salvarTexto("grande", if (it) "1" else "0")
            }, colors = CheckboxDefaults.colors(checkedColor = Orange))
            Text("Letras e botões grandes (bom para usar de luva)", style = body(14))
        }
    }
}

// ---------- Quando o app fecha sozinho ----------

private fun arquivoDeErro(context: android.content.Context) = java.io.File(context.filesDir, "ultimo_erro.txt")

/** Se o app fechar por erro, guarda o motivo para mostrar na próxima vez que abrir. */
fun guardarErros(context: android.content.Context) {
    val anterior = Thread.getDefaultUncaughtExceptionHandler()
    val app = context.applicationContext
    Thread.setDefaultUncaughtExceptionHandler { thread, erro ->
        try {
            val pilha = android.util.Log.getStackTraceString(erro).lines().take(40).joinToString("\n")
            arquivoDeErro(app).writeText("Rodaê ${BuildConfig.VERSION_NAME} · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}\n$pilha")
        } catch (_: Exception) { }
        anterior?.uncaughtException(thread, erro)
    }
}

/** Na abertura seguinte a um erro, mostra o motivo e deixa mandar para quem está consertando. */
@Composable
fun AvisoDeErro() {
    val context = LocalContext.current
    var texto by remember { mutableStateOf(arquivoDeErro(context).takeIf { it.exists() }?.readText()) }
    val t = texto ?: return
    fun fechar() { arquivoDeErro(context).delete(); texto = null }
    AlertDialog(
        onDismissRequest = ::fechar,
        title = { Text("O app fechou da última vez", style = pixel(20)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Mande o texto do erro para corrigir. Não tem nenhum dado seu nele.", style = body(14))
                Text(t.lines().take(6).joinToString("\n"), style = body(11, Slate))
            }
        },
        confirmButton = { TextButton(onClick = { compartilharTexto(context, t); fechar() }) { Text("Mandar o erro") } },
        dismissButton = { TextButton(onClick = ::fechar) { Text("Fechar") } },
    )
}
