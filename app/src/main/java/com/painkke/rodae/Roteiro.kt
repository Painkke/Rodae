package com.painkke.rodae

import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/*
 * O "cérebro" do planejador: dado o tamanho da rota, onde há terra, postos e cidades,
 * monta a linha do tempo da viagem (abastecidas, pausas, fim de cada dia, chegada) com horários.
 * Só cálculo, sem internet nem Android, para dar para testar.
 */

enum class TipoParada { SAIDA, ABASTECER, GALAO, PAUSA, TERRA, FIM_DIA, INICIO_DIA, CHEGADA }

/** Algo que fica num km da rota (posto, cidade, borracharia…). */
data class NaRota(val km: Double, val nome: String, val ponto: Ponto, val tipo: String = "")

/** Um trecho da rota, do km [de] ao km [ate]. */
data class TrechoKm(val de: Double, val ate: Double) {
    val km: Double get() = ate - de
}

/** Trecho de terra (km) que merece parada na lista e aviso. Menos que isso costuma ser desvio de obra ou acerto do mapa. */
const val TERRA_QUE_CONTA = 3.0

data class ConfigViagem(
    /** Hora da saída (epoch ms). Nos outros dias, sai no mesmo horário. */
    val saida: Long,
    val velAsfalto: Double = 70.0,
    val velTerra: Double = 35.0,
    val pausaCadaMin: Int = 90,
    val pausaMin: Int = 20,
    val paradaPostoMin: Int = 10,
    val maxHorasDia: Double = 8.0,
    /** Quantos km a moto faz com o tanque cheio. */
    val autonomiaKm: Double,
    /** Parte do tanque que fica de reserva de segurança (0,2 = 20%). */
    val reserva: Double = 0.2,
    val consumoKmL: Double,
    val precoLitro: Double? = null,
    val zona: ZoneId = ZoneId.systemDefault(),
) {
    val autonomiaSegura: Double get() = autonomiaKm * (1 - reserva)
}

data class Parada(
    val tipo: TipoParada,
    val km: Double,
    /** Hora de chegada na parada (epoch ms). */
    val hora: Long,
    val nome: String,
    val ponto: Ponto?,
    val dia: Int,
    val detalhe: String = "",
    val litros: Double = 0.0,
    val custo: Double? = null,
    /** Quanto do tanque sobra ao chegar (0 a 1), em abastecidas e na chegada. */
    val tanqueAoChegar: Double? = null,
    val minutosParado: Int = 0,
)

data class Alerta(val titulo: String, val texto: String, val grave: Boolean)

data class DiaViagem(val dia: Int, val kmDe: Double, val kmAte: Double, val horasPilotando: Double, val termina: String)

data class Roteiro(
    val paradas: List<Parada>,
    val dias: List<DiaViagem>,
    val kmTotal: Double,
    val horasPilotando: Double,
    val litros: Double,
    val custo: Double?,
    val kmTerra: Double,
    val abastecidas: Int,
    val alertas: List<Alerta>,
) {
    val chegada: Long get() = paradas.last().hora
}

/** Junta trechos que se encostam ou se cruzam (com folga de [folga] km entre eles). */
fun juntarTrechos(trechos: List<TrechoKm>, folga: Double = 2.0): List<TrechoKm> {
    val ord = trechos.filter { it.ate > it.de }.sortedBy { it.de }
    val out = mutableListOf<TrechoKm>()
    for (t in ord) {
        val ult = out.lastOrNull()
        if (ult != null && t.de <= ult.ate + folga) out[out.lastIndex] = TrechoKm(ult.de, max(ult.ate, t.ate))
        else out += t
    }
    return out
}

/** Horas pilotando do km 0 até [km], com velocidade menor na terra. */
fun horasAte(km: Double, terra: List<TrechoKm>, cfg: ConfigViagem): Double {
    val kmTerra = terra.sumOf { (min(it.ate, km) - it.de).coerceAtLeast(0.0) }
    return (km - kmTerra) / cfg.velAsfalto + kmTerra / cfg.velTerra
}

/** O km em que se completa [horas] pilotando (inverso de horasAte). */
fun kmComHoras(horas: Double, terra: List<TrechoKm>, cfg: ConfigViagem, kmTotal: Double): Double {
    var lo = 0.0
    var hi = kmTotal
    if (horasAte(hi, terra, cfg) <= horas) return kmTotal
    repeat(60) {
        val m = (lo + hi) / 2
        if (horasAte(m, terra, cfg) < horas) lo = m else hi = m
    }
    return (lo + hi) / 2
}

/** Resultado do plano de combustível: onde abastecer e onde faltaria posto. */
data class PlanoTanque(val paradas: List<NaRota>, val semPosto: List<TrechoKm>, val galao: List<TrechoKm>)

/**
 * Escolhe onde abastecer: sempre o posto mais longe que ainda dá para alcançar com a autonomia segura.
 * Quando não há posto ao alcance, marca o trecho; se ele é maior que o tanque cheio, precisa de galão.
 */
fun planoDoTanque(kmTotal: Double, postos: List<NaRota>, cfg: ConfigViagem): PlanoTanque {
    val ord = postos.filter { it.km > 0.5 && it.km < kmTotal - 0.5 }.sortedBy { it.km }
    val paradas = mutableListOf<NaRota>()
    val semPosto = mutableListOf<TrechoKm>()
    val galao = mutableListOf<TrechoKm>()
    var pos = 0.0
    while (pos + cfg.autonomiaSegura < kmTotal) {
        val alcance = ord.filter { it.km > pos + 0.5 && it.km <= pos + cfg.autonomiaSegura }
        if (alcance.isNotEmpty()) {
            val p = alcance.last()
            paradas += p
            pos = p.km
            continue
        }
        val prox = ord.firstOrNull { it.km > pos + cfg.autonomiaSegura }
        val fim = prox?.km ?: kmTotal
        semPosto += TrechoKm(pos, fim)
        if (fim - pos > cfg.autonomiaKm) galao += TrechoKm(pos, fim)
        if (prox == null) break
        paradas += prox
        pos = prox.km
    }
    return PlanoTanque(paradas, semPosto, galao)
}

/**
 * Onde termina cada dia: a maior cidade que dá para alcançar sem passar do limite de horas,
 * desde que o dia tenha pelo menos metade do limite. Sem cidade, termina no limite mesmo.
 */
fun finsDosDias(kmTotal: Double, terra: List<TrechoKm>, cidades: List<NaRota>, cfg: ConfigViagem): List<Pair<Double, NaRota?>> {
    val fins = mutableListOf<Pair<Double, NaRota?>>()
    var ini = 0.0
    var guarda = 0
    while (guarda++ < 30) {
        val hIni = horasAte(ini, terra, cfg)
        val kmLimite = kmComHoras(hIni + cfg.maxHorasDia, terra, cfg, kmTotal)
        if (kmLimite >= kmTotal - 0.01) break
        val kmMinimo = kmComHoras(hIni + cfg.maxHorasDia * 0.5, terra, cfg, kmTotal)
        val candidatas = cidades.filter { it.km in kmMinimo..kmLimite }
        fun peso(c: NaRota) = when (c.tipo) { "city" -> 3; "town" -> 2; else -> 1 }
        // Prefere cidade maior; entre iguais, a mais longe.
        val escolhida = candidatas.maxWithOrNull(compareBy<NaRota>({ peso(it) }, { it.km }))
        val fim = escolhida?.km ?: kmLimite
        fins += fim to escolhida
        ini = fim
    }
    return fins
}

private fun proximoDia(hora: Long, saida: Long, zona: ZoneId): Long {
    val s = Instant.ofEpochMilli(saida).atZone(zona)
    val h = Instant.ofEpochMilli(hora).atZone(zona)
    return h.toLocalDate().plusDays(1).atTime(s.toLocalTime()).atZone(zona).toInstant().toEpochMilli()
}

private fun perto(cidades: List<NaRota>, km: Double, raio: Double): NaRota? =
    cidades.filter { abs(it.km - km) <= raio }.minByOrNull { abs(it.km - km) }

/**
 * Monta a viagem inteira. [pontoNoKm] devolve o lugar no mapa de um km da rota.
 * [borracharias] só serve para avisar trecho longo sem borracharia.
 */
fun montarRoteiro(
    kmTotal: Double,
    terraBruta: List<TrechoKm>,
    postos: List<NaRota>,
    cidades: List<NaRota>,
    borracharias: List<NaRota>,
    cfg: ConfigViagem,
    origemNome: String,
    destinoNome: String,
    pontoNoKm: (Double) -> Ponto?,
): Roteiro {
    val terra = juntarTrechos(terraBruta.map { TrechoKm(it.de.coerceAtLeast(0.0), it.ate.coerceAtMost(kmTotal)) })
    val tanque = planoDoTanque(kmTotal, postos, cfg)
    val fins = finsDosDias(kmTotal, terra, cidades, cfg)

    // Eventos em ordem de km. Ordem no mesmo km: abastecer antes de terminar o dia.
    data class Ev(val km: Double, val ordem: Int, val tipo: TipoParada, val posto: NaRota? = null, val cidade: NaRota? = null, val terra: TrechoKm? = null)
    val eventos = mutableListOf<Ev>()
    tanque.paradas.forEach { eventos += Ev(it.km, 0, TipoParada.ABASTECER, posto = it) }
    terra.filter { it.km >= TERRA_QUE_CONTA }.forEach { eventos += Ev(it.de, 1, TipoParada.TERRA, terra = it) }
    fins.forEach { (k, c) -> eventos += Ev(k, 2, TipoParada.FIM_DIA, cidade = c) }
    // No trecho em que precisa de galão: completar quando o tanque chega na reserva.
    tanque.galao.forEach { g ->
        val k = g.de + cfg.autonomiaSegura
        if (k < g.ate - 1) eventos += Ev(k, 0, TipoParada.GALAO)
    }
    eventos += Ev(kmTotal, 3, TipoParada.CHEGADA)
    eventos.sortWith(compareBy({ it.km }, { it.ordem }))

    val paradas = mutableListOf<Parada>()
    val alertas = mutableListOf<Alerta>()
    var km = 0.0
    var t = cfg.saida
    var dia = 1
    var desdePausa = 0.0 // horas pilotando desde a última pausa
    var ultimoTanque = 0.0 // km do último abastecimento (ou da saída, de tanque cheio)
    val pausaH = cfg.pausaCadaMin / 60.0
    val hora = 3_600_000.0

    paradas += Parada(TipoParada.SAIDA, 0.0, t, origemNome, pontoNoKm(0.0), dia, "saia de tanque cheio")

    fun velEm(k: Double) = if (terra.any { k >= it.de - 1e-9 && k < it.ate - 1e-9 }) cfg.velTerra else cfg.velAsfalto
    fun proxMudanca(k: Double): Double {
        val bordas = terra.flatMap { listOf(it.de, it.ate) }.filter { it > k + 1e-9 }
        return bordas.minOrNull() ?: Double.MAX_VALUE
    }

    for (ev in eventos) {
        while (km < ev.km - 1e-6) {
            val v = velEm(km)
            val limiteVel = min(ev.km, proxMudanca(km))
            val kmPausa = km + (pausaH - desdePausa).coerceAtLeast(0.0) * v
            // Se o evento (posto, fim do dia, chegada) está a menos de 20 min, a pausa fica para ele.
            val absorve = ev.tipo != TipoParada.TERRA && (ev.km - km) / v <= (pausaH - desdePausa) + 30.0 / 60.0 && limiteVel >= ev.km
            val alvo = if (absorve) limiteVel else min(limiteVel, kmPausa)
            val dt = (alvo - km) / v
            t += (dt * hora).toLong()
            desdePausa += dt
            km = alvo
            if (!absorve && alvo < limiteVel - 1e-6 && desdePausa >= pausaH - 1e-6) {
                val c = perto(cidades, km, 10.0)
                paradas += Parada(
                    TipoParada.PAUSA, km, t, c?.nome ?: "km ${km.toInt()}", pontoNoKm(km), dia,
                    "${cfg.pausaMin} min para esticar as pernas e beber água", minutosParado = cfg.pausaMin,
                )
                t += cfg.pausaMin * 60_000L
                desdePausa = 0.0
            }
        }
        when (ev.tipo) {
            TipoParada.ABASTECER -> {
                val p = ev.posto!!
                val rodado = p.km - ultimoTanque
                val litros = rodado / cfg.consumoKmL
                val sobra = (1 - rodado / cfg.autonomiaKm).coerceIn(0.0, 1.0)
                val comPausa = desdePausa >= pausaH * 0.5
                val min = if (comPausa) max(cfg.pausaMin, cfg.paradaPostoMin) else cfg.paradaPostoMin
                val c = perto(cidades, p.km, 15.0)
                val antesDeGalao = tanque.galao.any { abs(it.de - p.km) < 0.5 }
                val antesDeLongo = tanque.semPosto.firstOrNull { abs(it.de - p.km) < 0.5 }
                val detalhe = buildString {
                    append(p.nome)
                    if (comPausa) append(", com pausa de ${cfg.pausaMin} min")
                    // Segunda linha: o que não dá para esquecer nesta parada
                    if (antesDeLongo != null) append("\nÚltimo posto antes de ${antesDeLongo.km.toInt()} km sem posto: encha o tanque${if (antesDeGalao) " e o galão" else ""}")
                    else if (antesDeGalao) append("\nEncha o tanque e o galão")
                }
                paradas += Parada(
                    TipoParada.ABASTECER, p.km, t, c?.nome ?: p.nome, p.ponto, dia, detalhe,
                    litros, cfg.precoLitro?.let { it * litros }, sobra, min,
                )
                t += min * 60_000L
                if (comPausa) desdePausa = 0.0
                ultimoTanque = p.km
            }
            TipoParada.GALAO -> {
                val sobra = (1 - (ev.km - ultimoTanque) / cfg.autonomiaKm).coerceIn(0.0, 1.0)
                val c = perto(cidades, ev.km, 10.0)
                paradas += Parada(
                    TipoParada.GALAO, ev.km, t, c?.nome ?: "km ${ev.km.toInt()}", pontoNoKm(ev.km), dia,
                    "complete o tanque com o galão, com pausa de ${cfg.pausaMin} min",
                    tanqueAoChegar = sobra, minutosParado = cfg.pausaMin,
                )
                t += cfg.pausaMin * 60_000L
                desdePausa = 0.0
                ultimoTanque = ev.km
            }
            TipoParada.TERRA -> {
                val tr = ev.terra!!
                paradas += Parada(
                    TipoParada.TERRA, tr.de, t, "Começa a estrada de terra", pontoNoKm(tr.de), dia,
                    "uns ${tr.km.toInt()} km a ${cfg.velTerra.toInt()} km/h, com chuva pode ter lama",
                )
            }
            TipoParada.FIM_DIA -> {
                val nome = ev.cidade?.nome ?: "km ${ev.km.toInt()}"
                paradas += Parada(
                    TipoParada.FIM_DIA, ev.km, t, nome, ev.cidade?.ponto ?: pontoNoKm(ev.km), dia,
                    if (ev.cidade != null) "dorme aqui" else "sem cidade no mapa por perto: procure onde dormir antes",
                )
                if (ev.cidade == null) alertas += Alerta(
                    "Dia ${dia} termina longe de cidade",
                    "No limite de horas do dia não achei cidade no mapa perto do km ${ev.km.toInt()}. Veja onde dormir antes de sair.",
                    false,
                )
                dia++
                t = proximoDia(t, cfg.saida, cfg.zona)
                desdePausa = 0.0
                paradas += Parada(TipoParada.INICIO_DIA, ev.km, t, nome, ev.cidade?.ponto ?: pontoNoKm(ev.km), dia, "saída do dia $dia")
            }
            TipoParada.CHEGADA -> {
                val sobra = (1 - (kmTotal - ultimoTanque) / cfg.autonomiaKm).coerceIn(0.0, 1.0)
                paradas += Parada(TipoParada.CHEGADA, kmTotal, t, destinoNome, pontoNoKm(kmTotal), dia, "avise a família que chegou", tanqueAoChegar = sobra)
            }
            else -> {}
        }
    }

    // Alertas
    tanque.galao.forEach { g ->
        alertas.add(
            0,
            Alerta(
                "${g.km.toInt()} km sem posto: leve galão",
                "Do km ${g.de.toInt()} ao km ${g.ate.toInt()} o mapa não mostra posto por ${g.km.toInt()} km. " +
                    "Sua moto faz uns ${cfg.autonomiaKm.toInt()} km com um tanque. Leve um galão ou confirme postos no caminho.",
                true,
            ),
        )
    }
    tanque.semPosto.filter { s -> tanque.galao.none { abs(it.de - s.de) < 0.5 } }.forEach { s ->
        alertas += Alerta(
            "${s.km.toInt()} km entre um posto e outro",
            "Do km ${s.de.toInt()} ao km ${s.ate.toInt()} não há posto dentro da sua reserva de segurança. Dá para ir, mas chegando na reserva.",
            false,
        )
    }
    if (terra.sumOf { it.km } >= TERRA_QUE_CONTA) {
        val maior = terra.maxBy { it.km }
        alertas += Alerta(
            "${terra.sumOf { it.km }.toInt()} km de estrada de terra",
            "O maior trecho vai do km ${maior.de.toInt()} ao ${maior.ate.toInt()}. " +
                "Com chuva pode ter lama e atoleiro: o app calcula ${cfg.velTerra.toInt()} km/h nesses trechos.",
            terra.sumOf { it.km } >= 30,
        )
    }
    val semBorracharia = maiorTrechoSem(kmTotal, borracharias)
    if (semBorracharia.km >= 120) alertas += Alerta(
        "${semBorracharia.km.toInt()} km sem borracharia",
        "Do km ${semBorracharia.de.toInt()} ao ${semBorracharia.ate.toInt()} o mapa não mostra nenhuma. Leve câmara reserva e bomba.",
        false,
    )

    val dias = (1..dia).map { d ->
        val ps = paradas.filter { it.dia == d }
        val de = ps.first().km
        val ate = ps.last().km
        DiaViagem(d, de, ate, horasAte(ate, terra, cfg) - horasAte(de, terra, cfg), ps.last().nome)
    }
    val litros = kmTotal / cfg.consumoKmL
    return Roteiro(
        paradas, dias, kmTotal, horasAte(kmTotal, terra, cfg), litros, cfg.precoLitro?.let { it * litros },
        terra.sumOf { it.km }, tanque.paradas.size, alertas,
    )
}

/** O maior trecho da rota sem nenhum dos lugares da lista. */
fun maiorTrechoSem(kmTotal: Double, lugares: List<NaRota>): TrechoKm {
    val kms = (listOf(0.0) + lugares.map { it.km }.filter { it in 0.0..kmTotal }.sorted() + kmTotal)
    return kms.zipWithNext().map { (a, b) -> TrechoKm(a, b) }.maxByOrNull { it.km } ?: TrechoKm(0.0, kmTotal)
}

/**
 * Muda só os horários (outro dia ou hora de saída) sem refazer a rota.
 * Como cada dia começa no mesmo horário da saída, tudo anda junto pela mesma diferença.
 */
fun Roteiro.comSaida(novaSaida: Long): Roteiro {
    val delta = novaSaida - paradas.first().hora
    return copy(paradas = paradas.map { p -> p.copy(hora = p.hora + delta) })
}
