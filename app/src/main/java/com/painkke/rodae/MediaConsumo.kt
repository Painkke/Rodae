package com.painkke.rodae

/*
 * O que o quadro "Seu consumo" mostra: a média entre tanques cheios, uma estimativa enquanto ela não existe,
 * ou o que falta para ela sair. Só regras, sem tela.
 */

/** Uma conta aproximada, de [min] a [max] km/L, feita a partir de um abastecimento parcial. */
class Estimativa(val min: Double, val max: Double, val parcial: Abastecimento)

/**
 * Entre um parcial e um tanque cheio não se sabe quanto tinha no tanque, mas dá para cercar: depois do parcial
 * ele tinha pelo menos o que entrou, e no máximo o tanque inteiro. Se as duas pontas ficam perto uma da outra
 * (até 25%), vale como estimativa. Usa o par mais apertado que terminar no último tanque cheio.
 */
fun estimarConsumo(lista: List<Abastecimento>, tanque: Double): Estimativa? {
    if (tanque <= 0) return null
    val comOdo = lista.filter { it.odometro > 0 && it.litros > 0 }.sortedBy { it.odometro }
    val fim = comOdo.lastOrNull { it.cheio } ?: return null
    return comOdo.filter { !it.cheio && it.odometro < fim.odometro }.mapNotNull { a ->
        val km = fim.odometro - a.odometro
        val entrou = comOdo.filter { it.odometro > a.odometro && it.odometro <= fim.odometro }.sumOf { it.litros }
        val gastouPouco = a.litros.coerceAtMost(tanque) + entrou - tanque
        if (gastouPouco <= 0) null else Estimativa(km / entrou, km / gastouPouco, a)
    }.filter { it.max / it.min <= 1.25 }.minByOrNull { it.max / it.min }
}

/** O último preço do litro que se conhece. */
fun ultimoPreco(lista: List<Abastecimento>): Double? =
    lista.sortedBy { it.data }.lastOrNull { it.preco > 0 || it.valorPago > 0 && it.litros > 0 }?.let { if (it.preco > 0) it.preco else it.valorPago / it.litros }

/** O consumo que o quadro mostra: igual nas duas pontas quando é conta exata. */
class QuadroConsumo(val min: Double, val max: Double, val titulo: String, val explica: String) {
    val exato: Boolean get() = min == max
    /** "55,1 km/L" ou "55 a 60 km/L". */
    val texto: String get() = if (exato) "${fmt(min, 1)} km/L" else fmt(min, 0).let { a -> fmt(max, 0).let { b -> if (a == b) "$a km/L" else "$a a $b km/L" } }
    /** Mais consumo, menos custo: a ponta barata vem primeiro. */
    fun custo(preco: Double): String {
        val a = reais(preco / max); val b = reais(preco / min)
        return if (a == b) a else "$a a ${b.filter { it.isDigit() || it == ',' || it == '.' }}"
    }
    /** Na dúvida, a menor: ninguém fica sem gasolina por causa de uma estimativa. */
    fun autonomia(tanque: Double): Double = min * tanque
}

/** O quadro com o que já foi salvo. Null quando ainda não dá nem para estimar: aí vale [oQueFalta]. */
fun quadroSalvo(lista: List<Abastecimento>, tanque: Double, hoje: Long): QuadroConsumo? {
    val t = trechos(lista).takeLast(3)
    if (t.isNotEmpty()) {
        val media = t.sumOf { it.km } / t.sumOf { it.litros }
        return QuadroConsumo(media, media, "Sua média", if (t.size == 1) "No último tanque: ${fmt(t[0].km, 0)} km com ${fmt(t[0].litros, 2)} L." else "Nos últimos ${t.size} tanques. No mais recente deu ${fmt(t.last().consumo, 1)} km/L.")
    }
    val e = estimarConsumo(lista, tanque) ?: return null
    return QuadroConsumo(e.min, e.max, "Estimativa", "Em ${diaPassado(diaDe(e.parcial.data), hoje)} entraram ${fmt(e.parcial.litros, 2)} L num tanque de ${fmt(tanque, 1)} L. No próximo tanque cheio sai a média exata.")
}

/** O que falta para a média aparecer. */
fun oQueFalta(lista: List<Abastecimento>, hoje: Long): String {
    val c = ultimoCheio(lista) ?: return "A média sai entre dois tanques cheios. Quando encher o tanque, salve aqui com \"Completei o tanque\" marcado."
    return "Tanque cheio em ${diaPassado(diaDe(c.data), hoje)}, com ${fmtInt(c.odometro.toInt())} km. No próximo tanque cheio aparece a sua média. Os parciais no meio entram na conta."
}

/** A conta do abastecimento que está sendo preenchido, antes de salvar. */
fun quadroDoNovo(lista: List<Abastecimento>, novo: Abastecimento, tanque: Double): QuadroConsumo? {
    if (!novo.cheio) return null
    val tudo = lista + novo
    trechos(tudo).lastOrNull { it.fimData == novo.data }?.let { t ->
        return QuadroConsumo(t.consumo, t.consumo, "Neste tanque", "${fmt(t.km, 0)} km com ${fmt(t.litros, 2)} L.")
    }
    if (ultimoCheio(lista) != null) return null
    return estimarConsumo(tudo, tanque)?.let { QuadroConsumo(it.min, it.max, "Estimativa", "É o seu primeiro tanque cheio. No próximo sai a média exata.") }
}
