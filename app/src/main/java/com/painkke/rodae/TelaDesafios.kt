package com.painkke.rodae

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Lista de desafios e o desafio aberto. */
@Composable
fun TelaDesafios(
    store: Store, moto: Moto,
    /** Muda quando o app termina de conferir as provas em segundo plano. */
    versao: Int,
    /** Confere agora as provas que faltam; no fim diz quantas foram conferidas. */
    reconferir: ((Int) -> Unit) -> Unit,
    mudou: () -> Unit, voltar: () -> Unit,
) {
    var desafios by remember { mutableStateOf(store.loadDesafios()) }
    var aberto by remember { mutableStateOf<Desafio?>(null) }
    var escolherUf by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var baixando by remember { mutableStateOf(false) }

    aberto?.let { d ->
        TelaDesafio(store, d, moto, versao, reconferir, mudou, voltar = { aberto = null; desafios = store.loadDesafios() })
        return
    }

    Titulo("Desafios", "Selfie com a moto em frente à prefeitura de cada cidade.", voltar)
    Text(
        "A selfie só vale na frente da prefeitura: o app confere pelo GPS. Data, hora e lugar ficam gravados na foto, e no fim sai um dossiê em PDF para você mandar a quem homologa o desafio.",
        style = body(13, Slate),
    )
    desafios.forEach { d ->
        val feitas = remember(d.id, versao) { store.loadProvas(d.id).valendo(d).size }
        PixelCard(Modifier.clickable(role = Role.Button) { aberto = d }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(d.nome, style = pixel(18))
                Text("$feitas / ${d.cidades.size}", style = pixel(16, DarkOrange))
            }
            PixelBar(feitas.toFloat() / d.cidades.size.coerceAtLeast(1), Green)
            Text("Toque para abrir", style = body(12, Slate))
        }
    }
    PixelButton(if (baixando) "Baixando cidades…" else "Novo: todas as cidades de um estado", { escolherUf = true }, bg = Areia, enabled = !baixando)
    status?.let { Text(it, style = body(13, DarkOrange)) }

    if (escolherUf) {
        AlertDialog(
            onDismissRequest = { escolherUf = false },
            title = { Text("Qual estado?", style = pixel(20)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    UFS.chunked(5).forEach { linha ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            linha.forEach { uf ->
                                Box(
                                    Modifier.size(46.dp).clip(FormaPixel).background(Areia)
                                        .clickable(role = Role.Button) {
                                            escolherUf = false
                                            baixando = true
                                            status = null
                                            Rede.fundo(
                                                { municipiosDoEstado(uf) },
                                                ok = { cidades ->
                                                    baixando = false
                                                    val novo = Desafio("uf-$uf-${System.currentTimeMillis()}", "Todas as cidades: $uf", uf, cidades, System.currentTimeMillis())
                                                    desafios = desafios + novo
                                                    store.saveDesafios(desafios)
                                                    status = "Desafio criado com ${cidades.size} cidades."
                                                },
                                                erro = { baixando = false; status = it },
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) { Text(uf, style = pixel(15)) }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { escolherUf = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun TelaDesafio(store: Store, d: Desafio, moto: Moto, versao: Int, reconferir: ((Int) -> Unit) -> Unit, mudou: () -> Unit, voltar: () -> Unit) {
    val context = LocalContext.current
    var provas by remember { mutableStateOf(store.loadProvas(d.id)) }
    var tirando by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var trabalhando by remember { mutableStateOf(false) }
    var filtro by remember { mutableStateOf("") }
    var vendo by remember { mutableStateOf<Prova?>(null) }
    var pedirPiloto by remember { mutableStateOf(false) }
    var piloto by remember { mutableStateOf(store.prefsTexto("nomePiloto") ?: "") }
    var apagar by remember { mutableStateOf<Prova?>(null) }

    fun conferirAgora() {
        trabalhando = true
        status = "Conferindo…"
        reconferir { quantas ->
            trabalhando = false
            provas = store.loadProvas(d.id)
            status = if (quantas > 0) "Conferido. Veja o resultado na lista." else "Ainda não deu: ou falta internet, ou o serviço do mapa está ocupado. O app tenta de novo sozinho quando for aberto."
        }
    }
    fun reler() { provas = store.loadProvas(d.id); mudou() }
    LaunchedEffect(versao) { provas = store.loadProvas(d.id) }

    tirando?.let { cidade ->
        TelaSelfie(store, d, cidade, voltar = { tirando = null }, salvou = { p ->
            tirando = null
            reler()
            status = if (p.veredito.naCidade) "Prova de $cidade salva. ${p.motivo()}" else "Selfie guardada. ${p.motivo()}"
        })
        return
    }

    BackHandler(onBack = voltar)
    val valendo = provas.valendo(d)
    val feitas = valendo.size
    val comAviso = provas.paraODossie(d).size - feitas
    val faltaConferir = provas.values.count { it.veredito == Veredito.CONFERIR }
    Titulo(d.nome, "$feitas de ${d.cidades.size} cidades com prova" + if (comAviso > 0) ", mais $comAviso com aviso" else "", voltar)
    PixelBar(feitas.toFloat() / d.cidades.size.coerceAtLeast(1), Green)
    PixelButton("Gerar dossiê (PDF)", { pedirPiloto = true }, bg = Areia, enabled = feitas + comAviso > 0 && !trabalhando)
    status?.let { Text(it, style = body(14, if (it.startsWith("Prova de")) Green else DarkOrange)) }

    if (faltaConferir > 1) BotaoCurto("Conferir as $faltaConferir que faltam", ::conferirAgora, Modifier.fillMaxWidth(), fundo = Areia)
    if (d.cidades.size > 20) Campo("Procurar cidade", filtro, { filtro = it }, KeyboardType.Text)
    val df = remember { SimpleDateFormat("dd/MM/yy HH:mm", Locale("pt", "BR")) }
    d.cidades
        .filter { filtro.isBlank() || semAcento(it).contains(semAcento(filtro)) }
        .sortedBy { if (provas[it]?.veredito?.naCidade == true) 1 else 0 }
        .forEach { cid ->
            val p = provas[cid]
            Column(
                Modifier.fillMaxWidth().background(CartaoFundo, FormaPixel).padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(cid, style = pixel(19), modifier = Modifier.weight(1f))
                    EtiquetaDaProva(p)
                }
                if (p != null) Text("${df.format(Date(p.quando))}. ${p.motivo()}", style = body(14, Slate))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (p == null) {
                        TextButton(onClick = { status = null; tirando = cid }, enabled = !trabalhando) { Text("Tirar selfie aqui", style = body(13, DarkOrange)) }
                        TextButton(onClick = { abrirPrefeitura(context, cid, d.uf) }) { Text("Achar a prefeitura", style = body(13, Slate)) }
                    } else {
                        when (p.veredito) {
                            Veredito.NAO_VALEU -> TextButton(onClick = { status = null; tirando = cid }) { Text("Refazer lá", style = body(13, DarkOrange)) }
                            Veredito.CONFERIR -> TextButton(onClick = ::conferirAgora, enabled = !trabalhando) { Text("Conferir agora", style = body(13, DarkOrange)) }
                            else -> Unit
                        }
                        TextButton(onClick = { vendo = p }) { Text("Ver foto", style = body(13, if (p.veredito.naCidade) DarkOrange else Slate)) }
                        TextButton(onClick = { apagar = p }) { Text(if (p.veredito.naCidade) "Refazer" else "Apagar", style = body(13, Slate)) }
                    }
                }
            }
        }

    vendo?.let { p ->
        val img = remember(p.arquivo) { BitmapFactory.decodeFile(p.arquivo, BitmapFactory.Options().apply { inSampleSize = 2 }) }
        AlertDialog(
            onDismissRequest = { vendo = null },
            title = { Text(p.cidade, style = pixel(20)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (img != null) Image(img.asImageBitmap(), "Selfie de prova em ${p.cidade}", Modifier.fillMaxWidth().heightIn(max = 420.dp), contentScale = ContentScale.Fit)
                    else Text("A foto não foi encontrada no celular.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val f = File(p.arquivo)
                    if (f.exists()) {
                        val copia = File(File(context.cacheDir, "cards").apply { mkdirs() }, f.name)
                        f.copyTo(copia, overwrite = true)
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fotos", copia)
                        val i = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        try { context.startActivity(Intent.createChooser(i, "Compartilhar")) } catch (e: Exception) { }
                    }
                }) { Text("Compartilhar") }
            },
            dismissButton = { TextButton(onClick = { vendo = null }) { Text("Fechar") } },
        )
    }

    apagar?.let { p ->
        AlertDialog(
            onDismissRequest = { apagar = null },
            title = { Text(if (p.veredito.naCidade) "Refazer a prova de ${p.cidade}?" else "Apagar a foto de ${p.cidade}?", style = pixel(18)) },
            text = { Text("A foto atual será apagada. Você tira outra quando estiver lá.") },
            confirmButton = {
                TextButton(onClick = {
                    File(p.arquivo).delete()
                    store.apagarProva(d.id, p.cidade)
                    provas = store.loadProvas(d.id)
                    apagar = null
                }) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { apagar = null }) { Text("Cancelar") } },
        )
    }

    if (pedirPiloto) {
        AlertDialog(
            onDismissRequest = { pedirPiloto = false },
            title = { Text("Dossiê", style = pixel(20)) },
            text = { Campo("Seu nome (vai na capa)", piloto, { piloto = it }, KeyboardType.Text) },
            confirmButton = {
                TextButton(onClick = {
                    pedirPiloto = false
                    store.salvarTexto("nomePiloto", piloto.trim())
                    trabalhando = true
                    status = "Montando o dossiê…"
                    val atuais = provas
                    Rede.fundo(
                        { gerarDossie(context, d, atuais, piloto.trim(), moto) },
                        ok = { f ->
                            trabalhando = false
                            status = "Dossiê pronto!"
                            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fotos", f)
                            val i = Intent(Intent.ACTION_SEND).setType("application/pdf").putExtra(Intent.EXTRA_STREAM, uri)
                                .putExtra(Intent.EXTRA_SUBJECT, "Dossiê: ${d.nome}")
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            try { context.startActivity(Intent.createChooser(i, "Enviar dossiê")) } catch (e: Exception) { }
                        },
                        erro = { trabalhando = false; status = it },
                    )
                }) { Text("Gerar e enviar") }
            },
            dismissButton = { TextButton(onClick = { pedirPiloto = false }) { Text("Cancelar") } },
        )
    }
}

/** Procura a prefeitura no app de mapas. */
fun abrirPrefeitura(context: android.content.Context, cidade: String, uf: String) {
    val uri = Uri.parse("geo:0,0?q=" + Uri.encode("Prefeitura Municipal de $cidade, $uf"))
    try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (e: Exception) { }
}
