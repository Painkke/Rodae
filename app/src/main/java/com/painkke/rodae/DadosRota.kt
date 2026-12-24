package com.painkke.rodae

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/*
 * Busca tudo que o planejador precisa saber sobre a rota: onde tem terra, cidades,
 * postos, borracharias, hospitais, pousadas e a previsão de chuva hora a hora.
 * Roda fora da tela (dentro de Rede.fundo).
 */

/** Rota já resumida, com o km de cada ponto. */
class Trajeto(val pontos: List<Ponto>, val kmTotal: Double) {
    val acumulado: DoubleArray = kmAcumulado(pontos)
    private val fator = kmTotal / acumulado.last().coerceAtLeast(0.001)

    /** Em que km da rota fica [p], e a que distância (km) ele está da estrada. */
    fun noKm(p: Ponto): Pair<Double, Double> = posicaoNaRota(p, pontos, acumulado).let { (k, d) -> k * fator to d }

    fun ponto(km: Double): Ponto = pontoNoKm(pontos, acumulado, km / fator)

    /** O km da rota em cada ponto da linha. */
    fun kms(): DoubleArray = DoubleArray(acumulado.size) { acumulado[it] * fator }
}

data class DadosRota(
    val trajeto: Trajeto,
    val postos: List<NaRota>,
    val cidades: List<NaRota>,
    val apoio: List<Pair<Lugar, Double>>, // lugar e km da rota
    val terra: List<TrechoKm>,
    val avisos: List<String>,
)

private val TERRA = "^(unpaved|dirt|ground|gravel|compacted|sand|earth|mud|fine_gravel|pebblestone|grass|dirt/sand)$"

/** Lê os trechos de terra que encostam na rota. */
fun lerTerra(json: JSONObject, t: Trajeto): List<TrechoKm> {
    val els = json.optJSONArray("elements") ?: return emptyList()
    val out = mutableListOf<TrechoKm>()
    for (i in 0 until els.length()) {
        val g = els.getJSONObject(i).optJSONArray("geometry") ?: continue
        val kms = (0 until g.length()).mapNotNull { j ->
            val n = g.getJSONObject(j)
            val (km, longe) = t.noKm(Ponto(n.getDouble("lat"), n.getDouble("lon")))
            if (longe <= 0.1) km else null
        }
        if (kms.size >= 2 && kms.max() - kms.min() >= 0.3) out += TrechoKm(kms.min(), kms.max())
    }
    return juntarTrechos(out)
}

/** Busca os dados da rota. O que falhar vira aviso, não erro. [avisar] conta o que cada parte achou. */
fun buscarDadosDaRota(rota: Rede.Rota, avisar: (Etapa, Achado) -> Unit = { _, _ -> }): DadosRota {
    val t = Trajeto(amostrar(rota.pontos, 1500), rota.km)
    val avisos = mutableListOf<String>()
    val linha = amostrar(rota.pontos, 150).joinToString(",") { coord(it) }

    var postos = emptyList<NaRota>()
    var cidades = emptyList<NaRota>()
    var apoio = emptyList<Pair<Lugar, Double>>()
    try {
        val q = "[out:json][timeout:80];(" +
            "nwr[\"amenity\"=\"fuel\"](around:1500,$linha);" +
            "nwr[\"shop\"~\"^(tyres|motorcycle|motorcycle_repair)$\"](around:2000,$linha);" +
            "nwr[\"craft\"=\"motorcycle_repair\"](around:2000,$linha);" +
            "nwr[\"amenity\"~\"^(hospital|clinic|police)$\"](around:3000,$linha);" +
            "nwr[\"tourism\"~\"^(hotel|guest_house|motel|hostel)$\"](around:3000,$linha);" +
            "node[\"place\"~\"^(city|town|village)$\"](around:6000,$linha);" +
            ");out center 2000;"
        val json = Rede.overpass(q)
        val lugares = lerLugares(json, null).mapNotNull { l ->
            val (km, longe) = t.noKm(l.ponto)
            if (longe <= 3.5) l.copy(distanciaKm = longe) to km else null
        }
        apoio = lugares.sortedBy { it.second }
        postos = lugares.filter { it.first.categoria == Categoria.POSTO && it.first.distanciaKm <= 2.0 }
            .map { (l, km) -> NaRota(km, l.nome, l.ponto) }
        cidades = lerCidades(json, t)
    } catch (e: Exception) {
        avisos += "Não consegui buscar postos, cidades e apoio da rota agora (o serviço do mapa está ocupado). Tente de novo em 1 minuto."
    }
    avisar(Etapa.APOIO, if (avisos.isEmpty()) Achado(achadoDoApoio(DadosRota(t, postos, cidades, apoio, emptyList(), avisos))) else Achado("o serviço do mapa não respondeu", ok = false))

    var terra = emptyList<TrechoKm>()
    var semTerra = false
    try {
        val linhaFina = amostrar(rota.pontos, 500).joinToString(",") { coord(it) }
        val q = "[out:json][timeout:80];way(around:60,$linhaFina)[\"highway\"][\"surface\"~\"$TERRA\"];out geom;"
        terra = lerTerra(Rede.overpass(q), t)
    } catch (e: Exception) {
        avisos += "Não consegui ver se a rota tem estrada de terra agora."
        semTerra = true
    }
    val kmDeTerra = terra.sumOf { it.km }
    avisar(
        Etapa.TERRA,
        when {
            semTerra -> Achado("o serviço do mapa não respondeu", ok = false)
            kmDeTerra >= TERRA_QUE_CONTA -> Achado("${kmDeTerra.toInt()} km de terra no caminho")
            else -> Achado("nenhum trecho marcado no mapa")
        },
    )
    return DadosRota(t, postos, cidades, apoio, terra, avisos)
}

private fun lerCidades(json: JSONObject, t: Trajeto): List<NaRota> {
    val els = json.optJSONArray("elements") ?: return emptyList()
    val out = mutableListOf<NaRota>()
    for (i in 0 until els.length()) {
        val e = els.getJSONObject(i)
        val tags = e.optJSONObject("tags") ?: continue
        val tipo = tags.optString("place")
        val nome = tags.optString("name")
        if (tipo.isBlank() || nome.isBlank()) continue
        if (!e.has("lat")) continue
        val p = Ponto(e.getDouble("lat"), e.getDouble("lon"))
        val (km, longe) = t.noKm(p)
        if (longe <= 6.0) out += NaRota(km, nome, p, tipo)
    }
    return out.sortedBy { it.km }
}

// ---------- Chuva hora a hora ----------

/** Previsão hora a hora de um lugar: hora (epoch s), chance de chuva (%), temperatura. */
class SerieClima(val horas: LongArray, val chuva: IntArray, val temp: DoubleArray) {
    /** O que se espera na hora [ms] (epoch ms). Nulo se estiver fora da previsão (mais de 16 dias). */
    fun em(ms: Long): Pair<Int, Int>? {
        val s = ms / 1000
        if (horas.isEmpty() || s < horas.first() - 3600 || s > horas.last() + 3600) return null
        var i = horas.indexOfLast { it <= s }
        if (i < 0) i = 0
        return chuva[i] to temp[i].toInt()
    }
}

/** Previsão hora a hora para vários lugares de uma vez (Open-Meteo, até 16 dias). */
fun buscarClimaHorario(pontos: List<Ponto>): List<SerieClima?> {
    if (pontos.isEmpty()) return emptyList()
    val lats = pontos.joinToString(",") { String.format(Locale.US, "%.3f", it.lat) }
    val lons = pontos.joinToString(",") { String.format(Locale.US, "%.3f", it.lon) }
    val txt = Rede.texto(
        "https://api.open-meteo.com/v1/forecast?latitude=$lats&longitude=$lons" +
            "&hourly=precipitation_probability,temperature_2m&forecast_days=16&timeformat=unixtime&timezone=UTC",
        timeoutSeg = 45,
    ).trim()
    fun ler(o: JSONObject): SerieClima? {
        val h = o.optJSONObject("hourly") ?: return null
        val tt = h.getJSONArray("time")
        val pp = h.getJSONArray("precipitation_probability")
        val te = h.getJSONArray("temperature_2m")
        val n = tt.length()
        return SerieClima(
            LongArray(n) { tt.getLong(it) },
            IntArray(n) { if (pp.isNull(it)) 0 else pp.getInt(it) },
            DoubleArray(n) { if (te.isNull(it)) 0.0 else te.getDouble(it) },
        )
    }
    return if (txt.startsWith("[")) JSONArray(txt).let { a -> (0 until a.length()).map { ler(a.getJSONObject(it)) } }
    else listOf(ler(JSONObject(txt)))
}

/** A pior chance de chuva nas paradas do 1º dia, se sair com [deltaMin] minutos de diferença. */
fun piorChuvaDia1(r: Roteiro, clima: List<SerieClima?>, deltaMin: Int): Int? {
    val vals = r.paradas.mapIndexedNotNull { i, p ->
        if (p.dia != 1) null else clima.getOrNull(i)?.em(p.hora + deltaMin * 60_000L)?.first
    }
    return vals.maxOrNull()
}

/**
 * Não vale fugir da chuva para pegar estrada no escuro: a mudança não pode adiantar a saída para antes das
 * 5h nem empurrar o fim do primeiro dia para depois das 18h30.
 */
fun mudancaDeDia(r: Roteiro, deltaMin: Int, zona: ZoneId = ZoneId.systemDefault()): Boolean {
    fun minuto(ms: Long) = Instant.ofEpochMilli(ms).atZone(zona).let { it.hour * 60 + it.minute }
    val saida = r.paradas.first().hora
    val fimDoDia1 = r.paradas.last { it.dia == 1 }.hora
    return if (deltaMin < 0) minuto(saida + deltaMin * 60_000L) in 5 * 60..minuto(saida)
    else minuto(fimDoDia1 + deltaMin * 60_000L) in minuto(saida)..18 * 60 + 30
}

/**
 * Sugere outro horário de saída (de 2h30 antes a 1h30 depois) se ele diminuir bem a chuva no caminho, sempre
 * de dia. Devolve os minutos de diferença e a nova pior chance de chuva.
 */
fun sugerirSaida(r: Roteiro, clima: List<SerieClima?>, zona: ZoneId = ZoneId.systemDefault()): Pair<Int, Int>? {
    val atual = piorChuvaDia1(r, clima, 0) ?: return null
    val melhor = (-150..90 step 30).filter { it != 0 && mudancaDeDia(r, it, zona) }
        .mapNotNull { d -> piorChuvaDia1(r, clima, d)?.let { d to it } }
        .minWithOrNull(compareBy({ it.second }, { kotlin.math.abs(it.first) })) ?: return null
    return if (atual - melhor.second >= 20) melhor else null
}
