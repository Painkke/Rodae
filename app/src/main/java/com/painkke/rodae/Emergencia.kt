package com.painkke.rodae

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

val Vermelho = Color(0xFFC0392B)

fun linkMapa(p: Ponto) = String.format(java.util.Locale.US, "https://maps.google.com/?q=%.6f,%.6f", p.lat, p.lon)

fun discar(context: Context, numero: String) {
    try { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$numero"))) } catch (e: Exception) { }
}

/** Abre o "compartilhar" do Android (WhatsApp, SMS, Telegram...). */
fun compartilharTexto(context: Context, texto: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, texto)
    try { context.startActivity(Intent.createChooser(i, "Enviar por")) } catch (e: Exception) { }
}

/** Abre o WhatsApp já na conversa do contato, com a mensagem escrita (a pessoa só aperta enviar). */
fun mandarWhatsApp(context: Context, telefone: String, texto: String) {
    var d = telefone.filter(Char::isDigit)
    if (d.length in 10..11) d = "55$d"
    val url = "https://wa.me/$d?text=${Uri.encode(texto)}"
    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) {
        compartilharTexto(context, texto)
    }
}

/** Abre o lugar no app de mapas (Google Maps, Waze...). */
/** Abre o Google Maps já traçando a rota até o ponto. */
fun rotaNoGoogleMaps(context: Context, p: Ponto) {
    val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${p.lat},${p.lon}&travelmode=driving")
    val i = Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.apps.maps")
    try { context.startActivity(i) } catch (e: Exception) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: Exception) { }
    }
}

/** Abre o Waze já navegando até o ponto (sem Waze, abre a página dele). */
fun rotaNoWaze(context: Context, p: Ponto) {
    val uri = Uri.parse("https://waze.com/ul?ll=${p.lat},${p.lon}&navigate=yes")
    try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (_: Exception) { }
}

fun abrirNoMapa(context: Context, p: Ponto, nome: String) {
    val uri = Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}(${Uri.encode(nome)})")
    try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) } catch (e: Exception) { }
}

@Composable
fun TelaEmergencia(store: Store, voltar: () -> Unit) {
    val context = LocalContext.current
    var pos by remember { mutableStateOf<Ponto?>(null) }
    var status by remember { mutableStateOf("Procurando sua localização…") }
    var perto by remember { mutableStateOf<List<Lugar>>(emptyList()) }
    var buscando by remember { mutableStateOf(false) }
    var semPermissao by remember { mutableStateOf(false) }
    var nome by remember { mutableStateOf(store.prefsTexto("contatoNome") ?: "") }
    var fone by remember { mutableStateOf(store.prefsTexto("contatoFone") ?: "") }
    var salvo by remember { mutableStateOf<String?>(null) }

    fun buscarApoio(p: Ponto) {
        buscando = true
        Rede.fundo(
            { buscarPerto(p, 25, setOf(Categoria.SAUDE, Categoria.POLICIA, Categoria.BORRACHARIA, Categoria.OFICINA)) },
            ok = { l ->
                buscando = false
                perto = Categoria.values().flatMap { c -> l.filter { it.categoria == c }.take(2) }
            },
            erro = { buscando = false; status = it },
        )
    }

    fun localizar() {
        semPermissao = false
        status = "Procurando sua localização…"
        localizacaoAtual(context) { l ->
            if (l == null) {
                status = "Não consegui sua localização. Ligue o GPS e tente de novo."
            } else {
                pos = l.ponto()
                status = "Localização encontrada (precisão de ${l.accuracy.toInt()} m)."
                buscarApoio(l.ponto())
            }
        }
    }
    val comLocal = lembrarComLocalizacao { status = "Sem a localização, dá para ligar, mas não para mandar onde você está." }
    LaunchedEffect(Unit) {
        if (temLocalizacao(context)) localizar() else { semPermissao = true; status = "O app ainda não pode ver sua localização." }
    }

    Titulo("Emergência", status, voltar)

    Column(
        Modifier.fillMaxWidth().background(Vermelho, FormaPixel).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("Ligar agora", style = pixel(22, Color.White))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelButton("192 SAMU", { discar(context, "192") }, Modifier.weight(1f), bg = Areia)
            PixelButton("193 Bombeiros", { discar(context, "193") }, Modifier.weight(1f), bg = Areia)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelButton("191 PRF", { discar(context, "191") }, Modifier.weight(1f), bg = Areia)
            PixelButton("190 Polícia", { discar(context, "190") }, Modifier.weight(1f), bg = Areia)
        }
    }

    if (semPermissao) PixelButton("Permitir localização", { comLocal(::localizar) }, bg = Areia, icon = IC_MAPA)
    PixelButton("Enviar minha localização", {
        val p = pos
        compartilharTexto(
            context,
            if (p != null) "Preciso de ajuda. Estou aqui: ${linkMapa(p)}" else "Preciso de ajuda. Não consegui pegar minha localização agora.",
        )
    }, icon = IC_MAPA)

    PixelCard {
        Text("Contato de emergência", style = pixel(18))
        if (fone.isNotBlank() && salvo == null) {
            Text("$nome · $fone", style = body(14))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    mandarWhatsApp(context, fone, "Preciso de ajuda! Estou aqui: ${pos?.let { linkMapa(it) } ?: "(sem localização)"}")
                }) { Text("Pedir ajuda", style = body(15, if (Tema.escuro) Color(0xFFFF8A7A) else Vermelho, FontWeight.SemiBold)) }
                TextButton(onClick = {
                    mandarWhatsApp(context, fone, "Saindo de moto agora. Te aviso quando chegar. ${pos?.let { linkMapa(it) } ?: ""}".trim())
                }) { Text("Saí", style = body(14, DarkOrange)) }
                TextButton(onClick = {
                    mandarWhatsApp(context, fone, "Cheguei bem! ${pos?.let { linkMapa(it) } ?: ""}".trim())
                }) { Text("Cheguei", style = body(14, Green)) }
            }
            TextButton(onClick = { salvo = "editar" }) { Text("Trocar contato", style = body(12, Slate)) }
        } else {
            Text("Quem deve receber seus avisos? A mensagem abre pronta no WhatsApp, você só aperta enviar.", style = body(13, Slate))
            Campo("Nome", nome, { nome = it }, KeyboardType.Text)
            Campo("Celular com DDD", fone, { fone = it }, KeyboardType.Phone)
            TextButton(onClick = {
                store.salvarTexto("contatoNome", nome.trim())
                store.salvarTexto("contatoFone", fone.trim())
                salvo = null
            }) { Text("Salvar contato", style = body(14, DarkOrange)) }
        }
    }

    Text("Apoio mais perto (até 25 km)", style = pixel(19))
    if (buscando) Text("Buscando…", style = body(13, Slate))
    if (!buscando && pos != null && perto.isEmpty()) Text("Nada encontrado no mapa por perto.", style = body(13, Slate))
    perto.forEach { l ->
        Row(
            Modifier.fillMaxWidth().background(CartaoFundo, FormaPixel).padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text(l.nome, style = body(14))
                Text("${l.categoria.nome} · ${fmt(l.distanciaKm, 1)} km", style = body(12, Slate))
            }
            TextButton(onClick = { abrirNoMapa(context, l.ponto, l.nome) }) { Text("Ir", style = pixel(15, DarkOrange)) }
        }
    }
}
