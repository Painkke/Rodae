package com.painkke.rodae

import org.json.JSONArray
import org.json.JSONObject

/*
 * Onde fica a prefeitura de cada cidade, e se uma selfie de prova foi mesmo tirada na frente dela.
 * O lugar vem do OpenStreetMap, que não tem todas. Onde falta, vale estar perto do centro da cidade,
 * e o app diz isso na lista e no dossiê. Só regras aqui; a tela está em TelaSelfie.kt.
 */

/** Até onde ainda é "na frente da prefeitura". O ponto do mapa é o meio do prédio. */
const val PERTO_DA_PREFEITURA_M = 200

/** Sem a prefeitura no mapa: até onde ainda é dentro da cidade. */
const val PERTO_DO_CENTRO_M = 3000

/** Acima disto o GPS está sem sinal bom, e a selfie espera. */
const val GPS_FRACO_M = 150

data class Prefeitura(val ponto: Ponto, val rua: String? = null)

/** O que o mapa sabe de uma cidade. */
data class LugarDaCidade(val prefeituras: List<Prefeitura>, val centro: Ponto?)

enum class Veredito(val id: String) {
    /** O GPS da foto estava na frente da prefeitura. */
    PREFEITURA("prefeitura"),
    /** O mapa não tem a prefeitura, mas a foto foi tirada no centro da cidade. */
    CIDADE("cidade"),
    /** A pessoa disse que a prefeitura não está onde o mapa mostra. Vai no dossiê, mas só conta para quem homologa. */
    AVISO("aviso"),
    /** Tirada em outro lugar. Fica guardada, mas não conta. */
    NAO_VALEU("nao"),
    /** Faltou internet para conferir. Não conta ainda. */
    CONFERIR("conferir");

    val vale: Boolean get() = this == PREFEITURA || this == CIDADE
    /** Estava mesmo na cidade: carimba o passaporte e entra no dossiê. */
    val naCidade: Boolean get() = vale || this == AVISO
}

/** O resultado de conferir um lugar. [metros] até a prefeitura (ou até o centro, se ela não está no mapa). */
data class LugarConferido(val veredito: Veredito, val metros: Int? = null, val rua: String? = null, val peloCentro: Boolean = false)

/**
 * A pessoa estava no lugar certo? [lugar] é null quando não deu para saber onde fica a prefeitura.
 * O erro do próprio GPS (até 100 m) conta a favor de quem está lá. [naCidade]: o nome da cidade confere?
 */
fun conferirLugar(p: Ponto, precisaoM: Int, lugar: LugarDaCidade?, naCidade: Boolean? = null): LugarConferido {
    if (lugar == null) return LugarConferido(Veredito.CONFERIR)
    val folga = precisaoM.coerceIn(0, 100)
    val perto = lugar.prefeituras.minByOrNull { distanciaKm(p, it.ponto) }
    if (perto != null) {
        val m = Math.round(distanciaKm(p, perto.ponto) * 1000).toInt()
        return LugarConferido(if (m <= PERTO_DA_PREFEITURA_M + folga) Veredito.PREFEITURA else Veredito.NAO_VALEU, m, perto.rua)
    }
    // Nem a prefeitura nem o centro estão no mapa: sobra o nome da cidade que o GPS deu
    val centro = lugar.centro ?: return LugarConferido(when (naCidade) { true -> Veredito.CIDADE; false -> Veredito.NAO_VALEU; null -> Veredito.CONFERIR })
    val m = Math.round(distanciaKm(p, centro) * 1000).toInt()
    return LugarConferido(if (m <= PERTO_DO_CENTRO_M + folga) Veredito.CIDADE else Veredito.NAO_VALEU, m, peloCentro = true)
}

/** O que a pessoa encontrou no lugar. [naFrente]: o prédio está lá, então a selfie ainda é na frente dele. */
enum class Problema(val id: String, val nome: String, val naFrente: Boolean, val pergunta: String) {
    REFORMA("reforma", "Em reforma ou interditada", true, "O que dá para ver? (opcional)"),
    MUDOU("mudou", "Mudou de endereço", false, "Onde ela fica agora?"),
    NAO_EXISTE("nao_existe", "Não existe prefeitura aqui", false, "O que tem no lugar?"),
    MAPA("mapa", "O mapa está errado", false, "Onde ela fica de verdade?"),
}

/** A explicação serve? Na reforma é opcional, porque o GPS já prova o lugar. */
fun Problema.explicado(texto: String): Boolean = naFrente || texto.trim().length >= 8

/**
 * Confere o lugar levando em conta o problema informado. Em reforma, nada muda: tem que estar na frente.
 * Nos outros, basta estar a até 3 km de onde ela deveria ficar, e a prova sai "com aviso": quem homologa decide.
 * Ela não entra na conta do app, senão era só dizer que mudou para valer de qualquer lugar.
 */
fun conferirLugar(p: Ponto, precisaoM: Int, lugar: LugarDaCidade?, naCidade: Boolean?, problema: Problema?): LugarConferido {
    val c = conferirLugar(p, precisaoM, lugar, naCidade)
    if (problema == null || problema.naFrente || c.veredito != Veredito.NAO_VALEU) return c
    return if ((c.metros ?: return c) <= PERTO_DO_CENTRO_M) c.copy(veredito = Veredito.AVISO) else c
}

/** "Mudou de endereço: agora fica na praça". */
fun Prova.aviso(): String? = problema?.let { if (explicacao.isBlank()) it.nome else "${it.nome}: ${explicacao.trim().trimEnd('.')}" }

/** "38 m", "2,3 km", "590 km". */
fun distanciaCurta(metros: Int): String = when {
    metros < 1000 -> "$metros m"
    metros < 10_000 -> "${fmt(metros / 1000.0, 1)} km"
    else -> "${fmtInt(metros / 1000)} km"
}

/** Por que a prova vale ou não vale, em uma frase. */
fun Prova.motivo(): String {
    val d = metros?.let { distanciaCurta(it) }
    val nota = aviso()?.let { " $it." } ?: ""
    return when (veredito) {
        Veredito.PREFEITURA -> (if (d != null) "A $d da prefeitura." else "Na frente da prefeitura.") + nota
        Veredito.CIDADE -> if (nota.isNotEmpty()) "${nota.trim()} O GPS confirmou a cidade, e o dossiê mostra este aviso." else "O mapa não tem a prefeitura daqui. O GPS confirmou a cidade, e o dossiê avisa isso."
        Veredito.AVISO -> "${nota.trim()} Vai no dossiê, e quem homologa decide. O app não conta sozinho."
        Veredito.NAO_VALEU -> when {
            d == null -> "A foto foi tirada em outro lugar. Não conta no desafio."
            peloCentro -> "A foto foi tirada a $d do centro da cidade. Não conta no desafio."
            else -> "A foto foi tirada a $d da prefeitura. Não conta no desafio."
        }
        Veredito.CONFERIR -> "O app ainda não conseguiu conferir o lugar. Por enquanto não conta."
    }
}

/** As que vão no dossiê: as que contam e as com aviso, para quem homologa decidir. */
fun Map<String, Prova>.paraODossie(d: Desafio): Map<String, Prova> = filter { (cidade, p) -> cidade in d.cidades && p.veredito.naCidade }

/** Só as provas que contam para o desafio. */
fun Map<String, Prova>.valendo(d: Desafio): Map<String, Prova> = filter { (cidade, p) -> cidade in d.cidades && p.veredito.vale }

// ---------- O passaporte depois de conferir as provas antigas ----------

/** O que mudou ao conferir de novo as provas. */
data class RevisaoDeProvas(val provas: List<Prova>, val carimbos: Map<String, Long>, val sairam: List<Prova>, val carimbosTirados: List<String>, val carimbosNovos: List<String>)

/**
 * Uma prova tirada longe também tinha carimbado a cidade no passaporte. O carimbo dela tem a mesma hora da foto.
 * Se a pessoa estava na cidade, só longe da prefeitura, o carimbo fica: o passaporte é de cidade visitada.
 * Se estava em outra, sai o errado e entra o da cidade certa, a não ser que uma viagem gravada tenha passado lá.
 */
fun acertarCarimbos(uf: String, provas: List<Prova>, antes: List<Prova>, carimbos: Map<String, Long>, viagens: Map<Long, List<String>>): RevisaoDeProvas {
    val c = carimbos.toMutableMap()
    val tirados = mutableListOf<String>()
    val novos = mutableListOf<String>()
    provas.filter { it.veredito == Veredito.NAO_VALEU }.forEach { p ->
        val chave = "${p.cidade}/$uf"
        if (mesmaCidade(p.detectada, p.cidade, uf) || c[chave] != p.quando) return@forEach
        val passou = viagens.filterValues { chave in it }.keys.minOrNull()
        if (passou != null) c[chave] = passou else { c -= chave; tirados += chave }
        p.detectada?.let { certa -> if (certa !in c) { c[certa] = p.quando; novos += certa } }
    }
    val contava = antes.associateBy { it.cidade }
    val sairam = provas.filter { p -> p.veredito == Veredito.NAO_VALEU && contava[p.cidade]?.veredito != Veredito.NAO_VALEU }
    return RevisaoDeProvas(provas, c, sairam, tirados, novos)
}

/** O aviso que aparece uma vez, para ninguém achar que o app perdeu a conquista. */
fun avisoDaRevisao(sairam: List<Prova>, tirados: List<String>, novos: List<String>, medalhas: List<String>): String? {
    if (sairam.isEmpty() && tirados.isEmpty() && medalhas.isEmpty()) return null
    fun nomes(l: List<String>) = l.map { it.substringBefore("/") }.let { if (it.size < 2) it.joinToString() else it.dropLast(1).joinToString(", ") + " e " + it.last() }
    return listOfNotNull(
        "O app agora confere se a selfie foi tirada na frente da prefeitura, e olhou de novo as suas pelo GPS de cada foto.",
        sairam.takeIf { it.isNotEmpty() }?.joinToString("\n") { "${it.cidade}: ${it.motivo().removeSuffix(" Não conta no desafio.").replaceFirstChar(Char::lowercase)}" }?.let { "$it\n" + if (sairam.size == 1) "Ela não conta mais no desafio." else "Elas não contam mais no desafio." },
        tirados.takeIf { it.isNotEmpty() }?.let { "Saiu do passaporte: ${nomes(it)}." + if (novos.isNotEmpty()) " Entrou: ${nomes(novos)}." else "" },
        medalhas.takeIf { it.isNotEmpty() }?.let { if (it.size == 1) "A medalha ${it[0]} contava com esse carimbo e ficou bloqueada de novo." else "As medalhas ${nomes(it)} contavam com esse carimbo e ficaram bloqueadas de novo." },
        "As fotos continuam guardadas. É só refazer quando passar lá.",
    ).joinToString("\n\n")
}

// ---------- Achar a prefeitura ----------

/** O que já vem no app, para conferir até sem internet. Fonte: OpenStreetMap (27/12/2026). */
internal val PREFEITURAS_AP: Map<String, List<Prefeitura>> = mapOf(
    "Macapá" to listOf(Prefeitura(Ponto(0.04106, -51.05739), "Avenida FAB"), Prefeitura(Ponto(0.03845, -51.06012), "Avenida Presidente Getúlio Vargas")),
    "Santana" to listOf(Prefeitura(Ponto(-0.03077, -51.17828))),
    "Amapá" to listOf(Prefeitura(Ponto(2.05197, -50.79154))),
    "Calçoene" to listOf(Prefeitura(Ponto(2.49333, -50.95162))),
    "Cutias" to listOf(Prefeitura(Ponto(0.97248, -50.79962))),
    "Itaubal" to listOf(Prefeitura(Ponto(0.60295, -50.69906))),
    "Laranjal do Jari" to listOf(Prefeitura(Ponto(-0.84113, -52.52044))),
    "Porto Grande" to listOf(Prefeitura(Ponto(0.70525, -51.40947))),
    "Serra do Navio" to listOf(Prefeitura(Ponto(0.90133, -52.00265))),
    "Tartarugalzinho" to listOf(Prefeitura(Ponto(1.50615, -50.91038))),
    "Vitória do Jari" to listOf(Prefeitura(Ponto(-0.92914, -52.42167))),
)

internal val CENTROS_AP: Map<String, Ponto> = mapOf(
    "Amapá" to Ponto(2.0527, -50.7957),
    "Calçoene" to Ponto(2.5048, -50.9512),
    "Cutias" to Ponto(0.9708, -50.8005),
    "Ferreira Gomes" to Ponto(0.8573, -51.1795),
    "Itaubal" to Ponto(0.6022, -50.6996),
    "Laranjal do Jari" to Ponto(-0.8411, -52.5204),
    "Macapá" to Ponto(0.0349, -51.0694),
    "Mazagão" to Ponto(-0.1134, -51.2891),
    "Oiapoque" to Ponto(3.8407, -51.8331),
    "Pedra Branca do Amapari" to Ponto(0.7774, -51.9503),
    "Porto Grande" to Ponto(0.7028, -51.4042),
    "Pracuúba" to Ponto(1.7454, -50.7892),
    "Santana" to Ponto(-0.0454, -51.1729),
    "Serra do Navio" to Ponto(0.9014, -52.0036),
    "Tartarugalzinho" to Ponto(1.5065, -50.9087),
    "Vitória do Jari" to Ponto(-0.9380, -52.4240),
)

fun lugarNoApp(cidade: String, uf: String): LugarDaCidade? =
    if (uf != "AP") null else CENTROS_AP.entries.firstOrNull { semAcento(it.key) == semAcento(cidade) }?.let { LugarDaCidade(PREFEITURAS_AP[it.key].orEmpty(), it.value) }

/** O mapa às vezes marca a câmara e as secretarias como se fossem a prefeitura. */
private val NAO_E_PREFEITURA = Regex("camara|secretaria|subprefeitura|administracao regional|vereador|anexo")

internal fun lerPrefeituras(json: JSONObject, cidade: String?): LugarDaCidade {
    val els = json.optJSONArray("elements") ?: JSONArray()
    val achadas = mutableListOf<Prefeitura>()
    var centro: Ponto? = null
    for (i in 0 until els.length()) {
        val e = els.getJSONObject(i)
        val tags = e.optJSONObject("tags") ?: continue
        val onde = if (e.has("lat")) e else e.optJSONObject("center") ?: continue
        val p = Ponto(onde.getDouble("lat"), onde.getDouble("lon"))
        val nome = semAcento(tags.optString("name"))
        when {
            tags.has("place") -> if (cidade == null || nome == semAcento(cidade)) centro = p
            !NAO_E_PREFEITURA.containsMatchIn(nome) -> achadas += Prefeitura(p, tags.optString("addr:street").takeIf { it.isNotBlank() })
        }
    }
    return LugarDaCidade(achadas.distinct(), centro)
}

/** Pergunta ao mapa. Roda fora da tela; dá erro sem internet. */
private fun buscarPrefeitura(cidade: String, uf: String): LugarDaCidade {
    val nome = cidade.replace("\\", "").replace("\"", "")
    val predio = { onde: String -> "nwr($onde)[\"amenity\"=\"townhall\"];nwr($onde)[\"office\"=\"government\"][\"name\"~\"^Prefeitura\",i];" }
    val achado = lerPrefeituras(
        Rede.overpass(
            "[out:json][timeout:18];area[\"ISO3166-2\"=\"BR-$uf\"]->.e;" +
                "rel(area.e)[\"boundary\"=\"administrative\"][\"admin_level\"=\"8\"][\"name\"=\"$nome\"];map_to_area->.c;" +
                "(${predio("area.c")}node(area.c)[\"place\"~\"^(city|town|village)$\"][\"name\"=\"$nome\"];);out center tags 60;", 20,
        ),
        cidade,
    )
    if (achado.prefeituras.isNotEmpty() || achado.centro != null) return achado
    // O nome no mapa pode ser um pouco diferente do nome do IBGE (Luís e Luiz): acha o município pela busca
    val limite = Rede.limiteDoMunicipio(cidade, uf) ?: return achado
    return lerPrefeituras(
        Rede.overpass("[out:json][timeout:18];rel($limite)->.r;.r map_to_area->.c;(${predio("area.c")}node(r.r:\"admin_centre\")[\"place\"];node(r.r:\"label\")[\"place\"];);out center tags 60;", 20),
        null,
    )
}

private const val VALIDADE_MS = 60L * 86_400_000

internal fun lugarEmJson(l: LugarDaCidade, quando: Long): JSONObject = JSONObject().put("t", quando)
    .put("p", JSONArray().also { a -> l.prefeituras.forEach { a.put(JSONObject().put("la", it.ponto.lat).put("lo", it.ponto.lon).put("r", it.rua ?: "")) } })
    .also { o -> l.centro?.let { o.put("la", it.lat).put("lo", it.lon) } }

internal fun lugarDoJson(o: JSONObject): LugarDaCidade {
    val a = o.optJSONArray("p") ?: JSONArray()
    return LugarDaCidade(
        (0 until a.length()).map { i -> a.getJSONObject(i).let { Prefeitura(Ponto(it.getDouble("la"), it.getDouble("lo")), it.optString("r").takeIf { r -> r.isNotBlank() }) } },
        if (o.has("la")) Ponto(o.getDouble("la"), o.getDouble("lo")) else null,
    )
}

private fun Store.guardadas(): JSONObject = try { JSONObject(prefsTexto("prefeituras") ?: "{}") } catch (e: Exception) { JSONObject() }

/** O que dá para saber sem internet: o que vem no app e o que já foi perguntado. Null quando é preciso perguntar. */
fun Store.lugarSemInternet(cidade: String, uf: String): LugarDaCidade? {
    lugarNoApp(cidade, uf)?.takeIf { it.prefeituras.isNotEmpty() }?.let { return it }
    val g = guardadas().optJSONObject("$cidade/$uf") ?: return null
    return if (System.currentTimeMillis() - g.optLong("t") < VALIDADE_MS) lugarDoJson(g) else null
}

/**
 * Onde fica a prefeitura: primeiro o que vem no app, depois o que já foi perguntado, depois a internet.
 * Null só quando ninguém sabe e não deu para perguntar. Roda fora da tela.
 */
fun Store.lugarDaCidade(cidade: String, uf: String): LugarDaCidade? {
    lugarSemInternet(cidade, uf)?.let { return it }
    val doApp = lugarNoApp(cidade, uf)
    return try {
        val novo = buscarPrefeitura(cidade, uf).let { it.copy(centro = doApp?.centro ?: it.centro) }
        salvarTexto("prefeituras", guardadas().put("$cidade/$uf", lugarEmJson(novo, System.currentTimeMillis())).toString())
        novo
    } catch (e: Exception) {
        guardadas().optJSONObject("$cidade/$uf")?.let { lugarDoJson(it) } ?: doApp
    }
}

/** Tão longe do centro que nem precisa saber em que rua fica a prefeitura. */
private const val OUTRA_CIDADE_KM = 20.0

/** O lugar para conferir uma prova na hora, sem internet; null se for preciso perguntar. */
internal fun lugarNaHora(guardado: LugarDaCidade?, doApp: LugarDaCidade?, p: Ponto): LugarDaCidade? =
    guardado ?: doApp?.takeIf { l -> l.centro?.let { distanciaKm(it, p) > OUTRA_CIDADE_KM } ?: false }

/**
 * Confere de novo as provas que ainda não têm resultado: as de antes desta versão e as tiradas sem internet.
 * Usa o GPS que ficou guardado em cada uma. Roda fora da tela.
 * Sem [perguntar], resolve na hora só o que já dá para saber. Com ele, vai à internet atrás do resto: uma cidade
 * demorada não pode segurar as outras, por isso são duas voltas e cada prova é guardada assim que sai.
 */
fun Store.conferirProvas(perguntar: Boolean): RevisaoDeProvas {
    val viagens = loadViagens().associate { it.inicio to cidadesDaViagem(it.id) }
    val provas = mutableListOf<Prova>(); val sairam = mutableListOf<Prova>(); val tirados = mutableListOf<String>(); val novos = mutableListOf<String>()
    loadDesafios().forEach { d ->
        loadProvas(d.id).values.filter { it.veredito == Veredito.CONFERIR }.forEach { p ->
            val onde = Ponto(p.lat, p.lon)
            val lugar = if (perguntar) lugarDaCidade(p.cidade, d.uf) else lugarNaHora(lugarSemInternet(p.cidade, d.uf), lugarNoApp(p.cidade, d.uf), onde)
            // Para tirar um carimbo é preciso saber em que cidade a pessoa estava
            val detectada = p.detectada ?: if (lugar == null || !perguntar) null else try { Rede.nomeDaCidade(onde) } catch (e: Exception) { null }
            val c = conferirLugar(onde, p.precisaoM, lugar, detectada?.let { mesmaCidade(it, p.cidade, d.uf) }, p.problema)
            if (c.veredito == Veredito.CONFERIR || c.veredito == Veredito.NAO_VALEU && detectada == null) return@forEach
            // A foto pode ter sido refeita ou apagada enquanto a internet respondia
            if (loadProvas(d.id)[p.cidade]?.let { it.quando == p.quando && it.veredito == Veredito.CONFERIR } != true) return@forEach
            val nova = p.copy(veredito = c.veredito, metros = c.metros, peloCentro = c.peloCentro, detectada = detectada)
            saveProva(d.id, nova)
            val antes = loadCarimbos()
            val r = acertarCarimbos(d.uf, listOf(nova), listOf(p), antes, viagens)
            if (r.carimbos != antes) saveCarimbos(r.carimbos)
            // A selfie tirada sem internet só agora ganha o carimbo
            if (nova.veredito.naCidade) carimbar(listOf("${p.cidade}/${d.uf}"), p.quando)
            provas += nova; sairam += r.sairam; tirados += r.carimbosTirados; novos += r.carimbosNovos
        }
    }
    return RevisaoDeProvas(provas, loadCarimbos(), sairam, tirados.distinct(), novos.distinct())
}
