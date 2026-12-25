package com.painkke.rodae

import android.app.DatePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate

/*
 * A revisão geral: o que pedir, a lista pronta para mandar ao mecânico e o registro de quem fez,
 * quanto ficou e até quando o serviço tem garantia.
 */

/** Procura a oficina no app de mapas, pelo nome ou pelo endereço. */
private fun procurarNoMapa(context: Context, texto: String) {
    try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(texto)}"))) } catch (e: Exception) {
        Toast.makeText(context, "Não achei um app de mapas.", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun TelaRevisaoGeral(d: DadosDaRevisao) {
    val context = LocalContext.current
    val alvo = d.geral.proxima
    val falta = alvo - d.km
    val pedidos = remember(d.itens, alvo, d.agenda) { pedidosDaRevisao(d.itens, alvo, d.geral.cada, d.agenda, d.perfil) }
    var marcados by remember(alvo) { mutableStateOf(pedidos.filter { it.marcado }.map { it.id }.toSet()) }
    val c = d.cuidador
    val eu = c.quem == QuemCuida.EU
    TelaComFolha(
        alto = {
            AltoEscuro("Revisão dos ${fmtInt(alvo)}") {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PlacaDeKm(alvo)
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(if (falta > 1) "Faltam ${fmtInt(falta)} km" else if (falta == 1) "Falta 1 km" else if (falta == 0) "Chegou a hora" else "Passou ${fmtInt(-falta)} km", style = body(17, Cream, FontWeight.Bold))
                        d.agenda.diaDoKm(alvo)?.takeIf { falta > 0 }?.let { Text("No seu ritmo, ${laPor(it, d.hoje)}.", style = body(15, Color(0xFFC9D4E2))) }
                    }
                }
            }
        },
        rodape = {
            if (eu) PixelButton("Já fiz, registrar", { Oficina.registrar(marcados, "geral") })
            else {
                PixelButton("Mandar a lista para ${d.paraQuem}", { Oficina.mandar(mensagemDaRevisao(c, d.moto.modelo, d.agenda, pedidos.filter { it.id in marcados }, alvo)) }, enabled = marcados.isNotEmpty())
                PixelButton("Já fiz, registrar", { Oficina.registrar(marcados, "geral") }, bg = Areia)
            }
        },
    ) {
        CartaoDeQuemCuida(d, context)
        Column {
            TituloDaParte(if (eu) "O que fazer" else "O que pedir")
            pedidos.forEach { p ->
                val on = p.id in marcados
                LinhaDePeca(arteDaPeca(p.id, d.perfil), p.fazer, p.detalhe, tocar = { marcados = if (on) marcados - p.id else marcados + p.id }, papel = Role.Checkbox) {
                    Box(Modifier.semantics { selected = on }) { Marca(on) }
                }
            }
        }
        Text("Marcado: o que vence até lá. Toque para tirar ou pôr.", style = body(14, Slate))
    }
}

/** A placa verde de estrada, com o km da revisão. */
@Composable
private fun PlacaDeKm(km: Int) {
    Box(Modifier.background(Color.White, FormaPixel).padding(3.dp)) {
        Column(Modifier.background(VerdePlaca, FormaPixel).padding(start = 13.dp, end = 13.dp, top = 4.dp, bottom = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("km", style = body(14, Color.White, FontWeight.Bold))
            Text(fmtInt(km), style = pixel(26, Color.White), maxLines = 1)
        }
    }
}

/** Quem cuida da moto, com ligar e rota. Tocar no nome muda. */
@Composable
private fun CartaoDeQuemCuida(d: DadosDaRevisao, context: Context) {
    val c = d.cuidador
    Column(Modifier.fillMaxWidth().background(Areia, FormaPixel).padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "Mudar quem cuida da moto") { Oficina.ir(TelaRev.QUEM) }.heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ArteDaPeca(arteDeQuem(c.quem))
            Column(Modifier.weight(1f)) {
                Text(
                    when {
                        c.quem == QuemCuida.EU -> "Você mesmo cuida"
                        c.quem == QuemCuida.CONCESSIONARIA -> c.nome.ifBlank { "Concessionária" }
                        c.chamado.isEmpty() -> "Seu mecânico de confiança"
                        else -> "${c.chamado}, seu mecânico"
                    },
                    style = body(17, Tinta, FontWeight.Bold),
                )
                Text(if (c.quem != QuemCuida.EU && c.chamado.isEmpty()) "toque para pôr o nome e o WhatsApp" else historicoCom(c, d.manutencoes), style = body(14, Slate))
            }
            Icone(SETA_IR, DarkOrange, 20.dp)
        }
        if (c.quem != QuemCuida.EU && (c.fone.isNotBlank() || c.lugar.isNotBlank())) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (c.fone.isNotBlank()) BotaoCurto("Ligar", { discar(context, c.fone) }, Modifier.weight(1f), fundo = Fundo)
                if (c.lugar.isNotBlank()) BotaoCurto("Rota", { procurarNoMapa(context, c.lugar) }, Modifier.weight(1f), fundo = Fundo)
            }
        }
    }
}

// ---------- A lista pronta ----------

/** A mensagem escrita, para conferir, mudar e mandar. Quem manda é a pessoa, pelo WhatsApp dela. */
@Composable
fun TelaListaPronta(d: DadosDaRevisao) {
    val context = LocalContext.current
    val c = d.cuidador
    TelaComFolha(
        alto = { AltoEscuro(if (c.quem == QuemCuida.MECANICO && c.chamado.isNotEmpty()) "Lista para o ${c.chamado}" else "Lista pronta", "Confira e mude o que quiser antes de mandar.") },
        rodape = {
            PixelButton(if (c.fone.isNotBlank()) "Abrir no WhatsApp" else "Mandar por mensagem", {
                if (c.fone.isNotBlank()) mandarWhatsApp(context, c.fone, Oficina.mensagem) else compartilharTexto(context, Oficina.mensagem)
            }, bg = VerdeCerto, enabled = Oficina.mensagem.isNotBlank())
            PixelButton("Copiar o texto", {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Lista da revisão", Oficina.mensagem))
                Toast.makeText(context, "Texto copiado", Toast.LENGTH_SHORT).show()
            }, bg = Areia)
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth().background(CartaoFundo, FormaPixel).padding(horizontal = 16.dp, vertical = 14.dp)) {
                BasicTextField(
                    Oficina.mensagem, { Oficina.mensagem = it }, Modifier.fillMaxWidth().semantics { contentDescription = "Mensagem para mandar" },
                    textStyle = body(17), cursorBrush = SolidColor(DarkOrange), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), maxLines = 40,
                )
            }
            Text("Toque no texto para editar.", style = body(14, Slate))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            ArteDaPeca(arteDeQuem(c.quem))
            Text("Com a lista escrita, você compara o preço e confere depois o que foi feito.", style = body(16), modifier = Modifier.weight(1f))
        }
        if (c.fone.isBlank()) TextButton(onClick = { Oficina.ir(TelaRev.QUEM) }) { Text("Pôr o WhatsApp de quem cuida da moto", style = body(15, DarkOrange, FontWeight.SemiBold)) }
    }
}

// ---------- Registrar ----------

/** Registra um ou vários serviços de uma vez. Aberta pela revisão geral ("geral"), fecha a revisão também. */
@Composable
fun TelaRegistrar(d: DadosDaRevisao, assunto: String) {
    val context = LocalContext.current
    val daGeral = assunto == "geral"
    val opcoes = remember { d.itens.map { it.id }.filter { it != "calibragem" } + if (daGeral) listOf("valvula", "rodas").filter { x -> d.itens.none { it.id == x } } else emptyList() }
    var feitos by remember { mutableStateOf(Oficina.marcados) }
    var trocouFreio by remember { mutableStateOf(false) }
    var kmTxt by remember { mutableStateOf(d.km.toString()) }
    var valorTxt by remember { mutableStateOf("") }
    var quem by remember { mutableStateOf(d.cuidador.quem.id) }
    var dia by remember { mutableStateOf(d.hoje) }
    /** Quantos dias de garantia o serviço tem (0 = sem). */
    var garantia by remember { mutableStateOf(0) }
    var fotoUri by remember { mutableStateOf<Uri?>(null) }
    var pendente by remember { mutableStateOf<Uri?>(null) }
    var erro by remember { mutableStateOf<String?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> if (ok) fotoUri = pendente }
    val galeria = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) fotoUri = uri }

    val portao = rememberPortaoDoKm()
    fun salvar() {
        val digitado = parseInt(kmTxt)
        when {
            feitos.isEmpty() -> erro = "Marque pelo menos um serviço."
            digitado == null -> erro = "Informe o km."
            else -> portao.passar(digitado, d.km, d.store.diasSemKm()) { km ->
                val data = if (dia == d.hoje) System.currentTimeMillis() else msDoDia(dia)
                val foto = fotoUri?.let { guardarFotoNoApp(context, it, "notas", "r$data") } ?: ""
                val ids = feitos.map { if (it == "freio" && !trocouFreio) "freio_ok" else it }.toSet()
                val temGarantia = quem.isNotEmpty() && quem != QuemCuida.EU.id && garantia > 0
                concluirServico(context, d, ids, km, parseNum(valorTxt) ?: 0.0, quem, data, if (temGarantia) dia + garantia else 0L, foto, if (daGeral) d.geral.proxima else 0)
                if (daGeral) { d.store.saveRevisaoGeral(d.geral.copy(feita = revisaoFeita(d.geral.proxima, km, d.geral.cada))); d.mudou() }
                Oficina.inicio()
            }
        }
    }

    TelaComFolha(
        alto = { AltoEscuro(if (daGeral) "Registrar a revisão" else "Registrar", if (daGeral) "A dos ${fmtInt(d.geral.proxima)} km." else "Um serviço ou vários de uma vez.") },
        rodape = {
            erro?.let { Text(it, style = body(15, DarkOrange, FontWeight.SemiBold)) }
            PixelButton("Salvar", ::salvar)
        },
    ) {
        EscolherQuem(d.cuidador, quem) { quem = it }
        Column {
            Text("O que foi feito", style = body(16, Tinta, FontWeight.Bold))
            opcoes.forEach { id ->
                val on = id in feitos
                Row(
                    Modifier.fillMaxWidth().pontilhado(Borda).clickable(role = Role.Checkbox) { feitos = if (on) feitos - id else feitos + id; erro = null }.semantics { selected = on }.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(nomeDoFeito(if (id == "freio" && !trocouFreio) "freio_ok" else id), style = body(16, Tinta, FontWeight.SemiBold), modifier = Modifier.weight(1f))
                    Marca(on)
                }
                if (id == "freio" && on) {
                    Row(Modifier.padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Opcao("Só olhou", !trocouFreio, Modifier.weight(1f)) { trocouFreio = false }
                        Opcao("Trocou ${oqueTrocaNoFreio(d.perfil)}", trocouFreio, Modifier.weight(1f)) { trocouFreio = true }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Campo("Km na hora", kmTxt, { kmTxt = it; erro = null }, KeyboardType.Number, "km", Modifier.weight(1f))
            Campo("Quanto ficou", valorTxt, { valorTxt = it }, KeyboardType.Decimal, "R$", Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Dia ${dataBr(dia)}", style = body(16, Tinta, FontWeight.SemiBold), modifier = Modifier.weight(1f))
            BotaoCurto("Mudar o dia", {
                val b = LocalDate.ofEpochDay(dia)
                DatePickerDialog(context, { _, a, m, x -> dia = minOf(LocalDate.of(a, m + 1, x).toEpochDay(), d.hoje) }, b.year, b.monthValue - 1, b.dayOfMonth).show()
            }, fundo = Areia)
        }
        if (quem.isNotEmpty() && quem != QuemCuida.EU.id) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("O serviço tem garantia?", style = body(16, Tinta, FontWeight.Bold))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Não sei", 90 to "3 meses", 180 to "6 meses", 365 to "1 ano").forEach { (n, nome) -> Opcao(nome, garantia == n, Modifier.weight(1f)) { garantia = n } }
                }
                if (garantia > 0) Text("Até ${dataBr(dia + garantia)}. Se der problema antes disso, o app lembra você de voltar lá.", style = body(14, Slate))
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (fotoUri != null) "Foto da nota anexada" else "Foto da nota (opcional)", style = body(16, if (fotoUri != null) Green else Tinta, FontWeight.Bold))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotaoCurto("Tirar foto", { val u = novaFoto(context); pendente = u; camera.launch(u) }, Modifier.weight(1f), fundo = Areia)
                BotaoCurto("Da galeria", { galeria.launch("image/*") }, Modifier.weight(1f), fundo = Areia)
            }
        }
    }
}
