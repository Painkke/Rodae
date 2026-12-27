package com.painkke.rodae

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TelaViagens(viagens: List<Viagem>, cor: CorMoto, store: Store, apagar: (Viagem) -> Unit, voltar: () -> Unit) {
    val context = LocalContext.current
    var aberta by remember { mutableStateOf<String?>(null) }
    var confirmar by remember { mutableStateOf<Viagem?>(null) }
    val df = remember { SimpleDateFormat("dd/MM/yy 'às' HH:mm", Locale("pt", "BR")) }
    val notas = remember { store.loadNotas() }

    Titulo("Minhas viagens", if (viagens.isEmpty()) null else "${plural(viagens.size.toLong(), "gravada", "gravadas")}, ${fmt(viagens.sumOf { it.km }, 0)} km no total", voltar)
    if (viagens.isEmpty()) {
        Text("Nenhuma viagem ainda. Na garagem, toque em \"Gravar viagem\" e comece a primeira!", style = body(15))
    }
    viagens.sortedByDescending { it.inicio }.forEach { v ->
        PixelCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(df.format(Date(v.inicio)), style = body(15, Slate))
                Text("${fmt(v.km, 1)} km", style = pixel(21))
            }
            val media = if (v.horas > 0) v.km / v.horas else 0.0
            val qtdNotas = notasDaViagem(v, notas).size
            if (qtdNotas > 0) Text(plural(qtdNotas.toLong(), "nota", "notas") + " no diário", style = body(14, DarkOrange, FontWeight.SemiBold))
            Text("${duracaoTexto(v.horas)}, média ${fmt(media, 0)} km/h, máx. ${fmt(v.velMaxKmh, 0)} km/h", style = body(15))
            if (v.paradoMs >= 60_000) Text("Mais ${duracaoTexto(v.paradoMs / 3_600_000.0)} de pausa", style = body(14, Slate))
            if (v.velMaxKmh > 130) Text("Velocidade bem alta para moto: talvez parte foi de carro ou ônibus.", style = body(14, DarkOrange))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BotaoCurto("Postar imagem", {
                    val f = Card.viagem(context, v, lerPercurso(context, v.id), cor, store.cidadesDaViagem(v.id))
                    Card.compartilhar(context, f, "Rodei ${fmt(v.km, 0)} km de moto! (Rodaê)")
                }, Modifier.weight(1f), fundo = Areia)
                BotaoVideo(v, cor, store, Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { aberta = if (aberta == v.id) null else v.id }) {
                    Text(if (aberta == v.id) "Fechar mapa" else "Ver no mapa", style = body(15, DarkOrange, FontWeight.SemiBold))
                }
                TextButton(onClick = { confirmar = v }) { Text("Apagar", style = body(15, Slate)) }
            }
            if (aberta == v.id) {
                val pontos = remember(v.id) { lerPercurso(context, v.id) }
                if (pontos.size >= 2) {
                    MapaOsm(
                        Modifier.fillMaxWidth().height(280.dp), null,
                        listOf(
                            Marcador(pontos.first(), "Saída", cor = 0xFF2E9E6A.toInt(), tamanhoDp = 18),
                            Marcador(pontos.last(), "Chegada", cor = 0xFFC0392B.toInt(), tamanhoDp = 18),
                        ) + marcadoresDasNotas(notasDaViagem(v, notas)),
                        remember(v.id) { lerTrechos(context, v.id) }.map { Linha(it, 0xFFC9521A.toInt(), 6f) },
                        enquadrar = v.id,
                    )
                } else {
                    Text("O percurso dessa viagem não ficou salvo.", style = body(13, Slate))
                }
                notasDaViagem(v, notas).forEach { CartaoNota(it) }
            }
        }
    }

    confirmar?.let { v ->
        AlertDialog(
            onDismissRequest = { confirmar = null },
            title = { Text("Apagar viagem?", style = pixel(20)) },
            text = { Text("${fmt(v.km, 1)} km de ${df.format(Date(v.inicio))}. Não dá para desfazer.") },
            confirmButton = { TextButton(onClick = { apagar(v); confirmar = null }) { Text("Apagar") } },
            dismissButton = { TextButton(onClick = { confirmar = null }) { Text("Cancelar") } },
        )
    }
}

enum class Sub { CONQUISTAS, MOTO, AJUSTES, CHECKLIST, VIAGENS, EMERGENCIA, PASSAPORTE, DESAFIOS, DIARIO, RETROSPECTIVA }

@Composable
fun TelaMais(abrir: (Sub) -> Unit) {
    Titulo("Mais")
    Grupo("Suas viagens") {
        ItemMais(IC_MAPA, "Minhas viagens", "Percursos gravados, imagem e vídeo para postar") { abrir(Sub.VIAGENS) }
        ItemMais(IC_DIARIO, "Diário de viagem", "Notas e fotos presas no mapa") { abrir(Sub.DIARIO) }
        ItemMais(IC_GRAFICO, "Retrospectiva do ano", "O seu ano em cima da moto") { abrir(Sub.RETROSPECTIVA) }
    }
    Grupo("Conquistas") {
        ItemMais(IC_TROFEU, "Medalhas", "O que você já desbloqueou") { abrir(Sub.CONQUISTAS) }
        ItemMais(IC_CARIMBO, "Passaporte de cidades", "Um carimbo por cidade visitada") { abrir(Sub.PASSAPORTE) }
        ItemMais(IC_CAMERA, "Desafios", "Selfie com a moto na frente da prefeitura") { abrir(Sub.DESAFIOS) }
    }
    Grupo("Moto e segurança") {
        ItemMais(IC_MOTO, "Minha moto", "Modelo, cor, tanque e consumo") { abrir(Sub.MOTO) }
        ItemMais(IC_LISTA, "Checklist", "Antes de sair, bagagem e documentos") { abrir(Sub.CHECKLIST) }
        ItemMais(IC_CRUZ, "Emergência", "Telefones, localização e apoio perto") { abrir(Sub.EMERGENCIA) }
    }
    Grupo("Aplicativo") {
        ItemMais(IC_AJUSTES, "Ajustes", "Modo noturno, leitura das fotos e backup") { abrir(Sub.AJUSTES) }
    }
    Column(Modifier.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text("Rodaê ${BuildConfig.VERSION_NAME} beta", style = body(14, Slate, FontWeight.SemiBold))
        Text("Mapas: IBGE, Natural Earth e OpenStreetMap. Previsão do tempo: Open-Meteo.", style = body(13, Slate))
    }
}

@Composable
private fun Grupo(nome: String, itens: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(nome, style = pixel(20))
        Column(Modifier.fillMaxWidth().clip(FormaPixel).background(CartaoFundo)) { itens() }
    }
}

@Composable
private fun ItemMais(icone: List<String>, nome: String, detalhe: String, tocar: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = tocar).heightIn(min = 62.dp).padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icone(icone, DarkOrange)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(nome, style = body(17, Tinta, FontWeight.SemiBold))
            Text(detalhe, style = body(14, Slate))
        }
        Icone(SETA_IR, Slate, 20.dp)
    }
}
