package com.painkke.rodae

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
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

    TextButton(onClick = voltar) { Text("‹ Voltar", style = body(14, DarkOrange)) }
    Titulo("Minhas viagens", "${viagens.size} gravada(s) · ${fmt(viagens.sumOf { it.km }, 0)} km no total")
    if (viagens.isEmpty()) {
        Text("Nenhuma viagem ainda. Vá em Mapa → Gravar e comece a primeira!", style = body(14))
    }
    viagens.sortedByDescending { it.inicio }.forEach { v ->
        PixelCard {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(df.format(Date(v.inicio)), style = body(13, Slate))
                Text("${fmt(v.km, 1)} km", style = pixel(18))
            }
            val media = if (v.horas > 0) v.km / v.horas else 0.0
            val qtdNotas = notasDaViagem(v, notas).size
            if (qtdNotas > 0) Text("$qtdNotas nota(s) no diário", style = body(12, DarkOrange))
            Text("${duracaoTexto(v.horas)} · média ${fmt(media, 0)} km/h · máx. ${fmt(v.velMaxKmh, 0)} km/h", style = body(13))
            if (v.velMaxKmh > 130) Text("Velocidade bem alta para moto: talvez parte foi de carro ou ônibus.", style = body(12, DarkOrange))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { aberta = if (aberta == v.id) null else v.id }) {
                    Text(if (aberta == v.id) "Fechar mapa" else "Ver no mapa", style = body(14, DarkOrange))
                }
                TextButton(onClick = { confirmar = v }) { Text("Apagar", style = body(14, Slate)) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {
                    val f = Card.viagem(context, v, lerPercurso(context, v.id), cor, store.cidadesDaViagem(v.id))
                    Card.compartilhar(context, f, "Rodei ${fmt(v.km, 0)} km de moto! (Rodaê)")
                }) { Text("Postar imagem", style = body(14, Green)) }
                BotaoVideo(v, cor, store)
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
                        listOf(Linha(pontos, 0xFFC9521A.toInt(), 6f)),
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

enum class Sub { CONQUISTAS, MOTO, CHECKLIST, VIAGENS, EMERGENCIA, PASSAPORTE, DESAFIOS, DIARIO, RETROSPECTIVA }

@Composable
fun TelaMais(abrir: (Sub) -> Unit) {
    Titulo("Mais")
    PixelButton("Conquistas", { abrir(Sub.CONQUISTAS) }, bg = Yellow, icon = ICON_TROPHY)
    PixelButton("Minhas viagens", { abrir(Sub.VIAGENS) }, icon = ICON_PIN)
    PixelButton("Desafios (selfie na prefeitura)", { abrir(Sub.DESAFIOS) }, bg = Orange, icon = ICON_TROPHY)
    PixelButton("Passaporte de cidades", { abrir(Sub.PASSAPORTE) }, bg = AvisoFundo, icon = ICON_CHECK)
    PixelButton("Diário de viagem", { abrir(Sub.DIARIO) }, bg = Yellow, icon = ICON_PIN)
    PixelButton("Retrospectiva do ano", { abrir(Sub.RETROSPECTIVA) }, bg = Orange, icon = ICON_TROPHY)
    PixelButton("Checklist, bagagem e documentos", { abrir(Sub.CHECKLIST) }, bg = CartaoFundo, icon = ICON_CHECK)
    PixelButton("Minha moto e configurações", { abrir(Sub.MOTO) }, bg = CartaoFundo, icon = ICON_MOTO)
    PixelButton("Emergência", { abrir(Sub.EMERGENCIA) }, bg = Vermelho)
}
