package com.painkke.rodae

/*
 * O km do painel e o caminho de cada peça: quanto ela já rodou desde o último serviço e quanto falta.
 * O km é um só para a moto inteira, então uma leitura nova anda a conta de todas as peças de uma vez.
 * Só regras, sem tela: dá para testar no computador.
 */

/** Uma leitura do hodômetro: o dia e o km. */
typealias LeituraKm = Pair<Long, Int>

/**
 * A leitura de antes da de agora, para mostrar o que rodou desde então. Vale a mais nova de um dia que já
 * passou, com menos km do que hoje. Null quando ainda não tem duas leituras.
 */
fun leituraAnterior(leituras: List<LeituraKm>, km: Int, hoje: Long): LeituraKm? =
    leituras.filter { it.first < hoje && it.second in 1 until km }.maxByOrNull { it.first }

/** Junta a leitura de hoje. O hodômetro só anda para a frente: um registro maior do que o novo era engano, e sai. */
fun comLeitura(leituras: List<LeituraKm>, km: Int, dia: Long): List<LeituraKm> =
    leituras.filter { it.first != dia && it.second <= km } + (dia to km)

/**
 * O caminho de uma peça, do último serviço (0) até o próximo (1). [antes] já tinha rodado na leitura passada,
 * [novo] é o que rodou desde ela. [rodou] e [falta] são em km, e ficam null quando é o tempo que manda.
 */
class Andamento(val antes: Float, val novo: Float, val rodou: Int?, val falta: Int?, val curto: String)

fun ItemRevisao.andamento(km: Int, hoje: Long, kmAntes: Int?): Andamento {
    val curto = when {
        saber == Saber.FALTA -> "contar"
        saber == Saber.NAO_LEMBRA -> "conferir"
        else -> situacao(km, hoje).removeSuffix(" do prazo")
    }
    if (saber == Saber.FALTA) return Andamento(0f, 0f, null, null, curto)
    if (saber == Saber.NAO_LEMBRA || intervalo <= 0 || mandaOTempo(km, hoje)) return Andamento(1f - vida(km, hoje), 0f, null, null, curto)
    val inicio = minOf(ultima, km)
    val meio = (kmAntes ?: km).coerceIn(inicio, km)
    val antes = ((meio - inicio).toFloat() / intervalo).coerceIn(0f, 1f)
    val novo = ((km - meio).toFloat() / intervalo).coerceIn(0f, 1f - antes)
    return Andamento(antes, novo, km - inicio, faltaKm(km), curto)
}

/** "faltam 400 km", "falta 1 km", "chegou a hora", "passou 52 km". */
fun textoDaFalta(falta: Int): String = when {
    falta == 0 -> "chegou a hora"
    falta < 0 -> "passou ${fmtInt(-falta)} km"
    falta == 1 -> "falta 1 km"
    else -> "faltam ${fmtInt(falta)} km"
}

/** "rodou 600 de 1.000 km desde a última troca". */
fun ItemRevisao.fraseDoCaminho(a: Andamento): String? {
    val rodou = a.rodou ?: return null
    val desde = if (ultima == 0) "0 km" else "a ${servico.ultima.replaceFirstChar(Char::lowercase)}"
    return "rodou ${if (saber == Saber.QUASE) "uns " else ""}${fmtInt(rodou)} de ${fmtInt(intervalo)} km desde $desde"
}

/** Uma parada no caminho da peça, com o km do painel nela. */
class PontoDoCaminho(val tipo: Tipo, val km: Int, val dia: Long?, val completou: Boolean = false) {
    /** NIVEL é uma olhada no óleo que já foi; OLHAR é a próxima. */
    enum class Tipo { SERVICO, LEITURA, NIVEL, AGORA, OLHAR, PROXIMO }
}

/**
 * Do último serviço até o próximo: o serviço, até duas leituras no meio, a de agora e o km do próximo. Quando o
 * prazo já passou, ele aparece antes da leitura de agora. Vazio se a peça não conta por km ou se falta saber dela.
 */
fun ItemRevisao.caminho(leituras: List<LeituraKm>, ag: Agenda): List<PontoDoCaminho> {
    if (intervalo <= 0 || saber == Saber.FALTA || saber == Saber.NAO_LEMBRA) return emptyList()
    val prazo = ultima + intervalo
    if (temNivel) return caminhoDoOleo(leituras, ag)
    val meio = leituras.filter { it.second in ultima + 1 until ag.km }.sortedBy { it.second }.takeLast(2).map { PontoDoCaminho(PontoDoCaminho.Tipo.LEITURA, it.second, it.first) }
    val agora = leituras.filter { it.second == ag.km }.maxOfOrNull { it.first }
    val fim = PontoDoCaminho(PontoDoCaminho.Tipo.PROXIMO, prazo, if (prazo > ag.km) ag.diaDoKm(prazo) else null)
    val feito = PontoDoCaminho(PontoDoCaminho.Tipo.SERVICO, ultima, if (ultimaData > 0) diaDe(ultimaData) else null)
    // Acabou de fazer o serviço: a leitura de agora é a mesma dele
    val andou = meio + if (ag.km > ultima) listOf(PontoDoCaminho(PontoDoCaminho.Tipo.AGORA, ag.km, agora)) else emptyList()
    return listOf(feito) + (andou + fim).sortedWith(compareBy({ it.km }, { it.tipo.ordinal }))
}

/** O caminho do óleo com dois prazos: a troca, as olhadas no nível, onde a moto está, a próxima olhada e o limite. */
private fun ItemRevisao.caminhoDoOleo(leituras: List<LeituraKm>, ag: Agenda): List<PontoDoCaminho> {
    val prazo = ultima + intervalo
    val feito = PontoDoCaminho(PontoDoCaminho.Tipo.SERVICO, ultima, if (ultimaData > 0) diaDe(ultimaData) else null)
    val vistas = olhadas.takeLast(4).map { PontoDoCaminho(PontoDoCaminho.Tipo.NIVEL, it.km, diaDe(it.data), it.completou) }
    val agora = if (ag.km > ultima && vistas.none { it.km == ag.km }) PontoDoCaminho(PontoDoCaminho.Tipo.AGORA, ag.km, leituras.filter { it.second == ag.km }.maxOfOrNull { it.first }) else null
    val olhar = proximaOlhada()?.takeIf { it > ag.km }?.let { PontoDoCaminho(PontoDoCaminho.Tipo.OLHAR, it, ag.diaDoKm(it)) }
    val fim = PontoDoCaminho(PontoDoCaminho.Tipo.PROXIMO, prazo, if (prazo > ag.km) ag.diaDoKm(prazo) else null)
    return listOf(feito) + (vistas + listOfNotNull(agora, olhar, fim)).sortedWith(compareBy({ it.km }, { it.tipo.ordinal }))
}

/** O número lido parece errado? Compara com o último km que o app conhece. */
fun avisoDoKm(novo: Int, ultimo: Int): String? = when {
    ultimo <= 0 -> null
    novo < ultimo -> "É menos do que os ${fmtInt(ultimo)} km que você já tinha. Confira o número."
    novo - ultimo > 3000 -> "São ${fmtInt(novo - ultimo)} km a mais do que da última vez. Confira o número."
    else -> null
}
