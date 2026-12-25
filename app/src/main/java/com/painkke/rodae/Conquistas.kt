package com.painkke.rodae

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.Calendar

/** Tudo o que as conquistas olham para decidir se foram desbloqueadas. */
data class DadosConquista(
    val moto: Moto,
    val kmInicial: Int,
    val abastecimentos: List<Abastecimento>,
    val manutencoes: List<Manutencao>,
    val checklistCompleto: Boolean,
    val documentos: Documentos,
    val viagens: List<Viagem> = emptyList(),
    val carimbos: Map<String, Long> = emptyMap(),
    /** Até onde o km foi mostrado por foto do painel ou viagem gravada. O que só foi digitado não dá medalha. */
    val kmProvado: Int = 0,
) {
    val kmComApp: Int get() = if (kmInicial > 0) (kmProvado - kmInicial).coerceAtLeast(0) else 0
}

/**
 * Uma conquista. [progresso] devolve (atual, meta); desbloqueia quando atual >= meta.
 * [unidade] aparece no progresso das que têm contagem ("320 / 1.000 km").
 * [aviso] = conquista "vergonhosa", mostrada em laranja (não é prêmio).
 */
class Conquista(
    val id: String,
    val nome: String,
    val descricao: String,
    val unidade: String? = null,
    val aviso: Boolean = false,
    val progresso: (DadosConquista) -> Pair<Int, Int>,
)

private fun sim(b: Boolean) = Pair(if (b) 1 else 0, 1)

val CONQUISTAS = listOf(
    Conquista("primeira_gota", "Primeira Gota", "Registrou o primeiro abastecimento") { sim(it.abastecimentos.isNotEmpty()) },
    Conquista("medidor", "Medidor Oficial", "Mediu o consumo entre dois tanques cheios") { sim(trechos(it.abastecimentos).isNotEmpty()) },
    Conquista("fregues", "Freguês do Posto", "10 abastecimentos registrados", "abast.") { Pair(it.abastecimentos.size, 10) },
    Conquista("mil_grau", "Mil Grau", "1.000 km rodados com o app", "km") { Pair(it.kmComApp, 1000) },
    Conquista("estradeiro", "Estradeiro", "5.000 km rodados com o app", "km") { Pair(it.kmComApp, 5000) },
    Conquista("volta_brasil", "Volta ao Brasil", "8.000 km rodados com o app", "km") { Pair(it.kmComApp, 8000) },
    Conquista("pe_leve", "Pé Leve", "Um tanque rendendo 10% acima do consumo cadastrado") {
        sim(trechos(it.abastecimentos).any { t -> t.consumo / it.moto.consumoPadrao in 1.1..1.8 }) // acima disso, faltou anotar algum abastecimento
    },
    Conquista("oleo_em_dia", "Óleo em Dia", "3 trocas de óleo feitas no prazo", "trocas") {
        Pair(it.manutencoes.count { m -> "oleo" in m.noPrazo }, 3)
    },
    Conquista("mecanico", "Mecânico de Garagem", "10 manutenções registradas", "manut.") { Pair(it.manutencoes.size, 10) },
    Conquista("preparado", "Saiu Preparado", "Completou o checklist antes de sair") { sim(it.checklistCompleto) },
    Conquista("tudo_em_dia", "Tudo em Dia", "IPVA, licenciamento e CNH cadastrados e em dia") {
        val hoje = LocalDate.now().toEpochDay()
        val d = it.documentos
        sim(listOf(d.ipva, d.licenciamento, d.cnh).all { dia -> dia != null && dia >= hoje })
    },
    Conquista("madrugador", "Madrugador", "Abasteceu antes das 6h da manhã") {
        sim(it.abastecimentos.any { a -> Calendar.getInstance().apply { timeInMillis = a.data }.get(Calendar.HOUR_OF_DAY) < 6 })
    },
    Conquista("primeira_viagem", "Pé na Estrada", "Gravou uma viagem de 30 km ou mais") { sim(it.viagens.any { v -> v.km >= 30 }) },
    Conquista("longa_estrada", "Longa Estrada", "Uma viagem gravada de 300 km ou mais", "km") {
        Pair((it.viagens.maxOfOrNull { v -> v.km } ?: 0.0).toInt(), 300)
    },
    Conquista("turista", "Turista", "5 cidades no passaporte", "cidades") { Pair(it.carimbos.size, 5) },
    Conquista("desbravador_ap", "Desbravador do Amapá", "Os 16 municípios do Amapá no passaporte", "munic.") {
        Pair(municipiosApVisitados(it.carimbos).size, 16)
    },
    Conquista("fe_no_tanque", "Fé no Tanque", "Chegou ao posto com o tanque quase seco. Não repita!", aviso = true) {
        sim(it.abastecimentos.any { a -> a.litros >= it.moto.tanque * 0.9 })
    },
)

/**
 * Confere as conquistas, salva as novas com a data e devolve as recém-desbloqueadas.
 * Conquista desbloqueada só volta a ser bloqueada quando veio de um km errado (ver [medalhasSemBase]).
 */
fun sincronizarConquistas(store: Store, dados: DadosConquista): List<Conquista> {
    val salvas = store.loadConquistas().toMutableMap()
    val novas = CONQUISTAS.filter { c ->
        if (c.id in salvas) return@filter false
        val (atual, meta) = c.progresso(dados)
        atual >= meta
    }
    if (novas.isNotEmpty()) {
        val agora = System.currentTimeMillis()
        novas.forEach { salvas[it.id] = agora }
        store.saveConquistas(salvas)
    }
    return novas
}

/** Medalha em laranja para as conquistas de aviso. */
private val MEDALHA_AVISO = MEDALHA.map { it.replace('p', 'o').replace('P', 'O') }

@Composable
fun TelaConquistas(dados: DadosConquista, desbloqueadas: Map<String, Long>, voltar: () -> Unit) {
    val context = LocalContext.current
    val total = CONQUISTAS.count { !it.aviso }
    val feitas = CONQUISTAS.count { !it.aviso && it.id in desbloqueadas }
    Titulo("Medalhas", "$feitas de $total desbloqueadas", voltar)
    PixelBar(feitas.toFloat() / total, Yellow)
    Text(
        "Toque numa medalha desbloqueada para compartilhar." +
            if (dados.kmInicial > 0) " Os km contam desde ${fmtInt(dados.kmInicial)} km, pelas fotos do painel e pelas viagens gravadas." else "",
        style = body(14, Slate),
    )

    CONQUISTAS.chunked(3).forEach { linha ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            linha.forEach { c ->
                val feita = c.id in desbloqueadas
                CelulaConquista(
                    c, dados, feita,
                    Modifier.weight(1f).fillMaxHeight().clickable(enabled = feita, role = Role.Button, onClickLabel = "Compartilhar") {
                        Card.compartilhar(context, Card.conquista(context, c, desbloqueadas[c.id]), "Conquista no Rodaê: ${c.nome}!")
                    },
                )
            }
            repeat(3 - linha.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun CelulaConquista(c: Conquista, dados: DadosConquista, feita: Boolean, modifier: Modifier) {
    val fundo = when {
        feita && c.aviso -> AvisoFundo
        feita -> CartaoFundo
        else -> Apagado
    }
    val estado = when {
        feita && c.aviso -> "aviso"
        feita -> "desbloqueada"
        else -> "bloqueada"
    }
    Column(
        modifier
            .background(fundo, FormaPixel)
            .padding(horizontal = 6.dp, vertical = 10.dp)
            .semantics(mergeDescendants = true) { contentDescription = "${c.nome}, $estado. ${c.descricao}" },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MedalhaImagem(c, feita, 72.dp)
        Text(c.nome, style = pixel(14), textAlign = TextAlign.Center)
        Text(c.descricao, style = body(12, Slate), textAlign = TextAlign.Center)
        if (!feita && c.unidade != null) {
            val (atual, meta) = c.progresso(dados)
            Text("${fmtInt(atual.coerceAtMost(meta))} / ${fmtInt(meta)} ${c.unidade}", style = body(11, DarkOrange), textAlign = TextAlign.Center)
        }
        if (feita && c.aviso) Text("AVISO", style = body(10, DarkOrange))
    }
}

/** Arte da medalha (SpriteCook). Bloqueada: cinza e apagada. */
fun medalhaRes(context: android.content.Context, id: String): Int =
    context.resources.getIdentifier("medalha_$id", "drawable", context.packageName)

@androidx.compose.runtime.Composable
fun MedalhaImagem(c: Conquista, feita: Boolean, tamanho: androidx.compose.ui.unit.Dp) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val res = androidx.compose.runtime.remember(c.id) { medalhaRes(context, c.id) }
    if (res == 0) {
        PixelSprite(if (c.aviso) MEDALHA_AVISO else MEDALHA, tamanho / 24, cinza = !feita)
        return
    }
    val img = androidx.compose.ui.graphics.ImageBitmap.imageResource(res)
    val filtro = androidx.compose.runtime.remember(feita) {
        if (feita) null else androidx.compose.ui.graphics.ColorFilter.colorMatrix(
            androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) }
        )
    }
    androidx.compose.foundation.Image(
        img, c.nome,
        Modifier.size(tamanho),
        alpha = if (feita) 1f else 0.45f,
        colorFilter = filtro,
        filterQuality = androidx.compose.ui.graphics.FilterQuality.None,
    )
}
