package com.painkke.rodae

/*
 * O óleo com dois prazos: de tempos em tempos a pessoa olha o nível e completa se precisar, e a troca fica para
 * o limite. Quem prefere trocar direto deixa os dois iguais, e aí nada disto aparece. Só regras, sem tela.
 */

/** Uma olhada no nível do óleo, desde a última troca. */
data class Nivel(val data: Long, val km: Int, val completou: Boolean)

/** Depois de olhar uma vez, o app lembra de novo a cada tantos km, até a troca. */
const val OLHAR_DE_NOVO = 500

/** Completou tantas vezes no mesmo óleo: a moto está gastando ou vazando. */
const val COMPLETOU_DEMAIS = 3

/** Esta peça tem os dois prazos? Só o óleo do motor, quando olhar vem antes de trocar. */
val ItemRevisao.temNivel: Boolean
    get() = id == "oleo" && olhar in 1 until intervalo && (saber == Saber.CERTO || saber == Saber.QUASE)

/** As olhadas deste óleo, da mais antiga para a mais nova. */
val ItemRevisao.olhadas: List<Nivel> get() = niveis.filter { it.km >= ultima }.sortedBy { it.data }

val ItemRevisao.vezesQueCompletou: Int get() = olhadas.count { it.completou }

/** O km da próxima olhada. Null quando ela cairia junto da troca, ou depois. */
fun ItemRevisao.proximaOlhada(): Int? {
    if (!temNivel) return null
    val km = olhadas.maxOfOrNull { it.km }?.let { it + minOf(OLHAR_DE_NOVO, olhar) } ?: (ultima + olhar)
    return km.takeIf { it < ultima + intervalo }
}

fun ItemRevisao.horaDeOlhar(km: Int): Boolean = proximaOlhada()?.let { km >= it } ?: false

/** Anota que olhou o nível. Tocar de novo no mesmo km troca a resposta em vez de contar duas vezes. */
fun ItemRevisao.comNivel(km: Int, completou: Boolean, data: Long): ItemRevisao =
    copy(niveis = olhadas.filter { it.km != km } + Nivel(data, km, completou))

/** "Hora de olhar o nível", "Nível conferido", "Trocar o óleo", "Óleo em dia". */
fun ItemRevisao.tituloDoNivel(km: Int, hoje: Long): String = when (estado(km, hoje)) {
    Estado.AGORA -> servico.fazer
    Estado.OLHAR -> "Hora de olhar o nível"
    Estado.PERTO -> titulo(km, hoje)
    else -> if (olhadas.isEmpty()) "Óleo em dia" else "Nível conferido"
}

/** O que falta para olhar e para trocar, e a última olhada. */
fun ItemRevisao.fraseDoNivel(km: Int, hoje: Long): String {
    val rodou = "Rodou ${if (saber == Saber.QUASE) "uns " else ""}${fmtInt((km - ultima).coerceAtLeast(0))} km com o mesmo óleo."
    val trocar = if (mandaOTempo(km, hoje)) faltaDias(hoje)!!.let { if (it == 1) "Trocar amanhã." else "Trocar em ${tempo(it)}." } else "Trocar em ${fmtInt((ultima + intervalo - km).coerceAtLeast(0))} km."
    return when (estado(km, hoje)) {
        Estado.AGORA -> if (mandaOTempo(km, hoje)) "$rodou O prazo é de ${tempo(dias)}, mesmo rodando pouco." else if (vezesQueCompletou > 0) "$rodou Completar não renova o que já está velho." else rodou
        Estado.OLHAR -> "Moto em pé, no plano, uns 5 minutos depois de desligar. O óleo tem que ficar entre o mínimo e o máximo."
        else -> listOfNotNull(proximaOlhada()?.let { "${if (olhadas.isEmpty()) "Olhar o nível" else "Olhar de novo"} em ${fmtInt(it - km)} km." }, trocar).joinToString(" ")
    }
}

/** "Completou hoje, com 7.700 km." */
fun ItemRevisao.fraseDaOlhada(hoje: Long): String? = olhadas.lastOrNull()?.let {
    val quando = when (val dia = diaDe(it.data)) { hoje -> "hoje"; hoje - 1 -> "ontem"; else -> "em ${diaPassado(dia, hoje)}" }
    "${if (it.completou) "Completou" else "Estava no nível"} $quando, com ${fmtInt(it.km)} km."
}

/** O que fazer agora com esta peça: olhar o nível ou o serviço dela. */
fun ItemRevisao.fazerAgora(km: Int, hoje: Long): String = if (estado(km, hoje) == Estado.OLHAR) "Olhar o nível do óleo" else servico.fazer

/** O prazo por escrito: "a cada 500 km" ou "olhar a cada 1.000 km, trocar com 2.000 km ou 1 ano". */
fun ItemRevisao.prazoPorExtenso(): String =
    if (id == "oleo" && olhar in 1 until intervalo) "olhar a cada ${fmtInt(olhar)} km, trocar com ${textoDoPrazo(intervalo, dias)}" else "a cada ${textoDoPrazo(intervalo, dias)}"

// ---------- Escolher os prazos ----------

/** Os dois prazos na tela de escolher. Olhar nunca passa de trocar: mexer em um empurra o outro. */
data class PrazosDoOleo(val olhar: Int, val trocar: Int) {
    fun comOlhar(km: Int): PrazosDoOleo = limpo(km).let { PrazosDoOleo(it, maxOf(trocar, it)) }
    fun comTrocar(km: Int): PrazosDoOleo = limpo(km).let { PrazosDoOleo(minOf(olhar, it), it) }
    private fun limpo(km: Int) = km.coerceIn(100, 30_000)
}

fun ItemRevisao.prazosDoOleo(): PrazosDoOleo = intervalo.let { t -> (if (t > 0) t else 1000).let { PrazosDoOleo(if (olhar in 1 until it) olhar else it, it) } }

/** O próximo número redondo, de 500 em 500 km. */
fun maisQuinhentos(km: Int): Int = (km / 500 + 1) * 500
fun menosQuinhentos(km: Int): Int = ((km - 1) / 500 * 500).coerceAtLeast(500)

fun niveisEmTexto(l: List<Nivel>): String = l.joinToString(",") { "${it.data}:${it.km}:${if (it.completou) 1 else 0}" }

fun niveisDoTexto(s: String): List<Nivel> = s.split(",").mapNotNull { r ->
    val p = r.split(":")
    if (p.size != 3) null else Nivel(p[0].toLongOrNull() ?: return@mapNotNull null, p[1].toIntOrNull() ?: return@mapNotNull null, p[2] == "1")
}
