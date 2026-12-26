package com.painkke.rodae

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/*
 * A conferência da moto antes de viajar: um passo de cada vez, com a luz no lugar certo da moto,
 * e no fim o que está pronto e o que ainda falta cuidar.
 */

/** Onde a luz acende em cada passo. Os dois pneus e os dois freios acendem juntos. */
private fun focosDoPasso(p: Passo, tipo: String): List<Pair<Int, Int>> {
    val pontos = pontosDaMoto(tipo)
    val roda = { id: String -> pontos.getValue(id) }
    return when (p.id) {
        "pneus", "freio" -> listOf(roda("relacao"), roda("freio"))
        else -> listOfNotNull(pontos[p.peca])
    }.ifEmpty { listOf(64 to 50) }
}

/** Os itens do checklist que cada passo confere. */
private val NO_CHECKLIST = mapOf("pneus" to 0, "oleo" to 1, "corrente" to 2, "correia" to 2, "oleo_carda" to 2, "freio" to 3, "luzes" to 4)

@Composable
fun TelaConferir(d: DadosDaRevisao) {
    val passos = remember(d.perfil, d.calibragem) { passosDaConferencia(d.perfil, d.calibragem) }
    var n by remember { mutableIntStateOf(0) }
    var falta by remember { mutableStateOf(listOf<String>()) }

    fun responder(ok: Boolean) {
        val p = passos[n]
        falta = if (ok) falta - p.id else (falta - p.id) + p.id
        if (n + 1 == passos.size) {
            d.store.saveConferencia(Conferencia(d.hoje, d.agenda.viagem?.id ?: "", falta))
            d.store.saveChecklist(d.store.loadChecklist() + passos.filter { it.id !in falta }.mapNotNull { NO_CHECKLIST[it.id] })
            // Conferiu a pressão agora: a conta da calibragem recomeça
            // e o nível do óleo também foi olhado
            val agora = System.currentTimeMillis()
            d.salvarItens(d.itens.map {
                when {
                    it.id == "calibragem" && "pneus" !in falta -> it.copy(ultima = d.km, ultimaData = agora, saber = Saber.CERTO)
                    it.temNivel && "oleo" !in falta && it.olhadas.none { n -> n.km == d.km } -> it.comNivel(d.km, false, agora)
                    else -> it
                }
            })
        }
        n++
    }

    BackHandler(n in 1 until passos.size) { n-- }
    if (n >= passos.size) FimDaConferencia(d, passos, falta) { n = 0; falta = emptyList() }
    else PassoDaConferencia(d, passos, n, voltar = { if (n > 0) n-- else Oficina.voltar() }, responder = ::responder)
}

@Composable
private fun PassoDaConferencia(d: DadosDaRevisao, passos: List<Passo>, n: Int, voltar: () -> Unit, responder: (Boolean) -> Unit) {
    val p = passos[n]
    val tipo = EstiloMoto.tipo
    TelaComFolha(
        alto = {
            CenaPixel(Cena.OFICINA_ALT, "Sua moto na oficina, com a luz no que é para conferir agora", listOf(p.id, tipo, d.cor.id), pintar = { c ->
                cenaComMoto(c, R.drawable.oficina_dia, tipo, d.cor) { f, m, w, h -> montarConferencia(f, m, w, h, focosDoPasso(p, tipo.id)) }
            }) { _, _, _ ->
                Column {
                    TituloEscuro(if (d.agenda.viagem != null) "Antes da viagem" else "Antes de sair", voltar) { Text("${n + 1} de ${passos.size}", style = pixel(20, Cream)) }
                    BarraDePassos(n + 1, passos.size, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
            }
        },
        rodape = {
            PixelButton("Tudo certo", { responder(true) })
            PixelButton("Precisa de cuidado", { responder(false) }, bg = Areia)
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            ArteDaPeca(arteDaPeca(p.peca, d.perfil), 72.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(p.titulo, style = pixel(27))
                Text(p.texto, style = body(15, Slate))
            }
        }
        if (p.id == "pneus" && d.calibragem.anotada) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pressao("Na frente", d.calibragem.frente, "sempre", Modifier.weight(1f))
                Pressao("Atrás", d.calibragem.tras, if (d.calibragem.garupa > 0) "sozinho" else "sempre", Modifier.weight(1f))
                if (d.calibragem.garupa > 0) Pressao("Atrás", d.calibragem.garupa, "com garupa", Modifier.weight(1f))
            }
        }
        p.extra?.let { (t, x) ->
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(t, style = pixel(20))
                Text(x, style = body(15, Slate))
            }
        }
        passos.getOrNull(n + 1)?.let { Text("Depois: ${it.titulo.replaceFirstChar(Char::lowercase)}", style = body(14, Slate)) }
    }
}

@Composable
private fun Pressao(onde: String, psi: Int, quando: String, modifier: Modifier) {
    Column(modifier.background(CartaoEscuro, FormaPixel).padding(horizontal = 6.dp, vertical = 9.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(onde, style = body(15, Cream, FontWeight.Bold), maxLines = 1)
        Text("$psi", style = pixel(36, Yellow), maxLines = 1)
        Text(quando, style = body(14, Color(0xFFC9D4E2)), maxLines = 1)
    }
}

/** O fim: pronta para viajar, ou o que ainda falta cuidar (com a lista para o mecânico). */
@Composable
private fun FimDaConferencia(d: DadosDaRevisao, passos: List<Passo>, falta: List<String>, refazer: () -> Unit) {
    val tipo = EstiloMoto.tipo
    val v = d.agenda.viagem
    val pronta = falta.isEmpty()
    val faltas = passos.filter { it.id in falta }
    TelaComFolha(
        alto = {
            if (pronta) {
                CenaPixel(CenaNascer.ALT, "Sua moto na estrada, com o sol nascendo", listOf("pronta", tipo, d.cor.id), pintar = { c ->
                    cenaComMoto(c, R.drawable.nascer_do_sol, tipo, d.cor) { f, m, w, h -> montarPronta(f, m, w, h) }
                }) { _, _, _ -> TituloEscuro("", Oficina::inicio) }
            } else {
                CenaPixel(Cena.OFICINA_ALT, "Sua moto na oficina, com a luz no que falta cuidar", listOf(falta, tipo, d.cor.id), pintar = { c ->
                    cenaComMoto(c, R.drawable.oficina_dia, tipo, d.cor) { f, m, w, h -> montarConferencia(f, m, w, h, faltas.flatMap { focosDoPasso(it, tipo.id) }) }
                }) { _, _, _ -> TituloEscuro("", Oficina::inicio) }
            }
        },
        rodape = {
            when {
                !pronta && d.cuidador.quem != QuemCuida.EU && falta != listOf("gasolina") -> {
                    PixelButton("Pedir para ${d.paraQuem}", { Oficina.mandar(mensagemDaConferencia(d.cuidador, d.moto.modelo, d.agenda, faltas.filter { it.id != "gasolina" }.map { nomeDoPasso(it) })) })
                    PixelButton("Conferir de novo", refazer, bg = Areia)
                }
                !pronta -> PixelButton("Conferir de novo", refazer)
                v != null -> PixelButton("Ver o plano da viagem", { Oficina.inicio(); d.abrirPlano(v.id) })
                else -> PixelButton("Pronto", Oficina::inicio)
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (!pronta) (if (faltas.size == 1) "Falta um cuidado" else "Faltam ${faltas.size} cuidados") else if (v != null) "Moto pronta para viajar" else "Moto pronta para sair",
                style = pixel(31, if (pronta) Green else DarkOrange),
            )
            Text(
                if (v != null) "Conferida hoje, para ${fmtDia(v.saida).lowercase()} às ${fmtHora(v.saida)}, ${v.destino}." else "Conferida hoje, com ${fmtInt(d.km)} km.",
                style = body(15, Slate),
            )
        }
        Column {
            passos.forEach { p ->
                val ok = p.id !in falta
                Row(Modifier.fillMaxWidth().pontilhado(Borda).heightIn(min = 42.dp).padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (ok) SinalDeCerto() else Icone(IC_ALERTA, DarkOrange, 22.dp)
                    Text(nomeDoPasso(p), style = body(16, Tinta, FontWeight.Bold), modifier = Modifier.weight(1f))
                    Text(if (ok) p.pronto else "falta cuidar", style = body(14, if (ok) Slate else DarkOrange))
                }
            }
        }
        if (v != null) {
            val (texto, alerta) = remember(d.itens, d.agenda) { recadoDaViagem(d.itens, d.agenda) }
            Row(Modifier.fillMaxWidth().background(CartaoEscuro, FormaPixel).padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box { ArteDaPeca(if (alerta) "ferramentas" else "oleo") }
                Text("$texto São ${fmtInt(v.km)}\u00A0km${if (v.idaEVolta) ", ida e volta" else ""}.", style = body(15, if (alerta) Color(0xFFFFB48A) else Cream), modifier = Modifier.weight(1f))
            }
        }
    }
}

private fun nomeDoPasso(p: Passo): String = when (p.id) {
    "oleo" -> "Óleo"
    "pneus" -> "Pneus"
    "corrente" -> "Corrente"
    "correia" -> "Transmissão"
    "oleo_carda" -> "Cardã"
    "freio" -> "Freios"
    "comandos" -> "Acelerador"
    "luzes" -> "Luzes e buzina"
    "radiador" -> "Radiador"
    "gasolina" -> "Gasolina"
    else -> p.titulo
}
