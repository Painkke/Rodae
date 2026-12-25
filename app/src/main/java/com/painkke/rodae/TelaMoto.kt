package com.painkke.rodae

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/*
 * O cadastro da moto: a pessoa escreve o modelo e o app preenche o resto, da lista dele ou da internet.
 * Sem a chave da IA, a ficha vem de uma página que a pessoa abre aqui mesmo, de uma foto do manual ou da mão
 * dela. Tudo pode ser corrigido com um toque.
 */

private enum class PassoMoto { ESCOLHER, ANO, BUSCANDO, JEITO, PESQUISA, FOTO, FICHA }

@Composable
fun TelaMoto(moto: Moto, cor: CorMoto, voltar: (() -> Unit)?, salvar: (Moto, PerfilMoto, TipoMoto, CorMoto) -> Unit) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val primeira = moto.kmAtual == 0
    val portao = rememberPortaoDoKm()
    var passo by rememberSaveable { mutableStateOf(if (primeira) PassoMoto.ESCOLHER else PassoMoto.FICHA) }
    val minha = remember { FichaMoto(moto.modelo, EstiloMoto.tipo, store.perfilAtual(), moto.tanque, moto.consumoPadrao, origem = OrigemFicha.SALVA) }
    // Se o celular fechar o app enquanto a câmera está aberta, a moto escolhida volta com a foto
    var nomeSalvo by rememberSaveable { mutableStateOf("") }
    var detalheSalvo by rememberSaveable { mutableStateOf("") }
    var ficha by remember {
        mutableStateOf(
            if (nomeSalvo.isNotEmpty()) fichaEmBranco(nomeSalvo, detalhe = detalheSalvo)
            else if (primeira) null
            else minha,
        )
    }
    var corNova by remember { mutableStateOf(cor) }
    var km by rememberSaveable { mutableStateOf(if (moto.kmAtual > 0) moto.kmAtual.toString() else "") }
    var texto by remember { mutableStateOf("") }
    var modelo by remember { mutableStateOf<ModeloFipe?>(null) }
    var ano by remember { mutableStateOf<Int?>(null) }
    var aviso by remember { mutableStateOf<String?>(null) }
    var foto by rememberSaveable { mutableStateOf("") }
    var daFoto by remember { mutableStateOf(DadosDaFicha()) }
    /** De onde a pessoa abriu a pesquisa ou a foto: voltar leva para lá. */
    var antes by rememberSaveable { mutableStateOf(PassoMoto.JEITO) }

    LaunchedEffect(Unit) {
        BuscaMoto.atualizarLista(context)
        // O celular tinha fechado o app no meio: o modelo e a busca se perderam, então recomeça por eles
        if (modelo == null && passo in setOf(PassoMoto.ANO, PassoMoto.BUSCANDO) || ficha == null) passo = PassoMoto.ESCOLHER
    }
    DisposableEffect(Unit) { onDispose { BuscaMoto.parar() } }

    fun usar(f: FichaMoto, recado: String? = null) { ficha = f; nomeSalvo = f.nome; detalheSalvo = f.detalhe; aviso = recado; passo = PassoMoto.FICHA }
    /** Sem ficha pronta: a pessoa escolhe como quer pôr. */
    fun escolherJeito(nome: String, detalhe: String = "", recado: String? = null) {
        ficha = fichaEmBranco(nome, detalhe = detalhe)
        nomeSalvo = nome; detalheSalvo = detalhe
        foto = ""; daFoto = DadosDaFicha()
        aviso = recado; passo = PassoMoto.JEITO
    }
    fun completar(d: DadosDaFicha, de: OrigemFicha, fontes: List<Pair<String, String>> = emptyList()) {
        val f = ficha ?: return
        val nova = f.completar(d, de, fontes)
        usar(nova, if (nova === f) "A ficha já tinha esses dados. Para trocar algum, toque na linha dele." else null)
    }
    fun abrir(p: PassoMoto) { antes = passo; passo = p }
    fun buscarFicha(m: ModeloFipe, a: Int?) {
        ano = a
        val chave = store.loadChave()
        val detalhe = if (a != null) "modelo $a" else ""
        if (chave.isBlank()) {
            escolherJeito(m.nome, detalhe)
            return
        }
        passo = PassoMoto.BUSCANDO
        BuscaMoto.ficha(
            chave, m.nome, a,
            ok = { usar(it) },
            erro = { escolherJeito(m.nome, detalhe, "$it Mas dá para pôr a ficha de outro jeito.") },
        )
    }
    fun trocar() { texto = ""; foto = ""; daFoto = DadosDaFicha(); passo = PassoMoto.ESCOLHER }
    val atras: (() -> Unit)? = when (passo) {
        PassoMoto.FICHA -> if (ficha?.origem in setOf(OrigemFicha.MAO, OrigemFicha.PAGINA, OrigemFicha.FOTO)) ({ aviso = null; passo = PassoMoto.JEITO }) else if (primeira) ::trocar else voltar
        PassoMoto.PESQUISA, PassoMoto.FOTO -> ({ passo = antes })
        // Desistiu de trocar: fica a moto que já estava salva
        PassoMoto.ESCOLHER -> if (primeira) voltar else ({ ficha = minha; nomeSalvo = ""; aviso = null; passo = PassoMoto.FICHA })
        else -> ({ BuscaMoto.parar(); passo = PassoMoto.ESCOLHER })
    }
    BackHandler(atras != null && !(passo == PassoMoto.FICHA && atras === voltar)) { atras?.invoke() }

    // Essas duas ocupam a tela toda
    val atual = ficha
    if (passo == PassoMoto.PESQUISA && atual != null) {
        TelaPesquisa(atual.nome, atual.anoDoModelo, { passo = antes }) { p -> completar(p.dados, OrigemFicha.PAGINA, listOf(p.titulo to p.url)) }
        return
    }
    if (passo == PassoMoto.FOTO && atual != null) {
        TelaFotoDaFicha(foto, { foto = it }, daFoto, { daFoto = it.mais(daFoto) }, { passo = antes }) { completar(daFoto, OrigemFicha.FOTO) }
        return
    }

    TelaComFolha(
        alto = { Column(Modifier.fillMaxWidth().background(Topo).padding(bottom = 18.dp)) { TituloEscuro("Minha moto", atras) } },
    ) {
        when (passo) {
            PassoMoto.ESCOLHER -> {
                Escolher(
                    texto, { texto = it }, corNova,
                    daLista = { usar(it.ficha) },
                    daInternet = { modelo = it; passo = PassoMoto.ANO },
                    naoAchei = { escolherJeito(texto.trim()) },
                )
                // Quem já usava o app em outro celular restaura tudo daqui
                if (primeira && texto.isBlank()) CartaoBackup()
            }
            PassoMoto.ANO -> modelo?.let { m -> EscolherAno(m) { buscarFicha(m, it) } }
            PassoMoto.BUSCANDO -> Buscando(modelo?.nome.orEmpty(), ano)
            PassoMoto.JEITO -> ficha?.let { f -> EscolherJeito(f, corNova, aviso, { abrir(PassoMoto.PESQUISA) }, { abrir(PassoMoto.FOTO) }) { aviso = null; passo = PassoMoto.FICHA } }
            PassoMoto.PESQUISA, PassoMoto.FOTO -> {}
            PassoMoto.FICHA -> ficha?.let { f ->
                FichaDaMoto(f, { ficha = it }, corNova, { corNova = it }, km, { km = it }, aviso, ::trocar, { abrir(PassoMoto.PESQUISA) }, { abrir(PassoMoto.FOTO) }) {
                    val digitado = parseInt(km) ?: moto.kmAtual
                    // Trocou de moto: o km de antes não serve para comparar
                    portao.passar(digitado, if (primeira || f.nome.trim() != moto.modelo) 0 else moto.kmAtual, store.diasSemKm()) { certo -> salvar(
                        moto.copy(modelo = f.nome.trim(), tanque = f.tanque ?: moto.tanque, consumoPadrao = f.consumo ?: consumoComum(f.tipo), kmAtual = certo),
                        f.perfil, f.tipo, corNova,
                    ) }
                }
            }
        }
    }
}

// ---------- 1. Escrever e escolher ----------

@Composable
private fun Escolher(texto: String, mudar: (String) -> Unit, cor: CorMoto, daLista: (MotoDaLista) -> Unit, daInternet: (ModeloFipe) -> Unit, naoAchei: () -> Unit) {
    val context = LocalContext.current
    val lista = remember { BuscaMoto.lista(context) }
    val achadas = remember(texto) { procurarNaLista(lista, texto) }
    var net by remember { mutableStateOf<List<ModeloFipe>>(emptyList()) }
    var procurando by remember { mutableStateOf(false) }
    var recado by remember { mutableStateOf<String?>(null) }
    val escreveu = texto.trim().length >= 2

    LaunchedEffect(texto) {
        BuscaMoto.parar()
        recado = null
        net = emptyList()
        procurando = escreveu
        if (!escreveu) return@LaunchedEffect
        delay(600) // espera a pessoa parar de escrever
        BuscaMoto.procurar(context, texto, achou = { net = semRepetir(it, achadas) }) { deuCerto ->
            procurando = false
            recado = when {
                !deuCerto -> "Sem internet agora: só aparecem as motos da lista do app."
                net.isEmpty() && achadas.isEmpty() -> "Não achei com esse nome. Tente a marca e o número, como \"yamaha 250\"."
                else -> null
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Qual é a sua moto?", style = pixel(24))
        Text("Escreva a marca ou o modelo, e o app preenche a ficha.", style = body(15, Slate))
    }
    Campo("Marca ou modelo", texto, mudar, KeyboardType.Text)
    if (!escreveu) return
    Column(Modifier.fillMaxWidth().background(CartaoFundo, FormaPixel).padding(horizontal = 12.dp, vertical = 4.dp)) {
        achadas.forEach { m -> LinhaDeMoto(m.nome, m.ficha.detalhe, m.ficha.tipo, cor) { daLista(m) } }
        if (net.isNotEmpty() || procurando) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icone(IC_MAPA, Slate, 20.dp)
                Text(if (procurando) "Procurando na internet…" else "Achadas na internet", style = body(14, Slate, FontWeight.Bold))
            }
        }
        net.forEach { m -> LinhaDeMoto(m.nome, "toque para escolher o ano", null, cor) { daInternet(m) } }
        recado?.let { Text(it, style = body(15, Slate), modifier = Modifier.padding(vertical = 10.dp)) }
        TextButton(onClick = naoAchei) { Text("Não achei a minha, vou preencher", style = body(16, DarkOrange, FontWeight.Bold)) }
    }
}

@Composable
private fun LinhaDeMoto(nome: String, detalhe: String, tipo: TipoMoto?, cor: CorMoto, tocar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().pontilhado(Borda).clickable(role = Role.Button, onClickLabel = "Escolher", onClick = tocar).heightIn(min = 60.dp).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (tipo != null) MotoImagem(cor, 64.dp, tipo)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(nome, style = body(17, Tinta, FontWeight.Bold))
            if (detalhe.isNotEmpty()) Text(detalhe, style = body(14, Slate))
        }
        Icone(SETA_IR, DarkOrange, 20.dp)
    }
}

// ---------- 2. O ano ----------

@Composable
private fun EscolherAno(m: ModeloFipe, escolher: (Int?) -> Unit) {
    val context = LocalContext.current
    var anos by remember { mutableStateOf<List<Int>?>(null) }
    val aberta = remember { booleanArrayOf(true) }
    DisposableEffect(Unit) { onDispose { aberta[0] = false } }
    // Sem os anos na tabela, segue sem o ano. Se a pessoa já voltou, a resposta atrasada não muda a tela
    LaunchedEffect(m) { BuscaMoto.anos(context, m) { l -> if (aberta[0]) { if (l.isEmpty()) escolher(null) else anos = l } } }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(m.nome, style = pixel(24))
        Text(if (anos == null) "Vendo os anos dela…" else "Qual é o ano do modelo? Está no documento.", style = body(16, Slate))
    }
    anos?.chunked(3)?.forEach { linha ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            linha.forEach { a -> Opcao("$a", false, Modifier.weight(1f), papel = Role.Button) { escolher(a) } }
            repeat(3 - linha.size) { Box(Modifier.weight(1f)) }
        }
    }
    if (anos != null) TextButton(onClick = { escolher(null) }) { Text("Não sei o ano", style = body(16, DarkOrange, FontWeight.Bold)) }
}

// ---------- 3. Buscando ----------

@Composable
private fun Buscando(nome: String, ano: Int?) {
    var pontos by remember { mutableStateOf(1) }
    LaunchedEffect(Unit) { while (true) { delay(500); pontos = pontos % 3 + 1 } }
    Text(nome + if (ano != null) " $ano" else "", style = pixel(24))
    Column(Modifier.fillMaxWidth().background(CartaoFundo, FormaPixel).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Marca(true, 36.dp)
            Text("Marca, modelo e ano", style = body(16, Tinta, FontWeight.Bold))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).background(Orange, FormaPixel), contentAlignment = Alignment.Center) { Icone(IC_BOMBA, Navy, 22.dp) }
            Column(Modifier.weight(1f)) {
                Text("Buscando a ficha" + ".".repeat(pontos), style = body(16, Tinta, FontWeight.Bold))
                Text("Tanque, consumo, freios, motor e transmissão. Leva alguns segundos.", style = body(14, Slate))
            }
        }
    }
}

// ---------- 4. Sem ficha pronta, três jeitos de pôr ----------

@Composable
private fun EscolherJeito(f: FichaMoto, cor: CorMoto, aviso: String?, pesquisar: () -> Unit, foto: () -> Unit, aMao: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Areia, FormaPixel).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        MotoImagem(cor, 110.dp, f.tipo)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(f.nome, style = pixel(22))
            if (f.detalhe.isNotEmpty()) Text(f.detalhe, style = body(14, Slate, FontWeight.SemiBold))
        }
    }
    aviso?.let { Recado(it) }
    val comecou = f.abertos.size < CampoFicha.values().size
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(if (comecou) "Falta um pedaço da ficha" else "Falta a ficha dela", style = pixel(24))
        val o = CampoFicha.values().filter { it in f.abertos }.map { it.comArtigo }
        Text(if (!comecou) "Tanque, consumo, freios, motor e transmissão. Como você quer pôr?" else if (o.isEmpty()) "Já tem tudo. Você ainda pode olhar em outro lugar." else "Falta ${emLista(o)}.", style = body(16, Slate))
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Jeito("Pesquisar na internet", "O app abre a busca e lê a página para você", IC_MAPA, true, pesquisar)
        Jeito("Foto ou print da ficha", "Do manual, da revista ou da tela", IC_CAMERA, false, foto)
        Jeito(if (comecou) "Ver a ficha" else "Preencher à mão", if (comecou) "Conferir e completar com um toque" else "Seis linhas, com ajuda em cada uma", IC_LISTA, false, aMao)
    }
}

@Composable
private fun Jeito(nome: String, detalhe: String, icone: List<String>, principal: Boolean, tocar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(FormaPixel).background(if (principal) Orange else CartaoFundo).clickable(role = Role.Button, onClick = tocar).heightIn(min = 84.dp).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icone(icone, if (principal) Navy else DarkOrange, 32.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(nome, style = body(17, if (principal) Navy else Tinta, FontWeight.Bold))
            Text(detalhe, style = body(14, if (principal) Navy else Slate))
        }
    }
}

// ---------- 5. A ficha ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FichaDaMoto(
    f: FichaMoto, mudar: (FichaMoto) -> Unit, cor: CorMoto, mudarCor: (CorMoto) -> Unit, km: String, mudarKm: (String) -> Unit, aviso: String?, trocar: () -> Unit,
    pesquisar: () -> Unit, verFoto: () -> Unit, salvar: () -> Unit,
) {
    val context = LocalContext.current
    var mudando by remember { mutableStateOf<CampoFicha?>(null) }
    var nomeando by remember { mutableStateOf(false) }
    var tipando by remember { mutableStateOf(false) }
    var fontes by remember { mutableStateOf(false) }
    var falta by remember { mutableStateOf<String?>(null) }
    fun abrir(url: String) { try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { } }

    Row(Modifier.fillMaxWidth().background(CartaoFundo).border(3.dp, Borda).padding(start = 14.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            f.nome.ifBlank { "Que moto é?" }, style = body(17, if (f.nome.isBlank()) DarkOrange else Tinta, FontWeight.Bold),
            modifier = Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Mudar o nome") { nomeando = true }.padding(vertical = 14.dp),
        )
        TextButton(onClick = trocar) { Text("Trocar", style = body(16, DarkOrange, FontWeight.Bold)) }
    }
    Row(
        Modifier.fillMaxWidth().clip(FormaPixel).background(Areia).clickable(role = Role.Button, onClickLabel = "Mudar o tipo da moto") { tipando = true }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        MotoImagem(cor, 140.dp, f.tipo)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val certo = f.origem in setOf(OrigemFicha.LISTA, OrigemFicha.INTERNET, OrigemFicha.PAGINA, OrigemFicha.FOTO)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                if (certo) Icone(CERTO, Green, 18.dp)
                Text(f.origem.selo, style = body(14, if (certo) Green else Slate, FontWeight.Bold))
            }
            Text(f.tipo.nome, style = pixel(24))
            Text(f.detalhe.ifEmpty { "toque para mudar" }, style = body(14, Slate))
        }
    }
    aviso?.let { Recado(it) }

    Column(Modifier.fillMaxWidth().background(CartaoFundo, FormaPixel).padding(horizontal = 14.dp, vertical = 4.dp)) {
        fun palpite(c: CampoFicha) = c in f.palpites
        fun dito(c: CampoFicha, texto: String) = texto.takeIf { c !in f.abertos }
        LinhaDaFicha("Tanque", f.tanque?.let { "${textoNumero(it)} L" }, false) { mudando = CampoFicha.TANQUE }
        LinhaDaFicha("Consumo", f.consumo?.let { "${textoNumero(it)} km/L" }, palpite(CampoFicha.CONSUMO)) { mudando = CampoFicha.CONSUMO }
        LinhaDaFicha("Transmissão", dito(CampoFicha.TRANSMISSAO, f.perfil.transmissao.nome.lowercase()), palpite(CampoFicha.TRANSMISSAO)) { mudando = CampoFicha.TRANSMISSAO }
        LinhaDaFicha("Embreagem", dito(CampoFicha.EMBREAGEM, if (f.perfil.manete) "com manete" else "sem manete"), palpite(CampoFicha.EMBREAGEM)) { mudando = CampoFicha.EMBREAGEM }
        LinhaDaFicha("Freios", dito(CampoFicha.FREIOS, textoDosFreios(f.perfil)), palpite(CampoFicha.FREIOS)) { mudando = CampoFicha.FREIOS }
        LinhaDaFicha("Motor", dito(CampoFicha.MOTOR, if (f.perfil.radiador) "esfria com água" else "esfria a ar"), palpite(CampoFicha.MOTOR), ultima = true) { mudando = CampoFicha.MOTOR }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val conferir = when (f.origem) {
            OrigemFicha.IA -> "A IA respondeu com o que ela sabe, sem abrir página nenhuma. Confira no manual antes de salvar."
            OrigemFicha.INTERNET, OrigemFicha.PAGINA, OrigemFicha.FOTO -> "Confira antes de salvar. Toque na linha para corrigir."
            else -> "Toque em qualquer linha para corrigir."
        }
        Text(conferir, style = body(14, if (f.origem == OrigemFicha.IA) DarkOrange else Slate, if (f.origem == OrigemFicha.IA) FontWeight.SemiBold else FontWeight.Normal))
        if (f.palpites.isNotEmpty()) Text("Onde diz \"mais comum\", ninguém deu o dado: pus o que quase toda ${f.tipo.nome.lowercase()} tem.", style = body(14, Slate))
        f.consumoNoTeste?.let { Text("${if (f.origem == OrigemFicha.LISTA) "Nos testes" else "Na ficha"} ela faz ${textoNumero(it)} km/L. Tirei 15%, porque na rua costuma ser menos. Com dois tanques cheios anotados, vale o consumo da sua.", style = body(14, Slate)) }
        val semResposta = f.abertos - CampoFicha.TANQUE
        if (semResposta.isNotEmpty()) LinkDaFicha(if (semResposta.size == 1) "Não sei ${semResposta.first().comArtigo}: usar o mais comum" else "Não sei o resto: usar o mais comum") { mudar(f.naoSei(semResposta)); falta = null }
        if (f.origem != OrigemFicha.SALVA && f.nome.isNotBlank()) FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            if (f.origem == OrigemFicha.FOTO) LinkDaFicha("Ver a foto", verFoto)
            if (f.fontes.isNotEmpty()) LinkDaFicha(if (f.origem == OrigemFicha.PAGINA) "Ver a página" else "Ver de onde veio") { if (f.fontes.size == 1) abrir(f.fontes[0].second) else fontes = true }
            LinkDaFicha("Pesquisar na internet", pesquisar)
            if (f.origem != OrigemFicha.FOTO) LinkDaFicha("Foto da ficha", verFoto)
        }
    }

    Text("Cor: ${cor.nome.lowercase()}", style = body(16, Tinta, FontWeight.Bold))
    CORES_MOTO.chunked(5).forEach { linha ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            linha.forEach { c ->
                val on = c.id == cor.id
                Box(
                    Modifier.size(48.dp).clickable(role = Role.RadioButton, onClickLabel = c.nome) { mudarCor(c) }
                        .border(if (on) 4.dp else 2.dp, if (on) DarkOrange else Borda).padding(if (on) 7.dp else 5.dp).background(Color(c.principal))
                        .semantics { contentDescription = c.nome + if (on) ", escolhida" else "" },
                )
            }
        }
    }
    Campo("Km que está no painel", km, { mudarKm(it); falta = null }, KeyboardType.Number, "km")
    parseInt(km)?.let { Text("Fica ${fmtInt(it)} km. A casa decimal do painel não entra.", style = body(14, Slate)) }
    falta?.let { Recado(it) }
    PixelButton("Salvar", { faltaNaFicha(f, parseInt(km)).let { if (it == null) salvar() else falta = it } }, Modifier.fillMaxWidth())

    fun corrigir(c: CampoFicha, nova: FichaMoto) { mudar(f.corrigida(c, nova)); mudando = null; falta = null }
    fun perfil(c: CampoFicha, p: PerfilMoto) = corrigir(c, f.copy(perfil = p))
    val p = f.perfil
    fun naoSei(c: CampoFicha): () -> Unit = { mudar(f.naoSei(setOf(c))); mudando = null; falta = null }
    fun <T> atual(c: CampoFicha, v: T): T? = v.takeIf { c !in f.abertos }
    when (val c = mudando) {
        null -> {}
        CampoFicha.TANQUE -> PedirNumero("Quantos litros cabem no tanque?", f.tanque, "L", 1.0..60.0, { mudando = null }) { corrigir(c, f.copy(tanque = it)) }
        CampoFicha.CONSUMO -> PedirNumero("Quantos km ela faz com um litro?", f.consumo, "km/L", 5.0..100.0, { mudando = null }, naoSei(c)) { corrigir(c, f.copy(consumo = it, consumoNoTeste = null)) }
        CampoFicha.TRANSMISSAO -> PedirOpcao("O que leva a força até a roda?", Transmissao.values().map { it.nome to it }, atual(c, p.transmissao), { mudando = null }, naoSei(c)) { perfil(c, p.copy(transmissao = it)) }
        CampoFicha.EMBREAGEM -> PedirOpcao("Tem manete de embreagem?", listOf("Com manete" to true, "Sem manete, automática" to false), atual(c, p.manete), { mudando = null }, naoSei(c)) { perfil(c, p.copy(manete = it)) }
        CampoFicha.FREIOS -> PedirOpcao(
            "Como são os freios?", listOf(true to true, true to false, false to false).map { (a, b) -> textoDosFreios(p.copy(discoFrente = a, discoTras = b)).replaceFirstChar(Char::uppercase) to (a to b) },
            atual(c, p.discoFrente to p.discoTras), { mudando = null }, naoSei(c),
        ) { (a, b) -> perfil(c, p.copy(discoFrente = a, discoTras = b)) }
        CampoFicha.MOTOR -> PedirOpcao("Como o motor esfria?", listOf("A ar, sem radiador" to false, "Com água, tem radiador" to true), atual(c, p.radiador), { mudando = null }, naoSei(c)) { perfil(c, p.copy(radiador = it)) }
    }
    if (nomeando) PedirNome(f.nome, { nomeando = false }) { mudar(f.copy(nome = it)); nomeando = false; falta = null }
    if (tipando) PedirTipo(f.tipo, cor, { tipando = false }) { t ->
        tipando = false
        mudar(f.comTipo(t)) // o que era palpite acompanha; o que a pessoa ou a ficha disse fica
    }
    if (fontes) AlertDialog(
        onDismissRequest = { fontes = false }, title = { Text("De onde veio", style = pixel(20)) },
        text = { Column { f.fontes.forEach { (titulo, url) -> TextButton(onClick = { abrir(url) }) { Text(titulo, style = body(16, DarkOrange, FontWeight.SemiBold)) } } } },
        confirmButton = { TextButton(onClick = { fontes = false }) { Text("Fechar") } },
    )
}

@Composable
private fun LinkDaFicha(texto: String, tocar: () -> Unit) =
    Text(texto, style = body(15, DarkOrange, FontWeight.Bold), modifier = Modifier.clickable(role = Role.Button, onClick = tocar).heightIn(min = 44.dp).padding(vertical = 10.dp))

/** Uma linha da ficha: tocar corrige. Sem [valor], pede para dizer. */
@Composable
private fun LinhaDaFicha(nome: String, valor: String?, palpite: Boolean, ultima: Boolean = false, tocar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().then(if (ultima) Modifier else Modifier.pontilhado(Borda)).clickable(role = Role.Button, onClickLabel = "Corrigir", onClick = tocar).heightIn(min = 50.dp).padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(nome, style = body(16, Slate))
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
            Text(valor ?: "toque para dizer", style = body(16, if (valor == null) DarkOrange else Tinta, FontWeight.Bold), textAlign = TextAlign.End)
            if (palpite && valor != null) Text("mais comum", style = body(13, Slate))
        }
    }
}

@Composable
private fun PedirNumero(pergunta: String, atual: Double?, unidade: String, faixa: ClosedFloatingPointRange<Double>, fechar: () -> Unit, naoSei: (() -> Unit)? = null, pronto: (Double) -> Unit) {
    var t by remember { mutableStateOf(atual?.let(::textoNumero) ?: "") }
    val n = parseNum(t)?.takeIf { it in faixa }
    AlertDialog(
        onDismissRequest = fechar, title = { Text(pergunta, style = pixel(20)) },
        text = { Campo(unidade, t, { t = it }, KeyboardType.Decimal, unidade) },
        confirmButton = { TextButton(onClick = { n?.let(pronto) }, enabled = n != null) { Text("Pronto") } },
        dismissButton = { NaoSeiOuCancelar(naoSei, fechar) },
    )
}

@Composable
private fun PedirNome(atual: String, fechar: () -> Unit, pronto: (String) -> Unit) {
    var t by remember { mutableStateOf(atual) }
    AlertDialog(
        onDismissRequest = fechar, title = { Text("Nome da moto", style = pixel(20)) },
        text = { Campo("Marca e modelo, ou o apelido dela", t, { t = it }, KeyboardType.Text) },
        confirmButton = { TextButton(onClick = { pronto(t.trim()) }, enabled = t.isNotBlank()) { Text("Pronto") } },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}

@Composable
private fun <T> PedirOpcao(pergunta: String, opcoes: List<Pair<String, T>>, atual: T?, fechar: () -> Unit, naoSei: () -> Unit, pronto: (T) -> Unit) {
    AlertDialog(
        onDismissRequest = fechar, title = { Text(pergunta, style = pixel(20)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { opcoes.forEach { (nome, v) -> Opcao(nome, v == atual, Modifier.fillMaxWidth()) { pronto(v) } } } },
        confirmButton = {}, dismissButton = { NaoSeiOuCancelar(naoSei, fechar) },
    )
}

@Composable
private fun NaoSeiOuCancelar(naoSei: (() -> Unit)?, fechar: () -> Unit) = Row {
    if (naoSei != null) TextButton(onClick = naoSei) { Text("Não sei") }
    TextButton(onClick = fechar) { Text("Cancelar") }
}

@Composable
private fun PedirTipo(atual: TipoMoto, cor: CorMoto, fechar: () -> Unit, pronto: (TipoMoto) -> Unit) {
    AlertDialog(
        onDismissRequest = fechar, title = { Text("Que tipo de moto é?", style = pixel(20)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                TipoMoto.values().forEach { t ->
                    val on = t == atual
                    Row(
                        Modifier.fillMaxWidth().clip(FormaPixel).background(if (on) Orange else Areia).clickable(role = Role.RadioButton, onClickLabel = t.nome) { pronto(t) }.padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        MotoImagem(cor, 72.dp, t)
                        Column(Modifier.weight(1f)) {
                            Text(t.nome, style = body(16, if (on) Navy else Tinta, FontWeight.Bold))
                            Text(t.exemplos, style = body(13, if (on) Navy else Slate))
                        }
                    }
                }
            }
        },
        confirmButton = {}, dismissButton = { TextButton(onClick = fechar) { Text("Cancelar") } },
    )
}
