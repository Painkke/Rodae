package com.painkke.rodae

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.core.content.ContextCompat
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
import androidx.compose.foundation.layout.size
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
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.ui.res.imageResource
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
        guardarErros(this)
        val store = Store(this)
        Tema.modo = store.prefsTexto("tema") ?: "claro"
        Tema.grande = store.prefsTexto("grande") == "1"
        EstiloMoto.tipo = tipoMoto(store.prefsTexto("tipoMoto"))
        setContent {
            val sistema = isSystemInDarkTheme()
            SideEffect { Tema.sistemaEscuro = sistema }
            val esquema = if (Tema.escuro) {
                darkColorScheme(primary = Orange, secondary = Yellow, background = Fundo, surface = CartaoFundo, onSurface = Tinta, onBackground = Tinta)
            } else {
                lightColorScheme(primary = Navy, secondary = Orange, background = Cream)
            }
            val padrao = androidx.compose.material3.Typography()
            val letras = androidx.compose.material3.Typography(
                bodyLarge = padrao.bodyLarge.copy(fontFamily = Barlow),
                bodyMedium = padrao.bodyMedium.copy(fontFamily = Barlow),
                bodySmall = padrao.bodySmall.copy(fontFamily = Barlow),
                labelLarge = padrao.labelLarge.copy(fontFamily = Barlow, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                labelMedium = padrao.labelMedium.copy(fontFamily = Barlow),
                labelSmall = padrao.labelSmall.copy(fontFamily = Barlow),
                titleLarge = padrao.titleLarge.copy(fontFamily = BarlowCondensed, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                titleMedium = padrao.titleMedium.copy(fontFamily = Barlow, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                headlineSmall = padrao.headlineSmall.copy(fontFamily = BarlowCondensed, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
            )
            MaterialTheme(colorScheme = esquema, typography = letras) {
                RodaeApp()
                AvisoDeErro()
                JanelaPostar()
            }
        }
    }
}

enum class Aba(val titulo: String, val icone: List<String>) {
    PAINEL("Painel", ICON_HOME),
    CONSUMO("Abastecer", ICON_FUEL),
    MAPA("Mapa", ICON_PIN),
    REVISAO("Revisão", ICON_WRENCH),
    MAIS("Mais", ICON_MAIS),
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
    var cor by remember { mutableStateOf(corMoto(store.loadCorMoto())) }
    var docs by remember { mutableStateOf(store.loadDocumentos()) }
    var novas by remember { mutableStateOf<List<Conquista>>(emptyList()) }
    var aba by remember { mutableStateOf(if (store.loadMoto().kmAtual == 0) Aba.MAIS else Aba.PAINEL) }
    var sub by remember { mutableStateOf(if (store.loadMoto().kmAtual == 0) Sub.MOTO else null) }
    var modoMapa by remember { mutableStateOf(ModoMapa.PERTO) }
    var viagens by remember { mutableStateOf(store.loadViagens()) }
    val rolagem = rememberScrollState()

    fun dados() = DadosConquista(moto, store.loadKmInicial(), lista, manutencoes, store.checklistJaCompleto(), docs, viagens, store.loadCarimbos())

    /** Confere conquistas novas depois de qualquer mudança. */
    fun conferir() {
        if (store.loadKmInicial() == 0 && moto.kmAtual > 0) {
            val menor = (lista.map { it.odometro.toInt() }.filter { it > 0 } + moto.kmAtual).min()
            store.saveKmInicial(menor)
        }
        val n = sincronizarConquistas(store, dados())
        if (n.isNotEmpty()) {
            conquistas = store.loadConquistas()
            novas = n
        }
    }

    fun salvarMoto(m: Moto) {
        val primeiraVez = moto.kmAtual == 0 && m.kmAtual > 0
        moto = m
        store.saveMoto(m)
        if (primeiraVez && !store.temItens()) {
            itens = itensPadrao(m)
            store.saveItens(itens)
        }
        conferir()
    }
    fun salvarItens(l: List<ItemRevisao>) { itens = l; store.saveItens(l) }
    fun registrarManutencao(m: Manutencao, novosItens: List<ItemRevisao>) {
        manutencoes = manutencoes + m
        store.saveManutencoes(manutencoes)
        salvarItens(novosItens)
        if (m.km > moto.kmAtual) salvarMoto(moto.copy(kmAtual = m.km)) else conferir()
    }

    val pedirAviso = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    LaunchedEffect(Unit) {
        // Grava os itens da revisão na primeira vez (senão a "última troca" andaria junto com o km).
        if (!store.temItens() && moto.kmAtual > 0) store.saveItens(itens)
        conferir()
        agendarAvisos(context)
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pedirAviso.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(aba, sub) { rolagem.scrollTo(0) }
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
    fun abrirSub(s: Sub) { aba = Aba.MAIS; sub = s }

    Column(Modifier.fillMaxSize().background(Fundo)) {
        if (aba == Aba.MAPA && sub == null) {
            Box(Modifier.weight(1f)) {
                TelaMapa(
                    modoMapa, { modoMapa = it }, moto, lista,
                    abrirEmergencia = { abrirSub(Sub.EMERGENCIA) },
                    abrirViagens = { abrirSub(Sub.VIAGENS) },
                    somarKm = { km -> salvarMoto(moto.copy(kmAtual = moto.kmAtual + km.toInt())) },
                    abrirChecklist = { abrirSub(Sub.CHECKLIST) },
                )
            }
        } else Column(
            Modifier
                .weight(1f)
                .verticalScroll(rolagem)
                .padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val voltarMais = { sub = null }
            when (sub) {
                Sub.CHECKLIST -> TelaChecklist(store, mudou = { docs = store.loadDocumentos(); conferir() }, voltar = voltarMais)
                Sub.CONQUISTAS -> {
                    TextButton(onClick = voltarMais) { Text("‹ Voltar", style = body(14, DarkOrange)) }
                    TelaConquistas(dados(), conquistas)
                }
                Sub.MOTO -> {
                    TextButton(onClick = voltarMais) { Text("‹ Voltar", style = body(14, DarkOrange)) }
                    TelaMoto(
                        moto, cor,
                        mudarCor = { cor = it; store.saveCorMoto(it.id) },
                    ) { salvarMoto(it); sub = null; aba = Aba.PAINEL }
                }
                Sub.PASSAPORTE -> TelaPassaporte(store, mudou = { conferir() }, voltar = voltarMais)
                Sub.DESAFIOS -> TelaDesafios(store, moto, mudou = { conferir() }, voltar = voltarMais)
                Sub.VIAGENS -> TelaViagens(
                    viagens, cor, store,
                    apagar = { v ->
                        viagens = viagens.filter { it.id != v.id }
                        store.saveViagens(viagens)
                        apagarPercurso(context, v.id)
                    },
                    voltar = voltarMais,
                )
                Sub.EMERGENCIA -> TelaEmergencia(store, voltar = voltarMais)
                Sub.DIARIO -> TelaDiario(store, voltar = voltarMais)
                Sub.RETROSPECTIVA -> TelaRetrospectiva(store, viagens, lista, manutencoes, conquistas, cor, voltar = voltarMais)
                null -> when (aba) {
                    Aba.PAINEL -> Painel(
                        moto, lista, itens, docs, cor, novas,
                        salvar = ::salvarMoto,
                        trocarOleo = { km ->
                            val oleo = itens.firstOrNull { it.id == "oleo" }
                            val noPrazo = if (oleo != null && oleo.restante(km) >= 0) listOf("oleo") else emptyList()
                            registrarManutencao(
                                Manutencao(System.currentTimeMillis(), km, listOf("oleo"), 0.0, noPrazo),
                                itens.map { if (it.id == "oleo") it.copy(ultima = km) else it },
                            )
                        },
                        irConsumo = { aba = Aba.CONSUMO },
                        irChecklist = { abrirSub(Sub.CHECKLIST) },
                        irConquistas = { novas = emptyList(); abrirSub(Sub.CONQUISTAS) },
                        fecharNovas = { novas = emptyList() },
                        irGravar = { modoMapa = ModoMapa.GRAVAR; aba = Aba.MAPA },
                        irEmergencia = { abrirSub(Sub.EMERGENCIA) },
                        proximaViagem = remember(aba, Planejador.versaoLista) {
                            listarPlanos(context).firstOrNull { it.saida >= System.currentTimeMillis() - 86_400_000L }
                        },
                        irViagem = { id -> if (Planejador.abrir(context, id)) { modoMapa = ModoMapa.PLANEJAR; aba = Aba.MAPA } },
                        planejar = { Planejador.novaViagem(); modoMapa = ModoMapa.PLANEJAR; aba = Aba.MAPA },
                    )
                    Aba.CONSUMO -> TelaConsumo(
                        moto, lista,
                        salvar = { a ->
                            val nova = lista + a
                            lista = nova
                            store.saveAbastecimentos(nova)
                            val odo = a.odometro.toInt()
                            if (odo > moto.kmAtual) salvarMoto(moto.copy(kmAtual = odo)) else conferir()
                        },
                        alterar = { nova -> lista = nova; store.saveAbastecimentos(nova); conferir() },
                    )
                    Aba.REVISAO -> TelaRevisao(moto, itens, manutencoes, lista, ::registrarManutencao, ::salvarItens)
                    Aba.MAIS -> TelaMais(::abrirSub)
                    Aba.MAPA -> {}
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .background(CartaoFundo)
                .border(width = 3.dp, color = Borda)
                .padding(horizontal = 4.dp, vertical = 6.dp)
        ) {
            Aba.values().forEach { a ->
                val on = a == aba
                Column(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Tab) { aba = a; sub = null },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    PixelSprite(a.icone, 2.dp, if (on) Orange else Slate)
                    Spacer(Modifier.height(4.dp))
                    Text(a.titulo, style = pixel(11, if (on) DarkOrange else Slate), maxLines = 1)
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
fun Painel(
    moto: Moto,
    lista: List<Abastecimento>,
    itens: List<ItemRevisao>,
    docs: Documentos,
    cor: CorMoto,
    novas: List<Conquista>,
    salvar: (Moto) -> Unit,
    trocarOleo: (Int) -> Unit,
    irConsumo: () -> Unit,
    irChecklist: () -> Unit,
    irConquistas: () -> Unit,
    fecharNovas: () -> Unit,
    irGravar: () -> Unit,
    irEmergencia: () -> Unit,
    proximaViagem: ResumoPlano? = null,
    irViagem: (String) -> Unit = {},
    planejar: () -> Unit = {},
) {
    var editarKm by remember { mutableStateOf(false) }
    var confirmarOleo by remember { mutableStateOf(false) }
    val consumo = consumoMedio(moto, lista)
    val autonomia = consumo * moto.tanque
    val oleo = itens.firstOrNull { it.id == "oleo" }
    val restante = oleo?.restante(moto.kmAtual) ?: oleoRestante(moto)
    val usado = oleo?.usado(moto.kmAtual) ?: (1f - restante.toFloat() / moto.intervaloOleo.coerceAtLeast(1))
    val avisos = itensPertoDeVencer(itens, moto.kmAtual).map {
        val r = it.restante(moto.kmAtual)
        if (r <= 0) "${it.nome}: vencido há ${fmtInt(-r)} km" else "${it.nome}: faltam ${fmtInt(r)} km"
    } + documentosPertoDeVencer(docs).map { (nome, dias) -> textoPrazo(nome, dias) } +
        listOfNotNull(pioraNoConsumo(lista)?.let { "Consumo piorou ${fmt(it * 100, 0)}% no último tanque" })

    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            androidx.compose.foundation.Image(
                androidx.compose.ui.graphics.ImageBitmap.imageResource(R.drawable.marca_capacete), null,
                Modifier.size(36.dp), filterQuality = androidx.compose.ui.graphics.FilterQuality.None,
            )
            Text("RODAÊ", style = marca(26))
        }
        Column(horizontalAlignment = Alignment.End) {
            Text("v0.10.1 · protótipo", style = pixel(13, DarkOrange))
            val ctxTema = LocalContext.current
            Box(
                Modifier
                    .padding(top = 6.dp)
                    .border(2.dp, Borda)
                    .background(CartaoFundo)
                    .clickable(role = Role.Switch) {
                        Tema.modo = if (Tema.escuro) "claro" else "escuro"
                        Store(ctxTema).salvarTexto("tema", Tema.modo)
                    }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) { Text(if (Tema.escuro) "☀ Modo claro" else "☾ Modo noturno", style = body(13)) }
        }
    }

    if (novas.isNotEmpty()) {
        Column(
            Modifier.fillMaxWidth().background(Navy).clickable(role = Role.Button, onClick = irConquistas).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                PixelSprite(MEDALHA, 2.dp)
                Column(Modifier.weight(1f)) {
                    Text(if (novas.size == 1) "CONQUISTA DESBLOQUEADA" else "${novas.size} CONQUISTAS DESBLOQUEADAS", style = pixel(13, Yellow))
                    Text(novas.joinToString(", ") { it.nome }, style = pixel(18, Cream))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = irConquistas) { Text("Ver conquistas", style = body(13, Yellow)) }
                TextButton(onClick = fecharNovas) { Text("Fechar", style = body(13, Color(0xFFC3CADB))) }
            }
        }
    }

    PixelCard {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.background(Cream).border(2.dp, Borda).padding(10.dp)) {
                MotoSprite(cor, 96.dp)
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Minha moto", style = body(13, Slate))
                Text(moto.modelo, style = pixel(22))
                Text("${fmtInt(moto.kmAtual)} km no hodômetro", style = body(14))
            }
        }
        TextButton(onClick = { editarKm = true }) { Text("Atualizar hodômetro", style = body(14, DarkOrange)) }
    }

    if (avisos.isNotEmpty()) {
        Column(
            Modifier.fillMaxWidth().background(AvisoFundo).border(3.dp, DarkOrange).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("ATENÇÃO", style = pixel(14, DarkOrange))
            avisos.forEach { Text(it, style = body(14)) }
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
                PixelSprite(ICON_DROP, 2.dp, Tinta)
                Text("Troca de óleo", style = body(13, Slate))
            }
            Text("${fmtInt(restante.coerceAtLeast(0))} km", style = pixel(26))
            PixelBar(usado, corDoUso(usado))
            Text("para a próxima troca", style = body(12, Slate))
        }
    }

    if (proximaViagem != null) {
        val dias = java.time.temporal.ChronoUnit.DAYS.between(
            java.time.LocalDate.now(),
            java.time.Instant.ofEpochMilli(proximaViagem.saida).atZone(java.time.ZoneId.systemDefault()).toLocalDate(),
        )
        Column(
            Modifier.fillMaxWidth().background(Navy).border(2.dp, Borda)
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Abrir o plano") { irViagem(proximaViagem.id) }
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text("PRÓXIMA VIAGEM", style = body(12, Yellow, androidx.compose.ui.text.font.FontWeight.SemiBold))
            Text(proximaViagem.titulo, style = pixel(22, Cream))
            Text(
                "${fmtDia(proximaViagem.saida)} às ${fmtHora(proximaViagem.saida)} · ${proximaViagem.km.toInt()} km · " +
                    when { dias <= 0L -> "é hoje!"; dias == 1L -> "é amanhã"; else -> "faltam $dias dias" },
                style = body(14, Cream),
            )
            Text("Toque para ver o plano", style = body(13, Yellow))
        }
    } else {
        PixelButton("Planejar uma viagem", planejar, bg = CartaoFundo, icon = ICON_PIN)
    }
    PixelButton("Registrar abastecimento", irConsumo, bg = Orange, icon = ICON_FUEL)
    PixelButton("Antes de sair: checklist", irChecklist, bg = Yellow, icon = ICON_CHECK)
    PixelButton("Troquei o óleo", { confirmarOleo = true }, bg = CartaoFundo, icon = ICON_DROP)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        PixelButton(if (TrajetoAtual.gravando) "Gravando…" else "Gravar viagem", irGravar, Modifier.weight(1f), bg = Green, icon = ICON_PIN)
        PixelButton("SOS", irEmergencia, Modifier.weight(0.6f), bg = Vermelho)
    }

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
        val intervalo = oleo?.intervalo ?: moto.intervaloOleo
        AlertDialog(
            onDismissRequest = { confirmarOleo = false },
            title = { Text("Troca de óleo", style = pixel(22)) },
            text = { Text("Registrar a troca com ${fmtInt(moto.kmAtual)} km? A próxima fica para ${fmtInt(moto.kmAtual + intervalo)} km.") },
            confirmButton = {
                TextButton(onClick = { trocarOleo(moto.kmAtual); confirmarOleo = false }) { Text("Registrar") }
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
fun TelaMoto(moto: Moto, cor: CorMoto, mudarCor: (CorMoto) -> Unit, salvar: (Moto) -> Unit) {
    var modelo by remember { mutableStateOf(moto.modelo) }
    var tanque by remember { mutableStateOf(fmt(moto.tanque, 1)) }
    var consumo by remember { mutableStateOf(fmt(moto.consumoPadrao, 0)) }
    var km by remember { mutableStateOf(if (moto.kmAtual > 0) moto.kmAtual.toString() else "") }

    Titulo("Minha moto", "Esses dados calculam autonomia e alertas.")
    CartaoCorMoto(cor, mudarCor)
    PixelCard {
        Campo("Modelo", modelo, { modelo = it }, KeyboardType.Text)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Campo("Tanque", tanque, { tanque = it }, KeyboardType.Decimal, "L", Modifier.weight(1f))
            Campo("Consumo", consumo, { consumo = it }, KeyboardType.Decimal, "km/L", Modifier.weight(1f))
        }
        Campo("Km atual", km, { km = it }, KeyboardType.Number, "km")
        Text("Os intervalos de óleo e das outras trocas ficam na aba Revisão.", style = body(12, Slate))
    }
    PixelButton("Salvar", {
        salvar(
            moto.copy(
                modelo = modelo.ifBlank { "Minha moto" },
                tanque = parseNum(tanque) ?: moto.tanque,
                consumoPadrao = parseNum(consumo) ?: moto.consumoPadrao,
                kmAtual = parseInt(km) ?: moto.kmAtual,
            )
        )
    })
    CartaoAparencia()
    ChaveIa()
    CartaoBackup()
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
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .background(if (on) Orange else CartaoFundo)
                        .border(2.dp, Borda)
                        .clickable(role = Role.RadioButton) { Tema.modo = id; store.salvarTexto("tema", id) },
                    contentAlignment = Alignment.Center,
                ) { Text(nome, style = body(13, if (on) Navy else Tinta)) }
            }
        }
        Text("Automático segue o modo escuro do celular.", style = body(12, Slate))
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
