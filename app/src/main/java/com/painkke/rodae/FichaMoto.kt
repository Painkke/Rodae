package com.painkke.rodae

import org.json.JSONArray
import org.json.JSONObject

/*
 * A ficha da moto: o que o cadastro preenche sozinho e de onde cada dado veio. Aqui só tem regra e leitura,
 * sem tela nem internet, para dar para testar.
 */

/** As linhas da ficha que a pessoa pode corrigir. */
enum class CampoFicha(val nome: String, val comArtigo: String) {
    TANQUE("Tanque", "o tanque"),
    CONSUMO("Consumo", "o consumo"),
    TRANSMISSAO("Transmissão", "a transmissão"),
    EMBREAGEM("Embreagem", "a embreagem"),
    FREIOS("Freios", "os freios"),
    MOTOR("Motor", "o motor"),
}

/** De onde a ficha veio: muda o que o app promete sobre ela. */
enum class OrigemFicha(val selo: String) {
    /** Da lista do app, conferida modelo por modelo. */
    LISTA("Preenchido"),
    /** Achada agora, com as páginas de onde saiu. */
    INTERNET("Achei na internet"),
    /** A IA respondeu com o que ela sabe, sem abrir página nenhuma. */
    IA("Sugestão da IA"),
    /** A pessoa abriu a página, e o app leu. */
    PAGINA("Lido da página"),
    FOTO("Lido da foto"),
    MAO("Preencha a sua"),
    SALVA("Sua moto"),
}

data class FichaMoto(
    val nome: String,
    val tipo: TipoMoto,
    val perfil: PerfilMoto,
    val tanque: Double? = null,
    /** O consumo que o app usa nas contas até ter os abastecimentos da pessoa. */
    val consumo: Double? = null,
    /** O número dos testes (da fábrica, de laboratório ou de revista), quando [consumo] saiu dele com desconto. */
    val consumoNoTeste: Double? = null,
    val detalhe: String = "",
    val origem: OrigemFicha = OrigemFicha.MAO,
    /** O que não foi achado e entrou com o mais comum no tipo de moto. */
    val palpites: Set<CampoFicha> = emptySet(),
    /** Título e endereço das páginas. */
    val fontes: List<Pair<String, String>> = emptyList(),
    /** O que ninguém disse ainda: aparece como "toque para dizer" e segura o Salvar. */
    val abertos: Set<CampoFicha> = emptySet(),
) {
    /** O ano escolhido na tabela ("modelo 2008"). Na lista do app são vários anos: fica nulo. */
    val anoDoModelo: Int? get() = Regex("^modelo (\\d{4})$").find(detalhe)?.groupValues?.get(1)?.toInt()

    fun corrigida(campo: CampoFicha, nova: FichaMoto): FichaMoto = nova.copy(palpites = palpites - campo, abertos = abertos - campo)

    /** "Não sei": entra o mais comum nesse tipo de moto, e a ficha diz que é palpite. */
    fun naoSei(campos: Set<CampoFicha>): FichaMoto {
        val quais = campos - CampoFicha.TANQUE
        val comum = perfilPadrao(tipo.id)
        return copy(
            consumo = if (CampoFicha.CONSUMO in quais) consumoComum(tipo) else consumo, consumoNoTeste = if (CampoFicha.CONSUMO in quais) null else consumoNoTeste,
            perfil = PerfilMoto(
                if (CampoFicha.TRANSMISSAO in quais) comum.transmissao else perfil.transmissao,
                if (CampoFicha.FREIOS in quais) comum.discoFrente else perfil.discoFrente, if (CampoFicha.FREIOS in quais) comum.discoTras else perfil.discoTras,
                if (CampoFicha.MOTOR in quais) comum.radiador else perfil.radiador, if (CampoFicha.EMBREAGEM in quais) comum.manete else perfil.manete,
            ),
            palpites = palpites + quais, abertos = abertos - quais,
        )
    }

    /** Outro tipo de moto: os palpites acompanham; o que a pessoa ou a ficha disse fica. */
    fun comTipo(t: TipoMoto): FichaMoto = copy(tipo = t).naoSei(palpites)
}

/** Na rua a moto faz menos do que nos testes. A conta do tanque tem que errar para o lado seguro. */
const val DESCONTO_DO_TESTE = 0.85

/** Consumo comum em cada tipo de moto, para quando ninguém informa o da moto. */
fun consumoComum(t: TipoMoto): Double = when (t) {
    TipoMoto.STREET -> 35.0
    TipoMoto.SCOOTER -> 38.0
    TipoMoto.TRAIL -> 32.0
    TipoMoto.BIGTRAIL, TipoMoto.CUSTOM -> 20.0
    TipoMoto.ESPORTIVA -> 22.0
}

fun textoDosFreios(p: PerfilMoto): String = when {
    p.discoFrente && p.discoTras -> "disco nas duas rodas"
    p.discoFrente -> "disco na frente, tambor atrás"
    p.discoTras -> "tambor na frente, disco atrás"
    else -> "tambor nas duas rodas"
}

/** "4,2 L", "17 L". */
fun textoNumero(n: Double): String = if (n == Math.floor(n)) fmt(n, 0) else fmt(n, 1)

/** O que ainda falta para salvar, em palavras. Nulo: pode salvar. */
fun faltaNaFicha(f: FichaMoto, km: Int?): String? {
    val campos = CampoFicha.values().filter { it in f.abertos || it == CampoFicha.TANQUE && f.tanque == null }.map { it.comArtigo }
    val falta = listOfNotNull("o nome da moto".takeIf { f.nome.isBlank() }) + campos + listOfNotNull("o km do painel".takeIf { km == null || km <= 0 })
    return if (falta.isEmpty()) null else "Falta dizer ${emLista(falta)}."
}

// ---------- A lista que vem no app ----------

/** Uma moto da lista. */
data class MotoDaLista(val marca: String, val modelo: String, val de: Int, val ate: Int, val apelidos: String, val ficha: FichaMoto) {
    val nome: String get() = "$marca $modelo"
}

fun textoDosAnos(de: Int, ate: Int): String = when {
    de > 0 && ate == de -> "modelo $de"
    de > 0 && ate > 0 -> "$de a $ate"
    de > 0 -> "$de em diante"
    ate > 0 -> "até $ate"
    else -> ""
}

class ListaDeMotos(val versao: Int, val motos: List<MotoDaLista>) {
    companion object {
        /** Lê a lista. Uma moto com erro fica de fora e não derruba as outras. */
        fun ler(texto: String): ListaDeMotos {
            val o = JSONObject(texto)
            val a = o.getJSONArray("motos")
            return ListaDeMotos(o.optInt("versao"), (0 until a.length()).mapNotNull { i -> try { umaMoto(a.getJSONObject(i)) } catch (e: Exception) { null } })
        }

        private fun umaMoto(o: JSONObject): MotoDaLista {
            val tipo = TipoMoto.values().first { it.id == o.getString("tipo") }
            val perfil = PerfilMoto(
                Transmissao.values().first { it.id == o.getString("transmissao") },
                o.getBoolean("discoFrente"), o.getBoolean("discoTras"), o.getBoolean("radiador"), o.getBoolean("manete"),
            )
            val consumo = o.numeroOuNulo("consumo")
            val teste = consumo.takeIf { o.optBoolean("deTeste") }
            val de = o.optInt("de")
            val ate = o.optInt("ate")
            val marca = o.getString("marca")
            val modelo = o.getString("modelo")
            val ficha = FichaMoto(
                "$marca $modelo", tipo, perfil, o.getDouble("tanque"),
                teste?.let { Math.round(it * DESCONTO_DO_TESTE).toDouble() } ?: consumo ?: consumoComum(tipo), teste,
                textoDosAnos(de, ate), OrigemFicha.LISTA, if (consumo == null) setOf(CampoFicha.CONSUMO) else emptySet(),
                listOf("Ficha do modelo" to o.optString("fonte")).filter { it.second.startsWith("https://") },
            )
            return MotoDaLista(marca, modelo, de, ate, o.optString("apelidos"), ficha)
        }
    }
}

private fun JSONObject.numeroOuNulo(campo: String): Double? = if (!has(campo) || isNull(campo)) null else optDouble(campo).takeIf { !it.isNaN() && it > 0 }

// ---------- Procurar pelo que a pessoa escreveu ----------

/** Sem acento, minúsculo e com as letras separadas dos números: "CG160" e "cg 160" ficam iguais. */
fun pedacos(texto: String): List<String> =
    semAcento(texto).lowercase().replace(Regex("(?<=[a-z])(?=[0-9])|(?<=[0-9])(?=[a-z])"), " ").split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

/**
 * Quanto [nome] combina com o que foi escrito: 0 não combina; maior é melhor. Todo pedaço escrito tem que
 * estar no nome. Começo de palavra vale mais que meio de palavra, e nome curto ganha do comprido.
 */
fun combina(nome: String, escrito: List<String>): Int {
    if (escrito.isEmpty()) return 0
    val palavras = pedacos(nome)
    val junto = palavras.joinToString("")
    var pontos = 0
    escrito.forEach { t ->
        pontos += when {
            t in palavras -> 30
            palavras.any { it.startsWith(t) } -> 20
            t.length > 1 && t in junto -> 8
            else -> return 0
        }
    }
    return pontos * 10 - palavras.size
}

/** As que combinam, a melhor primeiro. No empate, a que ainda é vendida vem antes da que saiu de linha. */
fun procurarNaLista(lista: ListaDeMotos, texto: String, max: Int = 6): List<MotoDaLista> {
    val t = pedacos(texto)
    return lista.motos.map { it to combina("${it.nome} ${it.apelidos}", t) }.filter { it.second > 0 }
        .sortedWith(compareByDescending<Pair<MotoDaLista, Int>> { (it.second + 9) / 10 }.thenBy { it.first.ate > 0 }.thenByDescending { it.second }).take(max).map { it.first }
}

/** Tira da internet o que a lista do app já mostra com o mesmo nome. */
fun semRepetir(daInternet: List<ModeloFipe>, daLista: List<MotoDaLista>): List<ModeloFipe> {
    val ja = daLista.map { pedacos(it.nome) }.toSet()
    return daInternet.filter { pedacos(it.nome) !in ja }
}

// ---------- Tabela FIPE: nomes e anos de quase toda moto vendida no Brasil ----------

data class ItemFipe(val codigo: String, val nome: String)

/** Um modelo achado na tabela, com a marca. */
data class ModeloFipe(val marca: ItemFipe, val modelo: ItemFipe) {
    val nome: String get() = "${nomeBonito(marca.nome)} ${nomeBonito(modelo.nome)}"
}

/** As marcas que o app olha quando a pessoa não escreve a marca, da mais vendida para a menos. */
val MARCAS_COMUNS = listOf(
    "HONDA", "YAMAHA", "SHINERAY", "ROYAL ENFIELD", "BAJAJ", "SUZUKI", "KAWASAKI", "BMW", "DAFRA", "HAOJUE", "TRIUMPH", "AVELLOZ",
    "KTM", "HARLEY-DAVIDSON", "DUCATI", "KASINSKI", "TRAXX", "ZONTES",
)

/** Lê a resposta da tabela, do jeito novo (code, name) ou do antigo (codigo, nome, e os modelos dentro de "modelos"). */
fun lerFipe(texto: String): List<ItemFipe> {
    val t = texto.trim()
    val a = if (t.startsWith("[")) JSONArray(t) else JSONObject(t).getJSONArray("modelos")
    return (0 until a.length()).map { a.getJSONObject(it) }.map { o ->
        fun campo(novo: String, antigo: String) = if (o.has(novo)) o.get(novo).toString() else o.get(antigo).toString()
        ItemFipe(campo("code", "codigo"), campo("name", "nome").trim())
    }
}

/** Os anos da tabela, do mais novo para o mais antigo. O "32000" dela quer dizer zero-quilômetro. */
fun anosDaFipe(itens: List<ItemFipe>): List<Int> = itens.mapNotNull { it.nome.take(5).trim().toIntOrNull() ?: it.codigo.substringBefore("-").toIntOrNull() }.filter { it in 1950..2100 }.distinct().sortedDescending()

/** "ROYAL ENFIELD" vira "Royal Enfield"; siglas curtas e nomes com número ficam como estão. */
fun nomeBonito(nome: String): String = nome.split(" ").joinToString(" ") { p ->
    if (p.length > 4 && p.all { it.isLetter() || it == '-' } && p == p.uppercase()) p.lowercase().split("-").joinToString("-") { it.replaceFirstChar(Char::uppercase) } else p
}

/** As marcas em que vale procurar: as que a pessoa escreveu ou, sem marca, as comuns. */
fun marcasParaProcurar(marcas: List<ItemFipe>, texto: String): List<ItemFipe> {
    val t = pedacos(texto)
    val escritas = marcas.filter { m -> pedacos(m.nome).let { p -> p.any { it.length > 2 && it in t } } }
    return escritas.ifEmpty { MARCAS_COMUNS.mapNotNull { n -> marcas.firstOrNull { it.nome.equals(n, ignoreCase = true) } } }
}

private val PISTAS = listOf(
    TipoMoto.SCOOTER to "biz pcx nmax aerox elite lead fluo neo burgman adv sh citycom maxsym cruisym jet lindy scooter vespa",
    TipoMoto.TRAIL to "bros nxr xre sahara lander crosser xtz tornado xr crf klx dr trail falcon xlr xlx",
    TipoMoto.BIGTRAIL to "gs himalayan tiger africa twin transalp versys strom tenere tracer multistrada nc adventure",
    TipoMoto.ESPORTIVA to "cbr ninja yzf r1 r3 r6 r15 gsx panigale rr zx",
    TipoMoto.CUSTOM to "shadow boulevard vulcan harley davidson meteor intruder mirage drag star custom sportster rebel",
)

/** Que tipo de moto é, pelo nome. Na dúvida, street. */
fun tipoPeloNome(nome: String): TipoMoto {
    val inteiras = semAcento(nome).lowercase().split(Regex("[^a-z0-9]+")).toSet() + pedacos(nome)
    return PISTAS.firstOrNull { (_, l) -> l.split(" ").any { it in inteiras } }?.first ?: TipoMoto.STREET
}

/** Uma ficha por preencher: nada foi dito ainda. */
fun fichaEmBranco(nome: String, tipo: TipoMoto = tipoPeloNome(nome), detalhe: String = ""): FichaMoto =
    FichaMoto(nome, tipo, perfilPadrao(tipo.id), detalhe = detalhe, origem = OrigemFicha.MAO, abertos = CampoFicha.values().toSet())

// ---------- A ficha pela IA ----------

fun perguntaDaFicha(nome: String, ano: Int?): String =
    "Preciso da ficha técnica da moto $nome${if (ano != null) ", ano-modelo $ano" else ""}, versão vendida no Brasil. " +
        "Responda apenas com JSON neste formato: {\"tipo\": \"street|scooter|trail|bigtrail|esportiva|custom\", \"tanque_litros\": 12.0, " +
        "\"consumo_km_l\": 35.0, \"transmissao\": \"corrente|correia|carda\", \"embreagem\": \"manual|automatica\", " +
        "\"freio_dianteiro\": \"disco|tambor\", \"freio_traseiro\": \"disco|tambor\", \"refrigeracao\": \"ar|liquida\"}. " +
        "Embreagem automatica é a que não tem manete, como em scooter e em moto semiautomática. Refrigeração a óleo conta como ar. " +
        "O consumo é a média real com gasolina. Use null no que não tiver certeza: não invente."

/** O JSON que está no meio da resposta. */
fun tirarJson(texto: String): JSONObject? = try {
    val a = texto.indexOf('{')
    val b = texto.lastIndexOf('}')
    if (a < 0 || b <= a) null else JSONObject(texto.substring(a, b + 1))
} catch (e: Exception) {
    null
}

/**
 * Transforma a resposta da IA numa ficha. O que vier vazio, estranho ou fora do possível entra com o mais
 * comum no tipo e fica marcado como palpite. Nulo: não veio nada que preste.
 */
fun fichaDaIa(o: JSONObject, nome: String, ano: Int?, origem: OrigemFicha, fontes: List<Pair<String, String>> = emptyList()): FichaMoto? {
    fun palavra(campo: String) = if (!o.has(campo) || o.isNull(campo)) "" else semAcento(o.get(campo).toString()).lowercase().trim()
    fun numero(campo: String, de: Double, ate: Double) = palavra(campo).replace(",", ".").toDoubleOrNull()?.takeIf { it in de..ate }
    val tanque = numero("tanque_litros", 2.0, 40.0)
    val consumo = numero("consumo_km_l", 8.0, 80.0)
    val palpites = mutableSetOf<CampoFicha>()
    fun <T> achar(campo: CampoFicha, valor: T?, comum: T): T = valor ?: comum.also { palpites += campo }
    val tipo = TipoMoto.values().firstOrNull { it.id == palavra("tipo") } ?: tipoPeloNome(nome)
    val comum = perfilPadrao(tipo.id)
    fun disco(campo: String) = when (palavra(campo)) { "disco" -> true; "tambor" -> false; else -> null }
    val frente = disco("freio_dianteiro")
    val tras = disco("freio_traseiro")
    val perfil = PerfilMoto(
        achar(CampoFicha.TRANSMISSAO, Transmissao.values().firstOrNull { it.id == palavra("transmissao") }, comum.transmissao),
        achar(CampoFicha.FREIOS, frente, comum.discoFrente), achar(CampoFicha.FREIOS, tras, comum.discoTras),
        achar(CampoFicha.MOTOR, when (palavra("refrigeracao")) { "ar", "oleo" -> false; "liquida", "agua" -> true; else -> null }, comum.radiador),
        achar(CampoFicha.EMBREAGEM, when (palavra("embreagem")) { "manual" -> true; "automatica" -> false; else -> null }, comum.manete),
    )
    if (tanque == null && palpites.size >= 3) return null
    return FichaMoto(nome, tipo, perfil, tanque, achar(CampoFicha.CONSUMO, consumo, consumoComum(tipo)), null, if (ano != null) "modelo $ano" else "", origem, palpites, fontes)
}
