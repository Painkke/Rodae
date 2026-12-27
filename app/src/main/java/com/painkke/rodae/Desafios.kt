package com.painkke.rodae

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.core.content.res.ResourcesCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Desafios: passar por uma lista de cidades e provar cada uma com uma selfie com a moto
 * em frente à prefeitura. A foto leva data, hora e GPS gravados nela, e no fim sai um dossiê em PDF
 * para quem homologa conferir. O app junta as provas; quem homologa é o grupo.
 */
data class Desafio(val id: String, val nome: String, val uf: String, val cidades: List<String>, val criado: Long)

/** A prova de uma cidade. [detectada] = a cidade que o GPS deu na hora da foto. Se vale ou não, está em Prefeituras.kt. */
data class Prova(
    val cidade: String,
    val arquivo: String,
    val quando: Long,
    val lat: Double,
    val lon: Double,
    val detectada: String?,
    val precisaoM: Int,
    val veredito: Veredito = Veredito.CONFERIR,
    /** Até a prefeitura, ou até o centro ([peloCentro]) quando ela não está no mapa. */
    val metros: Int? = null,
    val peloCentro: Boolean = false,
    /** O que a pessoa encontrou lá: em reforma, mudou de endereço... */
    val problema: Problema? = null,
    val explicacao: String = "",
)

val UFS = listOf(
    "AC", "AL", "AP", "AM", "BA", "CE", "DF", "ES", "GO", "MA", "MT", "MS", "MG", "PA",
    "PB", "PR", "PE", "PI", "RJ", "RN", "RS", "RO", "RR", "SC", "SP", "SE", "TO",
)

fun desafioAmapa() = Desafio("amapa16", "Desafio Amapá 16", "AP", MUNICIPIOS_AP, 0L)

// ---------- Guardar ----------

fun Store.loadDesafios(): List<Desafio> {
    val lista = try {
        val arr = JSONArray(prefsTexto("desafios") ?: "[]")
        (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val c = o.getJSONArray("cidades")
            Desafio(o.getString("id"), o.getString("nome"), o.getString("uf"), (0 until c.length()).map { c.getString(it) }, o.optLong("criado"))
        }
    } catch (e: Exception) {
        emptyList()
    }
    // O do Amapá sempre existe.
    return if (lista.none { it.id == "amapa16" }) listOf(desafioAmapa()) + lista else lista
}

fun Store.saveDesafios(lista: List<Desafio>) {
    val arr = JSONArray()
    lista.forEach {
        arr.put(JSONObject().put("id", it.id).put("nome", it.nome).put("uf", it.uf).put("cidades", JSONArray(it.cidades)).put("criado", it.criado))
    }
    salvarTexto("desafios", arr.toString())
}

fun Store.loadProvas(desafioId: String): Map<String, Prova> = try {
    val o = JSONObject(prefsTexto("provas") ?: "{}").optJSONObject(desafioId) ?: JSONObject()
    o.keys().asSequence().associateWith { k ->
        val p = o.getJSONObject(k)
        Prova(
            k, p.getString("arquivo"), p.getLong("quando"), p.getDouble("lat"), p.getDouble("lon"),
            if (p.isNull("detectada")) null else p.optString("detectada"), p.optInt("precisao"),
            // As provas de antes não têm resultado: o app confere de novo ao abrir
            Veredito.values().firstOrNull { it.id == p.optString("veredito") } ?: Veredito.CONFERIR,
            if (p.has("metros")) p.getInt("metros") else null, p.optBoolean("peloCentro"),
            Problema.values().firstOrNull { it.id == p.optString("problema") }, p.optString("explicacao"),
        )
    }
} catch (e: Exception) {
    emptyMap()
}

fun Store.saveProva(desafioId: String, p: Prova) {
    val tudo = try { JSONObject(prefsTexto("provas") ?: "{}") } catch (e: Exception) { JSONObject() }
    val d = tudo.optJSONObject(desafioId) ?: JSONObject()
    d.put(
        p.cidade,
        JSONObject().put("arquivo", p.arquivo).put("quando", p.quando).put("lat", p.lat).put("lon", p.lon)
            .put("detectada", p.detectada ?: JSONObject.NULL).put("precisao", p.precisaoM)
            .put("veredito", p.veredito.id).put("peloCentro", p.peloCentro).put("problema", p.problema?.id ?: "").put("explicacao", p.explicacao).also { o -> p.metros?.let { o.put("metros", it) } },
    )
    tudo.put(desafioId, d)
    salvarTexto("provas", tudo.toString())
}

fun Store.apagarProva(desafioId: String, cidade: String) {
    val tudo = try { JSONObject(prefsTexto("provas") ?: "{}") } catch (e: Exception) { return }
    tudo.optJSONObject(desafioId)?.remove(cidade)
    salvarTexto("provas", tudo.toString())
}

// ---------- Cidades de um estado (IBGE) ----------

/** Lista oficial de municípios de um estado, do IBGE. Roda fora da tela. */
fun municipiosDoEstado(uf: String): List<String> {
    val t = Rede.texto("https://servicodados.ibge.gov.br/api/v1/localidades/estados/$uf/municipios")
    val arr = JSONArray(t)
    return (0 until arr.length()).map { arr.getJSONObject(it).getString("nome") }.sortedBy { semAcento(it) }
}

/** A cidade detectada pelo GPS ("Porto Grande/AP") é a cidade do desafio? */
fun mesmaCidade(detectada: String?, cidade: String, uf: String): Boolean {
    if (detectada == null) return false
    val nome = detectada.substringBefore("/")
    val ufDet = detectada.substringAfter("/", "")
    return semAcento(nome) == semAcento(cidade) && (ufDet.isEmpty() || ufDet.equals(uf, ignoreCase = true))
}

// ---------- Foto de prova ----------

private val FORMATO_HORA = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR"))

/**
 * Guarda a selfie com uma faixa gravada na própria foto: desafio, cidade, data, hora e coordenadas.
 * Devolve o caminho do arquivo salvo.
 */
fun salvarFotoDeProva(context: Context, uri: Uri, d: Desafio, cidade: String, quando: Long, lat: Double, lon: Double, c: LugarConferido, problema: Problema? = null): String? {
    val original = carregarBitmap(context, uri, 1600) ?: return null
    val bmp = original.copy(Bitmap.Config.ARGB_8888, true)
    val tela = Canvas(bmp)
    val faixa = (bmp.height * 0.13f).coerceAtLeast(120f)
    tela.drawRect(0f, bmp.height - faixa, bmp.width.toFloat(), bmp.height.toFloat(), Paint().apply { color = 0xD91B2238.toInt() })
    val fonte = ResourcesCompat.getFont(context, R.font.pixelify_sans) ?: Typeface.MONOSPACE
    val t1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC94A.toInt(); typeface = fonte; textSize = faixa * 0.30f }
    val t2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF4DC.toInt(); textSize = faixa * 0.20f }
    val m = faixa * 0.15f
    tela.drawText("RODAÊ · ${cidade.uppercase()}/${d.uf}", m, bmp.height - faixa + faixa * 0.38f, t1)
    val onde = when (c.veredito) {
        Veredito.PREFEITURA -> c.metros?.let { " · a ${distanciaCurta(it)} da prefeitura" } ?: ""
        Veredito.CIDADE -> " · GPS na cidade"
        else -> ""
    }
    tela.drawText(
        "${FORMATO_HORA.format(Date(quando))} · ${String.format(Locale.US, "%.5f, %.5f", lat, lon)}$onde",
        m, bmp.height - faixa + faixa * 0.66f, t2,
    )
    tela.drawText(d.nome + (problema?.let { " · aviso: ${it.nome.lowercase()}" } ?: ""), m, bmp.height - faixa + faixa * 0.90f, t2)
    val dir = File(File(context.filesDir, "provas"), d.id).apply { mkdirs() }
    val arq = File(dir, semAcento(cidade).replace(Regex("[^a-z0-9]+"), "-") + ".jpg")
    arq.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    return arq.absolutePath
}

// ---------- Dossiê em PDF ----------

/** Quebra um texto em linhas de até [n] letras, sem cortar palavra. */
internal fun String.chunkedPorPalavra(n: Int): List<String> = split(" ").fold(mutableListOf("")) { l, p ->
    if (l.last().isNotEmpty() && l.last().length + 1 + p.length > n) l += p else l[l.size - 1] = "${l.last()} $p".trim()
    l
}

/**
 * Monta o dossiê: capa com o resumo e a lista de cidades, depois uma página por cidade com a foto
 * e os dados. Entram as provas que valem e as com aviso. Devolve o arquivo PDF.
 */
fun gerarDossie(context: Context, d: Desafio, todas: Map<String, Prova>, piloto: String, moto: Moto): File {
    val provas = todas.paraODossie(d)
    val valendo = provas.valendo(d)
    val doc = PdfDocument()
    val fonte = ResourcesCompat.getFont(context, R.font.pixelify_sans) ?: Typeface.MONOSPACE
    val titulo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1B2238.toInt(); typeface = fonte; textSize = 26f }
    val sub = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFC9521A.toInt(); typeface = fonte; textSize = 14f }
    val texto = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1B2238.toInt(); textSize = 11f }
    val cinza = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4A5468.toInt(); textSize = 9f }
    val feitas = d.cidades.filter { it in provas }
    val datas = provas.values.map { it.quando }
    val df = SimpleDateFormat("dd/MM/yyyy", Locale("pt", "BR"))
    var numero = 1

    fun nova(): PdfDocument.Page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, numero++).create())
    fun rodape(c: Canvas) = c.drawText("Dossiê gerado pelo app Rodaê em ${FORMATO_HORA.format(Date())} · página ${numero - 1}", 40f, 820f, cinza)

    // Capa
    var pg = nova()
    var c = pg.canvas
    c.drawRect(0f, 0f, 595f, 90f, Paint().apply { color = 0xFF1B2238.toInt() })
    c.drawText("RODAÊ", 40f, 55f, Paint(titulo).apply { color = 0xFFFFF4DC.toInt(); textSize = 34f })
    c.drawText("dossiê de desafio", 42f, 78f, Paint(sub).apply { color = 0xFFFFC94A.toInt() })
    var y = 130f
    c.drawText(d.nome, 40f, y, titulo); y += 28f
    c.drawText("Piloto: ${piloto.ifBlank { "(não informado)" }}", 40f, y, texto); y += 16f
    c.drawText("Moto: ${moto.modelo}", 40f, y, texto); y += 16f
    c.drawText("Cidades com prova: ${valendo.size} de ${d.cidades.size}", 40f, y, texto); y += 16f
    if (datas.isNotEmpty()) { c.drawText("Período: ${df.format(Date(datas.min()))} a ${df.format(Date(datas.max()))}", 40f, y, texto); y += 16f }
    val naFrente = provas.values.count { it.veredito == Veredito.PREFEITURA }
    c.drawText("GPS na frente da prefeitura: $naFrente de ${valendo.size}", 40f, y, texto); y += 16f
    if (naFrente < valendo.size) { c.drawText("GPS na cidade, com a prefeitura fora do mapa: ${valendo.size - naFrente} (confira pela foto)", 40f, y, texto); y += 16f }
    if (valendo.size < provas.size) { c.drawText("Para você decidir, a prefeitura não estava onde o mapa mostra: ${provas.size - valendo.size}", 40f, y, texto); y += 16f }
    y += 8f
    c.drawText(
        "Cada prova é uma selfie com a moto em frente à prefeitura, tirada pelo app, com data, hora e coordenadas gravadas.",
        40f, y, cinza,
    ); y += 24f
    c.drawText("CIDADES", 40f, y, sub); y += 16f
    d.cidades.forEach { cid ->
        if (y > 790f) { rodape(c); doc.finishPage(pg); pg = nova(); c = pg.canvas; y = 60f }
        val p = provas[cid]
        val linha = if (p != null) (if (p.veredito.vale) "✓" else "?") + " $cid — ${FORMATO_HORA.format(Date(p.quando))}" + if (p.veredito == Veredito.PREFEITURA) (if (p.problema != null) " (na prefeitura, com aviso)" else " (na prefeitura)") else if (p.veredito == Veredito.AVISO) " (com aviso, a decidir)" else " (na cidade)"
        else "○ $cid — falta"
        c.drawText(linha, 48f, y, if (p != null) texto else cinza); y += 14f
    }
    rodape(c)
    doc.finishPage(pg)

    // Uma página por cidade com prova
    feitas.forEach { cid ->
        val p = provas.getValue(cid)
        pg = nova(); c = pg.canvas
        c.drawText(cid.uppercase() + "/" + d.uf, 40f, 60f, titulo)
        c.drawText(FORMATO_HORA.format(Date(p.quando)), 40f, 80f, sub)
        val bmp = BitmapFactory.decodeFile(p.arquivo, BitmapFactory.Options().apply { inSampleSize = 2 })
        var yInfo = 110f
        if (bmp != null) {
            val maxW = 515f; val maxH = 560f
            val esc = minOf(maxW / bmp.width, maxH / bmp.height)
            val w = bmp.width * esc; val h = bmp.height * esc
            val r = RectF(40f + (maxW - w) / 2, 100f, 40f + (maxW - w) / 2 + w, 100f + h)
            c.drawBitmap(bmp, null, r, Paint(Paint.FILTER_BITMAP_FLAG))
            yInfo = r.bottom + 28f
        }
        c.drawText("Coordenadas: ${String.format(Locale.US, "%.5f, %.5f", p.lat, p.lon)} (precisão ~${p.precisaoM} m)", 40f, yInfo, texto); yInfo += 16f
        c.drawText(
            if (p.veredito == Veredito.PREFEITURA) "GPS a ${distanciaCurta(p.metros ?: 0)} da prefeitura, pelo OpenStreetMap" else if (p.problema != null) "GPS na cidade" + (if (p.peloCentro) "" else p.metros?.let { ", a ${distanciaCurta(it)} da prefeitura do mapa" } ?: "") else "GPS na cidade. A prefeitura não está no OpenStreetMap: confira pela foto",
            40f, yInfo, texto,
        ); yInfo += 16f
        // O aviso pode ser comprido: quebra em linhas
        p.aviso()?.let { a -> "Aviso: $a".chunkedPorPalavra(90).forEach { c.drawText(it, 40f, yInfo, texto); yInfo += 15f } }
        c.drawText("Ver no mapa: ${linkMapa(Ponto(p.lat, p.lon))}", 40f, yInfo, texto)
        rodape(c)
        doc.finishPage(pg)
    }

    val dir = File(context.cacheDir, "cards").apply { mkdirs() }
    val arq = File(dir, "dossie-${d.id}.pdf")
    arq.outputStream().use { doc.writeTo(it) }
    doc.close()
    return arq
}
