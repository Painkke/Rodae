package com.painkke.rodae

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
fun TelaDesafios(store: Store, moto: Moto, mudou: () -> Unit, voltar: () -> Unit) {
    var desafios by remember { mutableStateOf(store.loadDesafios()) }
    var aberto by remember { mutableStateOf<Desafio?>(null) }
    var escolherUf by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var baixando by remember { mutableStateOf(false) }

    aberto?.let { d ->
        TelaDesafio(store, d, moto, mudou, voltar = { aberto = null; desafios = store.loadDesafios() })
        return
    }

    TextButton(onClick = voltar) { Text("‹ Voltar", style = body(14, DarkOrange)) }
    Titulo("Desafios", "Selfie com a moto em frente à prefeitura de cada cidade.")
    Text(
        "O app guarda cada foto com data, hora e GPS gravados nela e monta um dossiê em PDF para você mandar a quem homologa o desafio.",
        style = body(13, Slate),
    )
    desafios.forEach { d ->
        val feitas = store.loadProvas(d.id).keys.count { it in d.cidades }
        PixelCard(Modifier.clickable(role = Role.Button) { aberto = d }) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(d.nome, style = pixel(18))
                Text("$feitas / ${d.cidades.size}", style = pixel(16, DarkOrange))
            }
            PixelBar(feitas.toFloat() / d.cidades.size.coerceAtLeast(1), Green)
            Text("Toque para abrir", style = body(12, Slate))
        }
    }
    PixelButton(if (baixando) "Baixando cidades…" else "Novo: todas as cidades de um estado", { escolherUf = true }, bg = Yellow, enabled = !baixando)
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
                                    Modifier.size(46.dp).border(2.dp, Borda).background(CartaoFundo)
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
private fun TelaDesafio(store: Store, d: Desafio, moto: Moto, mudou: () -> Unit, voltar: () -> Unit) {
    val context = LocalContext.current
    var provas by remember { mutableStateOf(store.loadProvas(d.id)) }
    var cidadeAlvo by remember { mutableStateOf<String?>(null) }
    var fotoUri by remember { mutableStateOf<Uri?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var trabalhando by remember { mutableStateOf(false) }
    var filtro by remember { mutableStateOf("") }
    var vendo by remember { mutableStateOf<Prova?>(null) }
    var pedirPiloto by remember { mutableStateOf(false) }
    var piloto by remember { mutableStateOf(store.prefsTexto("nomePiloto") ?: "") }
    var apagar by remember { mutableStateOf<Prova?>(null) }

    /** Depois da foto: pega o GPS, confere a cidade, grava a faixa na foto e salva a prova. */
    fun processar(uri: Uri, cidade: String) {
        trabalhando = true
        status = "Conferindo onde você está…"
        localizacaoAtual(context) { l ->
            if (l == null) {
                trabalhando = false
                status = "Sem localização: ligue o GPS e tire de novo. A prova precisa do GPS."
                return@localizacaoAtual
            }
            val quando = System.currentTimeMillis()
            Rede.fundo(
                {
                    val detectada = try { Rede.nomeDaCidade(l.ponto()) } catch (e: Exception) { null }
                    val confere = mesmaCidade(detectada, cidade, d.uf)
                    val arq = salvarFotoDeProva(context, uri, d, cidade, quando, l.latitude, l.longitude, confere)
                        ?: throw IllegalStateException("não consegui salvar a foto")
                    Prova(cidade, arq, quando, l.latitude, l.longitude, detectada, confere, l.accuracy.toInt())
                },
                ok = { p ->
                    trabalhando = false
                    store.saveProva(d.id, p)
                    provas = store.loadProvas(d.id)
                    store.carimbar(listOf("$cidade/${d.uf}"), quando)
                    mudou()
                    status = if (p.confere) "Prova de $cidade salva! GPS confere." else
                        "Prova salva, mas o GPS indicou ${p.detectada ?: "outro lugar"}. Se estiver mesmo em $cidade, tudo bem: fica anotado no dossiê."
                },
                erro = { trabalhando = false; status = it },
            )
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val u = fotoUri; val c = cidadeAlvo
        if (ok && u != null && c != null) processar(u, c)
    }
    fun tirarSelfie(cidade: String) {
        if (!temLocalizacao(context)) { status = "Libere a localização no Mapa primeiro: a prova precisa do GPS."; return }
        cidadeAlvo = cidade
        val u = novaFoto(context)
        fotoUri = u
        camera.launch(u)
    }

    TextButton(onClick = voltar) { Text("‹ Desafios", style = body(14, DarkOrange)) }
    val feitas = d.cidades.count { it in provas }
    Titulo(d.nome, "$feitas de ${d.cidades.size} cidades com prova")
    PixelBar(feitas.toFloat() / d.cidades.size.coerceAtLeast(1), Green)
    PixelButton("Gerar dossiê (PDF)", { pedirPiloto = true }, bg = Color.White, enabled = provas.isNotEmpty() && !trabalhando)
    status?.let { Text(it, style = body(14, if (it.contains("confere")) Green else DarkOrange)) }
    if (trabalhando) Text("Processando a prova…", style = body(13, Slate))

    if (d.cidades.size > 20) Campo("Procurar cidade", filtro, { filtro = it }, KeyboardType.Text)
    val df = remember { SimpleDateFormat("dd/MM/yy HH:mm", Locale("pt", "BR")) }
    d.cidades
        .filter { filtro.isBlank() || semAcento(it).contains(semAcento(filtro)) }
        .sortedBy { if (it in provas) 1 else 0 }
        .forEach { cid ->
            val p = provas[cid]
            Column(
                Modifier.fillMaxWidth().border(2.dp, if (p != null) Green else Navy).background(CartaoFundo).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(cid, style = pixel(16))
                    Text(
                        if (p == null) "falta" else if (p.confere) "✓ GPS ok" else "✓ sem GPS",
                        style = body(12, if (p == null) Slate else if (p.confere) Green else DarkOrange),
                    )
                }
                if (p != null) Text(df.format(Date(p.quando)), style = body(12, Slate))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (p == null) {
                        TextButton(onClick = { tirarSelfie(cid) }, enabled = !trabalhando) { Text("Tirar selfie aqui", style = body(13, DarkOrange)) }
                        TextButton(onClick = { abrirPrefeitura(context, cid, d.uf) }) { Text("Achar a prefeitura", style = body(13, Slate)) }
                    } else {
                        TextButton(onClick = { vendo = p }) { Text("Ver foto", style = body(13, DarkOrange)) }
                        TextButton(onClick = { apagar = p }) { Text("Refazer", style = body(13, Slate)) }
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
            title = { Text("Refazer a prova de ${p.cidade}?", style = pixel(18)) },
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
