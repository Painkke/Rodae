package com.painkke.rodae

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Looper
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/*
 * A selfie de prova de uma cidade. A câmera só abre na frente da prefeitura, e o lugar é conferido de novo
 * depois da foto. As regras estão em Prefeituras.kt.
 */

/** Acompanha o GPS enquanto a tela está aberta. */
@SuppressLint("MissingPermission")
@Composable
private fun posicaoAoVivo(ligado: Boolean): Location? {
    val context = LocalContext.current
    var atual by remember { mutableStateOf<Location?>(null) }
    DisposableEffect(ligado) {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val ouvinte = ouvinteDeLocal { l ->
            // A da rede chega antes, mas erra mais: só entra no lugar da do GPS se ela ficou velha
            val a = atual
            if (a == null || l.accuracy <= a.accuracy * 1.5f || l.time - a.time > 15_000) atual = l
        }
        if (ligado) listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER).forEach { p ->
            try { lm.requestLocationUpdates(p, 2000L, 0f, ouvinte, Looper.getMainLooper()) } catch (e: Exception) { }
        }
        onDispose { try { lm.removeUpdates(ouvinte) } catch (e: Exception) { } }
    }
    return atual
}

@Composable
fun TelaSelfie(store: Store, d: Desafio, cidade: String, salvou: (Prova) -> Unit, voltar: () -> Unit) {
    val context = LocalContext.current
    var permitido by remember { mutableStateOf(temLocalizacao(context)) }
    val posicao = posicaoAoVivo(permitido)
    var lugar by remember { mutableStateOf<LugarDaCidade?>(null) }
    var procurando by remember { mutableStateOf(true) }
    var tentativa by remember { mutableIntStateOf(0) }
    var foto by remember { mutableStateOf<Uri?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var trabalhando by remember { mutableStateOf(false) }
    var problema by remember { mutableStateOf<Problema?>(null) }
    var explicacao by remember { mutableStateOf("") }
    var informando by remember { mutableStateOf(false) }

    LaunchedEffect(cidade, tentativa) {
        procurando = true
        Rede.fundo({ store.lugarDaCidade(cidade, d.uf) }, ok = { lugar = it; procurando = false }, erro = { procurando = false })
    }

    /** Depois da foto: pega o GPS de novo, confere, grava a faixa e salva. Longe da prefeitura, não salva. */
    fun processar(uri: Uri) {
        trabalhando = true
        status = "Conferindo onde você está…"
        localizacaoAtual(context, validade = 20_000, soNova = true) { l ->
            if (l == null || l.falsa || l.accuracy > GPS_FRACO_M) {
                trabalhando = false
                status = if (l?.falsa == true) AVISO_GPS_FALSO else "O GPS ficou sem sinal bom na hora da foto. Tire outra em lugar aberto."
                return@localizacaoAtual
            }
            val quando = System.currentTimeMillis()
            Rede.fundo(
                {
                    val detectada = try { Rede.nomeDaCidade(l.ponto()) } catch (e: Exception) { null }
                    val c = conferirLugar(l.ponto(), l.accuracy.toInt(), store.lugarDaCidade(cidade, d.uf), detectada?.let { mesmaCidade(it, cidade, d.uf) }, problema)
                    val base = Prova(cidade, "", quando, l.latitude, l.longitude, detectada, l.accuracy.toInt(), c.veredito, c.metros, c.peloCentro, problema, explicacao.trim())
                    if (c.veredito == Veredito.NAO_VALEU) base
                    else base.copy(arquivo = salvarFotoDeProva(context, uri, d, cidade, quando, l.latitude, l.longitude, c, problema) ?: throw IllegalStateException("não consegui salvar a foto"))
                },
                ok = { p ->
                    trabalhando = false
                    if (p.veredito == Veredito.NAO_VALEU) status = p.motivo().replace(" Não conta no desafio.", " Chegue mais perto e tire outra.")
                    else {
                        store.saveProva(d.id, p)
                        if (p.veredito.naCidade) store.carimbar(listOf("$cidade/${d.uf}"), quando)
                        salvou(p)
                    }
                },
                erro = { trabalhando = false; status = it },
            )
        }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> foto?.let { if (ok) processar(it) } }
    val comLocal = lembrarComLocalizacao { status = "Sem a localização não dá para provar que você está lá." }

    BackHandler(onBack = voltar)
    Titulo("Selfie em $cidade", "Com a moto, na frente da prefeitura.", voltar)

    val c = posicao?.let { conferirLugar(it.ponto(), it.accuracy.toInt(), lugar, null, problema) }
    val fraco = posicao != null && posicao.accuracy > GPS_FRACO_M
    val falso = posicao?.falsa == true
    // Sem internet e sem saber onde é a prefeitura, a foto fica guardada para conferir depois
    val semMapa = lugar?.let { it.prefeituras.isEmpty() && it.centro == null } ?: true
    val libera = posicao != null && !fraco && !falso && !procurando && (c!!.veredito.naCidade || semMapa)

    PixelCard {
        when {
            !permitido -> Text("Libere a localização", style = pixel(24))
            falso -> Text("Localização falsa ligada", style = pixel(24))
            posicao == null -> Text("Procurando o GPS…", style = pixel(24))
            fraco -> Situacao("Sinal fraco do GPS", "± ${distanciaCurta(posicao.accuracy.toInt())}", Yellow, Navy)
            procurando -> Text("Procurando a prefeitura…", style = pixel(24))
            semMapa -> Text("Sem o mapa por aqui", style = pixel(24))
            c!!.veredito == Veredito.AVISO -> Situacao("Pode tirar", "com aviso", Yellow, Navy)
            c.veredito.vale -> Situacao("Você chegou", c.metros?.takeIf { !c.peloCentro }?.let { distanciaCurta(it) } ?: "na cidade", VerdeCerto, Color.White)
            else -> Situacao("Você está longe", distanciaCurta(c.metros ?: 0), Yellow, Navy)
        }
        Text(
            when {
                !permitido -> "O app só libera a selfie quando você está no lugar. Para isso, precisa saber onde você está."
                falso -> AVISO_GPS_FALSO
                posicao == null -> "Fique em lugar aberto. Costuma levar alguns segundos."
                fraco -> "Vá para um lugar aberto. Se não melhorar, confira se o app tem a localização exata liberada."
                procurando -> "Falta só o mapa dizer onde ela fica. Pode levar até 1 minuto."
                semMapa -> "Pode tirar a selfie. Ela fica guardada com o GPS e só conta depois que o app conseguir conferir."
                c!!.veredito == Veredito.AVISO -> "Mostre na foto o que você encontrou: a fachada, a placa ou o prédio novo. Vai no dossiê com o seu aviso, e quem homologa decide se vale."
                c.veredito.vale && c.peloCentro -> "O mapa não tem a prefeitura daqui, então vale estar na cidade. Capriche para ela aparecer na foto: o dossiê avisa que é preciso conferir."
                c.veredito.vale -> "Tire a selfie com a moto e a prefeitura aparecendo."
                problema?.naFrente == true -> "Mesmo em reforma, a selfie é na frente do prédio, a até $PERTO_DA_PREFEITURA_M metros."
                problema != null -> "Mesmo com aviso, é preciso estar a até ${PERTO_DO_CENTRO_M / 1000} km de onde a prefeitura deveria ficar."
                c.peloCentro -> "O mapa não tem a prefeitura daqui. A selfie vale a até ${PERTO_DO_CENTRO_M / 1000} km do centro da cidade."
                else -> "A selfie só vale na frente da prefeitura, a até $PERTO_DA_PREFEITURA_M metros dela."
            },
            style = body(15, Slate),
        )
        if (c != null && !semMapa && !procurando && !fraco && !falso && !c.peloCentro && (problema == null || problema?.naFrente == true)) {
            Passo(c.veredito.vale, "Prefeitura", listOfNotNull("a ${distanciaCurta(c.metros ?: 0)} de você", c.rua).joinToString(", "))
        }
        problema?.let { pr ->
            Column(Modifier.fillMaxWidth().background(AvisoFundo, FormaPixel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("Aviso: ${pr.nome.lowercase()}", style = body(16, Tinta, FontWeight.Bold))
                if (explicacao.isNotBlank()) Text(explicacao.trim(), style = body(15))
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    LinkDoAviso("Mudar") { informando = true }
                    LinkDoAviso("Tirar o aviso") { problema = null; explicacao = "" }
                }
            }
        }
    }
    if (informando) JanelaDoProblema(problema, explicacao, { informando = false }) { p, t -> problema = p; explicacao = t; informando = false; status = null }

    when {
        !permitido -> PixelButton("Permitir localização", { comLocal { permitido = true } }, icon = IC_MAPA)
        libera || posicao == null || fraco || falso || procurando -> Unit
        else -> {
            val alvo = lugar?.prefeituras?.minByOrNull { distanciaKm(posicao.ponto(), it.ponto) }?.ponto
            PixelButton("Rota até a prefeitura", { if (alvo != null) rotaNoGoogleMaps(context, alvo) else abrirPrefeitura(context, cidade, d.uf) })
        }
    }
    if (permitido) PixelButton(
        if (trabalhando) "Conferindo…" else "Tirar selfie",
        { status = null; novaFoto(context).let { foto = it; camera.launch(it) } },
        bg = if (libera) Orange else Areia, icon = IC_CAMERA, enabled = libera && !trabalhando,
    )
    status?.let { Text(it, style = body(15, DarkOrange, FontWeight.SemiBold)) }
    Text(
        if (libera) "Depois da foto o app confere o lugar de novo. A data, a hora e o GPS ficam gravados nela." else "O botão da selfie abre sozinho quando você chegar.",
        style = body(14, Slate),
    )
    if (permitido && problema == null) BotaoCurto("Problema com a prefeitura?", { informando = true }, Modifier.fillMaxWidth(), fundo = Areia)
    if (permitido && semMapa && !procurando) BotaoCurto("Procurar a prefeitura de novo", { tentativa++ }, Modifier.fillMaxWidth(), fundo = Areia)
}

@Composable
private fun LinkDoAviso(texto: String, tocar: () -> Unit) = Text(
    texto, style = body(15, DarkOrange, FontWeight.SemiBold),
    modifier = Modifier.clickable(role = Role.Button, onClick = tocar).padding(vertical = 10.dp),
)

/** O que você encontrou lá? Um toque escolhe, e o campo explica. */
@Composable
private fun JanelaDoProblema(atual: Problema?, texto: String, fechar: () -> Unit, pronto: (Problema, String) -> Unit) {
    var escolhido by remember { mutableStateOf(atual) }
    var txt by remember { mutableStateOf(texto) }
    var faltou by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = fechar,
        title = { Text("O que você encontrou?", style = pixel(24)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Problema.values().forEach { p ->
                    PixelButton(p.nome, { escolhido = p; faltou = false }, Modifier.fillMaxWidth(), bg = if (p == escolhido) Orange else Areia)
                }
                escolhido?.let { p ->
                    Campo(p.pergunta, txt, { txt = it.take(200); faltou = false }, KeyboardType.Text)
                    if (faltou) Text("Escreva em poucas palavras. É o que quem homologa vai ler.", style = body(15, DarkOrange, FontWeight.SemiBold))
                    if (!p.naFrente) Text("Você precisa estar a até ${PERTO_DO_CENTRO_M / 1000} km dela no mapa. A prova vai no dossiê com o aviso, e quem homologa decide.", style = body(14, Slate))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = escolhido != null, onClick = { escolhido?.let { if (it.explicado(txt)) pronto(it, txt) else faltou = true } }) { Text("Usar este aviso", style = body(16, DarkOrange, FontWeight.Bold)) }
        },
        dismissButton = { TextButton(onClick = fechar) { Text("Cancelar", style = body(16, Slate)) } },
    )
}

@Composable
private fun Situacao(titulo: String, valor: String, fundo: Color, tinta: Color) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(titulo, style = pixel(24), modifier = Modifier.weight(1f))
        Etiqueta(valor, fundo, tinta)
    }
}

@Composable
private fun Passo(certo: Boolean, titulo: String, texto: String) {
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(30.dp).background(if (certo) VerdeCerto else VermelhoLimite, FormaPixel), contentAlignment = Alignment.Center) {
            if (certo) Icone(CERTO, Color.White, 18.dp) else Text("!", style = pixel(22, Color.White))
        }
        Column(Modifier.weight(1f)) {
            Text(titulo, style = body(16, Tinta, FontWeight.Bold))
            Text(texto, style = body(15, Slate))
        }
    }
}

/** A etiqueta de cada cidade na lista do desafio. */
@Composable
fun EtiquetaDaProva(p: Prova?) = when (p?.veredito) {
    null -> Text("falta", style = body(14, Slate))
    Veredito.PREFEITURA -> Etiqueta("na prefeitura", VerdeCerto, Color.White)
    Veredito.CIDADE -> Etiqueta("na cidade", Yellow, Navy)
    Veredito.AVISO -> Etiqueta("com aviso", Yellow, Navy)
    Veredito.NAO_VALEU -> Etiqueta("não valeu", VermelhoLimite, Color.White)
    Veredito.CONFERIR -> Etiqueta("falta conferir", Color(0xFF34495F), Color.White)
}
