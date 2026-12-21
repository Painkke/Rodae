package com.painkke.rodae

import org.json.JSONObject

/** Tipos de ponto de apoio, com a cor do marcador no mapa. */
enum class Categoria(val nome: String, val cor: Int, val filtros: List<String>) {
    POSTO("Postos", 0xFFF2722B.toInt(), listOf("[\"amenity\"=\"fuel\"]")),
    BORRACHARIA("Borracharias", 0xFF1B2238.toInt(), listOf("[\"shop\"=\"tyres\"]")),
    OFICINA("Oficinas", 0xFF7A2E8E.toInt(), listOf("[\"shop\"=\"motorcycle\"]", "[\"shop\"=\"motorcycle_repair\"]", "[\"craft\"=\"motorcycle_repair\"]", "[\"shop\"=\"car_repair\"]")),
    POLICIA("Polícia/PRF", 0xFF2B6CB0.toInt(), listOf("[\"amenity\"=\"police\"]")),
    SAUDE("Hospitais", 0xFFC0392B.toInt(), listOf("[\"amenity\"=\"hospital\"]", "[\"amenity\"=\"clinic\"]")),
}

data class Lugar(val nome: String, val categoria: Categoria, val ponto: Ponto, val distanciaKm: Double = 0.0)

private fun categoriaDe(tags: JSONObject): Categoria? = when {
    tags.optString("amenity") == "fuel" -> Categoria.POSTO
    tags.optString("shop") == "tyres" -> Categoria.BORRACHARIA
    tags.optString("shop") in listOf("motorcycle", "motorcycle_repair", "car_repair") ||
        tags.optString("craft") == "motorcycle_repair" -> Categoria.OFICINA
    tags.optString("amenity") == "police" -> Categoria.POLICIA
    tags.optString("amenity") in listOf("hospital", "clinic") -> Categoria.SAUDE
    else -> null
}

private fun nomeDe(tags: JSONObject, c: Categoria): String {
    val nome = tags.optString("name").ifBlank { tags.optString("brand") }.ifBlank { tags.optString("operator") }
    return nome.ifBlank {
        when (c) {
            Categoria.POSTO -> "Posto sem nome"
            Categoria.BORRACHARIA -> "Borracharia"
            Categoria.OFICINA -> "Oficina"
            Categoria.POLICIA -> "Polícia"
            Categoria.SAUDE -> "Hospital/clínica"
        }
    }
}

/** Lê a resposta do Overpass e devolve os lugares com a distância até [referencia]. */
private fun lerLugares(json: JSONObject, referencia: Ponto?): List<Lugar> {
    val els = json.optJSONArray("elements") ?: return emptyList()
    val out = mutableListOf<Lugar>()
    for (i in 0 until els.length()) {
        val e = els.getJSONObject(i)
        val tags = e.optJSONObject("tags") ?: continue
        val c = categoriaDe(tags) ?: continue
        val lat = if (e.has("lat")) e.getDouble("lat") else e.optJSONObject("center")?.optDouble("lat") ?: continue
        val lon = if (e.has("lon")) e.getDouble("lon") else e.optJSONObject("center")?.optDouble("lon") ?: continue
        val p = Ponto(lat, lon)
        out += Lugar(nomeDe(tags, c), c, p, referencia?.let { distanciaKm(it, p) } ?: 0.0)
    }
    return out.distinctBy { "${it.nome}|${"%.4f".format(it.ponto.lat)}|${"%.4f".format(it.ponto.lon)}" }
}

private fun coord(p: Ponto) = String.format(java.util.Locale.US, "%.5f,%.5f", p.lat, p.lon)

/** Pontos de apoio num raio de [raioKm] em volta de [centro]. Roda fora da tela (use dentro de Rede.fundo). */
fun buscarPerto(centro: Ponto, raioKm: Int, categorias: Set<Categoria>): List<Lugar> {
    val r = raioKm * 1000
    val partes = categorias.flatMap { c -> c.filtros.map { f -> "nwr$f(around:$r,${coord(centro)});" } }
    if (partes.isEmpty()) return emptyList()
    val q = "[out:json][timeout:60];(${partes.joinToString("")});out center 300;"
    return lerLugares(Rede.overpass(q), centro).sortedBy { it.distanciaKm }
}

/** Postos a até [raioM] metros da rota (a rota é resumida em no máximo 70 pontos). */
fun postosNaRota(rota: List<Ponto>, raioM: Int = 1500): List<Lugar> {
    val linha = amostrar(rota, 70).joinToString(",") { coord(it) }
    val q = "[out:json][timeout:90];(nwr[\"amenity\"=\"fuel\"](around:$raioM,$linha););out center 500;"
    return lerLugares(Rede.overpass(q), null)
}
