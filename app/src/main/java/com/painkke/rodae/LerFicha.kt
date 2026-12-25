package com.painkke.rodae

import kotlin.math.abs

/*
 * Lê a ficha técnica num texto qualquer: o de uma página da internet ou o de uma foto do manual.
 * Cada lugar escreve de um jeito, então a regra é a mesma de uma pessoa: achar o nome do dado ("freio
 * dianteiro") e olhar o que vem logo depois, na mesma linha ou na de baixo. O que não estiver claro fica
 * em branco: é melhor faltar do que inventar.
 */

/** O que foi achado. Nulo: não achei. [linhas] são as linhas do texto que responderam, para marcar na foto. */
data class DadosDaFicha(
    val tanque: Double? = null,
    val consumo: Double? = null,
    val transmissao: Transmissao? = null,
    val manete: Boolean? = null,
    val discoFrente: Boolean? = null,
    val discoTras: Boolean? = null,
    val radiador: Boolean? = null,
    val linhas: Set<Int> = emptySet(),
) {
    val achados: Set<CampoFicha>
        get() = buildSet {
            if (tanque != null) add(CampoFicha.TANQUE)
            if (consumo != null) add(CampoFicha.CONSUMO)
            if (transmissao != null) add(CampoFicha.TRANSMISSAO)
            if (manete != null) add(CampoFicha.EMBREAGEM)
            if (discoFrente != null && discoTras != null) add(CampoFicha.FREIOS)
            if (radiador != null) add(CampoFicha.MOTOR)
        }

    /** Junta com o que já se sabia: o daqui vale, e [antes] completa o que falta. */
    fun mais(antes: DadosDaFicha) = DadosDaFicha(
        tanque ?: antes.tanque, consumo ?: antes.consumo, transmissao ?: antes.transmissao, manete ?: antes.manete,
        discoFrente ?: antes.discoFrente, discoTras ?: antes.discoTras, radiador ?: antes.radiador,
    )
}

private const val NUM = "(\\d{1,2}(?:[.,]\\d{1,2})?)(?![\\d.,]*\\d)"
private val LITROS = Regex("$NUM\\s*(?:l|lts?|litros?)\\b")
private val SO_NUMERO = Regex("^\\W*$NUM\\s*$")
private val DISCO_OU_TAMBOR = Regex("\\b(discos?|tambor(?:es)?)\\b")
private val R_TANQUE = Regex("\\b(?:tanque|reservatorio de combustivel|capacidade de combustivel)\\b")
private val R_FINAL = Regex("\\b(?:transmissao (?:final|secundaria)|relacao final|relacao secundaria|tracao)\\b")
private val R_TRANSMISSAO = Regex("\\b(?:transmissao|cambio)\\b")
private val R_EMBREAGEM = Regex("\\bembreagem\\b")
private val R_CAMBIO = Regex("\\b(?:cambio|transmissao|marchas|velocidades)\\b")
private val R_FRIO = Regex("\\b(?:refrigeracao|arrefecimento|resfriamento|refrigerad[oa]|arrefecid[oa]|resfriad[oa])\\b")
private val SEM_DADO = Regex("\\bn\\s*/\\s*d\\b|nao (?:disponivel|informad|divulgad)")
/** Propaganda e notícia no meio da página: o consumo ali é de um carro. */
private val DE_CARRO = Regex("\\b(?:carros?|suvs?|sedas?|hatch|picapes?|toyota|volkswagen|hyundai|fiat|chevrolet|renault|ford|nissan|jeep|peugeot|citroen|byd|inmetro)\\b")
private val AUTOMATICA = Regex("semi.?automatic|\\bautomatic|centrifug|\\bcvt\\b|\\bdct\\b|sem (?:manete|embreagem)")
private val COM_MANETE = Regex("manual|multi.?disco|discos multiplos|banho de oleo|mono.?disco|hidraulic|acionad|desliz|assistid|a cabo|\\bumid")

/** Uma linha do texto, já sem acento e em minúsculas, com o número dela no original. */
private class LinhaLida(val n: Int, val t: String)

/** O texto logo depois do nome do dado: o resto da linha ou, se o nome estava sozinho, a linha de baixo. */
private class ValorLido(val t: String, val linhas: Set<Int>)

private class Leitor(texto: String) {
    // Texto comprido é parágrafo: fica por último, porque a tabela erra menos
    private val linhas = texto.lines()
        .flatMapIndexed { i, l -> l.split('•', '●').map { LinhaLida(i, semAcento(it).lowercase().replace('\u00a0', ' ').replace(Regex("[ \\t]+"), " ").trim()) } }.filter { it.t.isNotEmpty() }
    private val ordem = linhas.indices.sortedBy { if (linhas[it].t.length <= 110) 0 else 1 }

    fun valores(rotulo: Regex, alcance: Int = 90): Sequence<ValorLido> = sequence {
        for (i in ordem) {
            val l = linhas[i]
            for (m in rotulo.findAll(l.t)) {
                val resto = l.t.substring(m.range.last + 1).take(alcance)
                val sozinho = resto.replace(Regex("\\([^)]*\\)|\\bde combustivel\\b|\\blitros?\\b"), "").none { it.isLetterOrDigit() }
                if (!sozinho) yield(ValorLido(resto, setOf(l.n)))
                else linhas.getOrNull(i + 1)?.takeIf { it.t.length <= 110 }?.let { yield(ValorLido(it.t, setOf(l.n, it.n))) }
            }
        }
    }

    fun tanque(): Pair<Double, Set<Int>>? {
        fun certo(m: MatchResult?) = m?.groupValues?.get(1)?.replace(",", ".")?.toDoubleOrNull()?.takeIf { it in 2.0..40.0 }
        for (v in valores(R_TANQUE)) {
            // "(com 2,5 litros de reserva)" não é o tanque
            val t = v.t.replace(Regex("\\([^)]*reserva[^)]*\\)"), " ").substringBefore("reserva")
            // Outro líquido na mesma linha: "tanque cheio, óleo 1,2 L"
            val antesDoOleo = t.split(Regex("\\boleo\\b"))[0]
            certo(LITROS.find(antesDoOleo))?.let { return it to v.linhas }
            // A unidade pode estar no nome: "Capacidade do tanque (litros)  14,6"
            if (Regex("\\((?:l|lts?|litros?)\\)|\\blitros?\\b").containsMatchIn(antesDoOleo) || v.linhas.size == 2) {
                certo(SO_NUMERO.find(antesDoOleo.replace(Regex("\\((?:l|lts?|litros?)\\)|\\blitros?\\b|\\bde combustivel\\b"), " ").trim(' ', ':', '-', '|')))?.let { return it to v.linhas }
            }
        }
        val contrario = Regex("$NUM\\s*(?:l|litros?)\\s+(?:de (?:capacidade|combustivel|gasolina)\\s+)?(?:no|do)\\s+tanque")
        return ordem.firstNotNullOfOrNull { i -> certo(contrario.find(linhas[i].t))?.let { it to setOf(linhas[i].n) } }
    }

    fun consumo(): Pair<Double, Set<Int>>? {
        val kmL = Regex("(?<![\\d.,])$NUM\\s*(?:km\\s*/\\s*(?:l\\b|litro)|km por litro|quilometros por litro)")
        val por100 = Regex("(?<![\\d.,])$NUM\\s*(?:l|litros)\\s*(?:/|por|a cada)\\s*100\\s*(?:km|quilometros)")
        fun numeros(t: String) = kmL.findAll(t).map { it.groupValues[1].replace(",", ".").toDouble() }.toList()
            .ifEmpty { por100.findAll(t).map { 100 / it.groupValues[1].replace(",", ".").toDouble() }.toList() }.filter { it in 8.0..80.0 }
        fun Double.redondo() = Math.round(this * 10) / 10.0
        // Primeiro onde está escrito "consumo"; a média, se tiver, vale mais que cidade e estrada
        // Na linha de baixo só se o nome estava sozinho e ela já começa pelo valor
        val sozinho = Regex("\\bconsumo\\b[^\\d]{0,40}$")
        val valor = Regex("^\\W*(?:\\d|cidade|estrada|medi[ao]|urban|rodovi|aprox|cerca|ate\\b)")
        val candidatas = ordem.filter { i ->
            val antes = linhas.getOrNull(i - 1)?.t.orEmpty()
            !DE_CARRO.containsMatchIn(linhas[i].t) && ("consumo" in linhas[i].t || sozinho.containsMatchIn(antes) && !SEM_DADO.containsMatchIn(antes) && valor.containsMatchIn(linhas[i].t))
        }
        val perto = candidatas.map { linhas[it] to numeros(linhas[it].t) }.filter { it.second.isNotEmpty() }
        perto.firstOrNull { Regex("\\bmedi[ao]\\b").containsMatchIn(it.first.t) }?.let { (l, n) ->
            val depois = numeros(l.t.substring(Regex("\\bmedi[ao]\\b").find(l.t)!!.range.last + 1))
            return (depois.firstOrNull() ?: n.average()).redondo() to setOf(l.n)
        }
        perto.firstOrNull()?.let { (l, n) ->
            // "Consumo na cidade" numa linha e "Consumo na estrada" na outra: a média das duas
            if (n.size == 1 && Regex("cidade|urban|estrada|rodovi").containsMatchIn(l.t)) {
                val outra = perto.drop(1).firstOrNull { o -> o.second.size == 1 && ("estrada" in o.first.t || "rodovi" in o.first.t) != ("estrada" in l.t || "rodovi" in l.t) }
                if (outra != null) return ((n[0] + outra.second[0]) / 2).redondo() to setOf(l.n, outra.first.n)
            }
            return n.take(2).average().redondo() to setOf(l.n)
        }
        return null // um "faz 14,6 km/l" solto pode ser de outra moto, ou de um carro numa propaganda
    }

    fun transmissao(): Pair<Transmissao, Set<Int>>? {
        // "corrente de comando" e "correia do comando" são de dentro do motor
        fun semComando(t: String) = t.replace(Regex("(?:corrente|correia)(?: dentada)? (?:de|do) comando|comando (?:por|de) (?:corrente|correia)"), " ")
        fun qual(t: String): Transmissao? {
            val limpo = semComando(t)
            val achou = listOf(Transmissao.CARDA to "\\bcardan?\\b", Transmissao.CORRENTE to "\\bcorrente\\b|\\bcoroa\\b", Transmissao.CORREIA to "\\bcorreia\\b|\\bcvt\\b")
                .mapNotNull { (tr, r) -> Regex(r).find(limpo)?.let { tr to it.range.first } }
            return achou.minByOrNull { it.second }?.first
        }
        for (r in listOf(R_FINAL, R_TRANSMISSAO)) valores(r).firstNotNullOfOrNull { v -> qual(v.t)?.let { it to v.linhas } }?.let { return it }
        // Sem o nome do dado: só o que não se confunde com outra coisa
        val solto = Regex("\\b(?:eixo carda|cardan|corrente com retentor|(?:por|via) corrente|correia dentada na)\\b")
        return ordem.firstNotNullOfOrNull { i -> solto.find(semComando(linhas[i].t))?.let { m -> qual(m.value)?.let { it to setOf(linhas[i].n) } } }
    }

    fun manete(): Pair<Boolean, Set<Int>>? {
        fun qual(t: String): Boolean? = if (AUTOMATICA.containsMatchIn(t)) false else if (COM_MANETE.containsMatchIn(t)) true else null
        valores(R_EMBREAGEM).firstNotNullOfOrNull { v -> qual(v.t)?.let { it to v.linhas } }?.let { return it }
        // Pelo câmbio: automático não tem manete; de 5 ou 6 marchas sem ser automático, tem
        valores(R_CAMBIO).firstNotNullOfOrNull { v ->
            when {
                AUTOMATICA.containsMatchIn(v.t) -> false to v.linhas
                Regex("\\b(?:5|6|cinco|seis)\\s*(?:marchas|velocidades)").containsMatchIn(v.t) || Regex("^\\W*manual\\b").containsMatchIn(v.t) -> true to v.linhas
                else -> null
            }
        }?.let { return it }
        return null
    }

    fun radiador(): Pair<Boolean, Set<Int>>? = valores(R_FRIO, 50).firstNotNullOfOrNull { v ->
        val agua = Regex("liquid|\\bagua\\b|radiador").find(v.t)?.range?.first
        val ar = Regex("\\bar\\b|\\boleo\\b").find(v.t)?.range?.first
        when {
            // "ar e líquida" existe (motor misto): tem radiador
            agua != null && (ar == null || agua - ar < 20) -> true to v.linhas
            ar != null -> false to v.linhas
            else -> null
        }
    }

    /** Os dois freios, e as linhas de cada um. */
    fun freios(): Triple<Boolean?, Boolean?, Set<Int>> {
        val frente = Regex("\\b(?:dianteir[oa]s?|diant|frente)\\b")
        val tras = Regex("\\b(?:traseir[oa]s?|tras)\\b")
        fun disco(m: MatchResult) = m.value.startsWith("disco")
        var f: Boolean? = null
        var t: Boolean? = null
        val usadas = mutableSetOf<Int>()
        fun guardar(naFrente: Boolean?, atras: Boolean?, l: Set<Int>) {
            if (f == null && naFrente != null) { f = naFrente; usadas += l }
            if (t == null && atras != null) { t = atras; usadas += l }
        }
        for (i in ordem) {
            if (f != null && t != null) break
            val l = linhas[i]
            for (onde in Regex("\\bfreios?\\b").findAll(l.t)) {
                val resto = l.t.substring(onde.range.first).take(200)
                val pf = frente.find(resto)?.range?.first
                val pt = tras.find(resto)?.range?.first
                val tipos = DISCO_OU_TAMBOR.findAll(resto).toList()
                val abaixo = linhas.drop(i + 1).take(4).filter { it.t.length <= 110 }
                when {
                    // "Freios dianteiro/traseiro: disco / tambor", "disco na dianteira e tambor na traseira"
                    pf != null && pt != null && tipos.isNotEmpty() -> {
                        val (a, b) = minOf(pf, pt) to maxOf(pf, pt)
                        val antes = tipos.filter { it.range.first < a }
                        val meio = tipos.filter { it.range.first in a..b }
                        val depois = tipos.filter { it.range.first > b }
                        val (primeiro, segundo) = when {
                            antes.isNotEmpty() && meio.isNotEmpty() -> disco(antes.last()) to disco(meio.last())
                            antes.isNotEmpty() -> disco(antes.last()) to disco((depois.firstOrNull() ?: antes.last()))
                            meio.isNotEmpty() && depois.isNotEmpty() -> disco(meio.first()) to disco(depois.first())
                            meio.isNotEmpty() -> disco(meio.first()) to null
                            else -> disco(depois.first()) to disco(depois.getOrNull(1) ?: depois.first())
                        }
                        if (pf < pt) guardar(primeiro, segundo, setOf(l.n)) else guardar(segundo, primeiro, setOf(l.n))
                    }
                    // "Freio dianteiro: disco de 276 mm", ou o valor na linha de baixo
                    pf != null && pt == null || pf == null && pt != null -> {
                        val depois = tipos.firstOrNull { it.range.first > (pf ?: pt)!! } ?: tipos.firstOrNull()
                        val m = depois ?: abaixo.firstOrNull()?.takeIf { !frente.containsMatchIn(it.t) && !tras.containsMatchIn(it.t) }?.let { DISCO_OU_TAMBOR.find(it.t) }
                        if (m != null) guardar(disco(m).takeIf { pf != null }, disco(m).takeIf { pt != null }, if (depois != null) setOf(l.n) else setOf(l.n, abaixo.first().n))
                    }
                    // "Freios a disco nas duas rodas"
                    pf == null && tipos.isNotEmpty() && Regex("duas rodas|ambas|nas duas").containsMatchIn(resto) -> disco(tipos.first()).let { guardar(it, it, setOf(l.n)) }
                    // "Freios" sozinho, e embaixo "Dianteiro: disco" e "Traseiro: tambor"
                    tipos.isEmpty() && l.t.length <= 40 -> abaixo.forEachIndexed { k, x ->
                        val aqui = DISCO_OU_TAMBOR.find(x.t) ?: abaixo.getOrNull(k + 1)?.takeIf { !frente.containsMatchIn(it.t) && !tras.containsMatchIn(it.t) }?.let { DISCO_OU_TAMBOR.find(it.t) }
                        val outro = Regex("suspens|pneu|roda\\b").containsMatchIn(x.t)
                        if (aqui != null && !outro) guardar(disco(aqui).takeIf { frente.containsMatchIn(x.t) }, disco(aqui).takeIf { tras.containsMatchIn(x.t) }, setOf(x.n))
                    }
                }
            }
        }
        return Triple(f, t, usadas)
    }
}

/** Lê a ficha no [texto]. */
fun lerFicha(texto: String): DadosDaFicha {
    val l = Leitor(texto)
    val tanque = l.tanque()
    val consumo = l.consumo()
    val transmissao = l.transmissao()
    val manete = l.manete()
    val radiador = l.radiador()
    val (frente, tras, freios) = l.freios()
    return DadosDaFicha(
        tanque?.first, consumo?.first, transmissao?.first, manete?.first, frente, tras, radiador?.first,
        listOfNotNull(tanque?.second, consumo?.second, transmissao?.second, manete?.second, radiador?.second).flatten().toSet() + freios,
    )
}

/**
 * A página fala mesmo da moto escolhida? Olha a primeira palavra e o primeiro número do modelo ("Shadow" e
 * "750"), porque o resto do nome cada site escreve de um jeito.
 */
fun falaDaMoto(texto: String, marca: String, nome: String): Boolean {
    val daMarca = pedacos(marca).toSet()
    val p = pedacos(nome).filter { it !in daMarca }
    val principais = listOfNotNull(p.firstOrNull { it.length > 2 && it.all(Char::isLetter) }, p.firstOrNull { it.length > 1 && it.all(Char::isDigit) }).ifEmpty { p.take(2) }
    val t = pedacos(texto.take(20_000)).toSet()
    return principais.all { it in t }
}

/** Os nomes da tabela vêm com as versões juntas ("SHADOW 750cc/ SHADOW ABS"): para pesquisar, basta a primeira. */
fun nomeParaPesquisar(nome: String): String {
    val primeira = nome.substringBefore("/").trim()
    val vale = primeira.any(Char::isDigit) || nome.none(Char::isDigit)
    return (if (vale) primeira else nome.replace("/", " ")).replace(Regex("(\\d)\\s*cc\\b", RegexOption.IGNORE_CASE), "$1").replace(Regex("\\s+"), " ").trim()
}

/** A marca no começo do nome, se for uma conhecida. */
fun marcaDoNome(nome: String): String = pedacos(nome).let { p -> MARCAS_COMUNS.firstOrNull { m -> pedacos(m).let { p.take(it.size) == it } }.orEmpty() }

/** Onde a pesquisa começa: só a lista de sites (udm=14), em português, que é o que o app sabe ler. Se o primeiro não abrir, vai o outro. */
enum class Buscador(val base: String) { GOOGLE("https://www.google.com/search?udm=14&hl=pt-BR&gl=br&lr=lang_pt&q="), OUTRO("https://duckduckgo.com/?kl=br-pt&q=") }

fun enderecoDaPesquisa(nome: String, ano: Int?, b: Buscador): String =
    b.base + java.net.URLEncoder.encode("ficha técnica ${nomeParaPesquisar(nome)}" + if (ano != null) " $ano" else "", "UTF-8")

private val BUSCADORES = Regex("(^|\\.)(google\\.[a-z.]+|duckduckgo\\.com|bing\\.com|yahoo\\.com|ecosia\\.org|startpage\\.com|search\\.brave\\.com)$")

/** Página de resultados de busca: mistura muitas motos, então o app não lê dado nenhum nela. */
fun ehBuscador(host: String): Boolean = BUSCADORES.containsMatchIn(host.lowercase())

/** Põe na ficha o que foi lido. O consumo lido é de fábrica ou de teste, então entra com o desconto da rua. O que a pessoa já tinha dito continua como estava. */
fun FichaMoto.completar(d: DadosDaFicha, de: OrigemFicha, fontes: List<Pair<String, String>> = emptyList()): FichaMoto {
    val troca = d.achados.filter { it in abertos || it in palpites || origem == OrigemFicha.IA }.toSet()
    fun <T> novo(c: CampoFicha, lido: T?, antes: T): T = if (c in troca && lido != null) lido else antes
    if (troca.isEmpty()) return this
    return copy(
        tanque = novo(CampoFicha.TANQUE, d.tanque, tanque),
        consumo = novo(CampoFicha.CONSUMO, d.consumo?.let { Math.round(it * DESCONTO_DO_TESTE).toDouble() }, consumo),
        consumoNoTeste = novo(CampoFicha.CONSUMO, d.consumo, consumoNoTeste),
        perfil = PerfilMoto(
            novo(CampoFicha.TRANSMISSAO, d.transmissao, perfil.transmissao), novo(CampoFicha.FREIOS, d.discoFrente, perfil.discoFrente), novo(CampoFicha.FREIOS, d.discoTras, perfil.discoTras),
            novo(CampoFicha.MOTOR, d.radiador, perfil.radiador), novo(CampoFicha.EMBREAGEM, d.manete, perfil.manete),
        ),
        abertos = abertos - troca, palpites = palpites - troca,
        // Quem já tinha a ficha da lista ou da internet só completou um pedaço
        origem = if (origem == OrigemFicha.LISTA || origem == OrigemFicha.INTERNET) origem else de, fontes = (fontes + this.fontes).distinctBy { it.second },
    )
}

// ---------- A foto: juntar os pedaços em linhas ----------

/** Um pedaço de texto da foto, com os 4 cantos (x, y) a partir do de cima à esquerda, no sentido do relógio. */
class PedacoDaFoto(val texto: String, val cantos: List<Pair<Float, Float>>) {
    val alto: Float get() = abs(cantos[3].second - cantos[0].second).coerceAtLeast(1f)
    val inclina: Float get() = (cantos[1].second - cantos[0].second) / (cantos[1].first - cantos[0].first).let { if (abs(it) < 1f) 1f else it }
    val x: Float get() = cantos[0].first
    fun meio(inclinacao: Float): Float = cantos.map { it.second - it.first * inclinacao }.average().toFloat()
}

/**
 * O leitor de fotos devolve uma tabela de duas colunas como duas listas soltas. Aqui os pedaços na mesma
 * altura voltam a ser uma linha só, mesmo com a folha um pouco torta.
 */
fun juntarLinhas(pedacos: List<PedacoDaFoto>): List<List<PedacoDaFoto>> {
    if (pedacos.isEmpty()) return emptyList()
    val largos = pedacos.filter { it.cantos[1].first - it.cantos[0].first > it.alto * 3 }.ifEmpty { pedacos }
    val inclinacao = largos.map { it.inclina }.sorted()[largos.size / 2]
    val linhas = mutableListOf<MutableList<PedacoDaFoto>>()
    pedacos.sortedBy { it.meio(inclinacao) }.forEach { p ->
        val ultima = linhas.lastOrNull()
        val cabe = ultima != null && abs(ultima.map { it.meio(inclinacao) }.average() - p.meio(inclinacao)) < minOf(p.alto, ultima.minOf { it.alto }) * 0.55
        if (cabe) ultima!! += p else linhas += mutableListOf(p)
    }
    return linhas.map { l -> l.sortedBy { it.x } }
}

fun textoDasLinhas(linhas: List<List<PedacoDaFoto>>): String = linhas.joinToString("\n") { l -> l.joinToString("  ") { it.texto.replace("\n", " ") } }
