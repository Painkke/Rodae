package com.painkke.rodae

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.ceil

/*
 * As regras da revisão, para qualquer moto: que peças ela tem, quando cada cuidado vence, quem faz e
 * quando vem a revisão geral. Só conta, sem Android, para dar para testar no computador.
 * Os dias são contados desde 1970 (LocalDate.toEpochDay), e as datas dos registros em milissegundos.
 */

fun diaDe(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
fun msDoDia(dia: Long): Long = LocalDate.ofEpochDay(dia).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

// ---------- Como é a moto ----------

enum class Transmissao(val id: String, val nome: String) {
    CORRENTE("corrente", "Corrente"), CORREIA("correia", "Correia"), CARDA("carda", "Cardã"),
}

/** O que muda de uma moto para outra, e por isso muda as peças da revisão. */
data class PerfilMoto(
    val transmissao: Transmissao = Transmissao.CORRENTE,
    val discoFrente: Boolean = true,
    val discoTras: Boolean = false,
    val radiador: Boolean = false,
    /** Embreagem com manete (falso: automática, como em scooter e em moto semiautomática). */
    val manete: Boolean = true,
) {
    val temDisco: Boolean get() = discoFrente || discoTras
    val temTambor: Boolean get() = !discoFrente || !discoTras
}

/** O mais comum em cada tipo de moto. A pessoa confere e muda o que for diferente na dela. */
fun perfilPadrao(tipo: String): PerfilMoto = when (tipo) {
    "scooter" -> PerfilMoto(Transmissao.CORREIA, radiador = true, manete = false)
    "trail" -> PerfilMoto(discoTras = true)
    "bigtrail", "esportiva" -> PerfilMoto(discoTras = true, radiador = true)
    "custom" -> PerfilMoto(Transmissao.CARDA, discoTras = true, radiador = true)
    else -> PerfilMoto()
}

/** A pressão dos pneus que o manual manda, em libras (0 = não anotou). */
data class Calibragem(val frente: Int = 0, val tras: Int = 0, val garupa: Int = 0) {
    val anotada: Boolean get() = frente > 0 && tras > 0
    val texto: String get() = "$frente na frente, $tras atrás" + if (garupa > 0) ", $garupa com garupa" else ""
}

// ---------- As peças ----------

/**
 * Como se fala do serviço de cada peça: a corrente se lubrifica, o pneu se calibra, as outras se trocam.
 * Botões, histórico, avisos, plano de viagem e a lista do mecânico saem daqui.
 */
class Servico(val verbo: String, voce: String, eu: String, val oque: String, val feito: String, daPeca: String) {
    /** "Lubrificar a corrente" */
    val fazer = "$verbo $oque"
    /** "Lubrificou a corrente?" */
    val pergunta = "$voce $oque?"
    /** "Lubrifiquei" */
    val botao = eu
    /** "Lubrifiquei a corrente" */
    val botaoLongo = "$eu $oque"
    /** "Lubrificar a cada" */
    val aCada = "$verbo a cada"
    /** "Última lubrificação" */
    val ultima = "Última ${feito.lowercase()}"
    /** "Lubrificação da corrente", o nome do serviço já feito */
    val registro = "$feito $daPeca"
    /** "Quando foi a última lubrificação da corrente?" */
    val quando = "Quando foi a última ${registro.replaceFirstChar(Char::lowercase)}?"
}

private fun troca(oque: String, daPeca: String) = Servico("Trocar", "Trocou", "Troquei", oque, "Troca", daPeca)

/** Uma peça que o app sabe acompanhar. [km] e [dias] são a sugestão do app (0 = não conta por isso). */
class Peca(
    val id: String,
    val nome: String,
    /** O nome que cabe embaixo da vaga. */
    val curto: String,
    val km: Int,
    val dias: Int,
    val servico: Servico,
    /** O que vale copiar do manual, além do prazo. */
    val anotar: String? = null,
    val separe: String? = null,
    val passos: List<Pair<String, String>> = emptyList(),
)

val PECAS: List<Peca> = listOf(
    Peca(
        "oleo", "Óleo do motor", "Óleo", 1000, 365, troca("o óleo", "do óleo"), "Óleo certo e quanto vai",
        "Separe o óleo certo, arruela nova, chave, bacia e luvas.",
        listOf(
            "Motor morno e desligado" to "Rode uns minutos, desligue e espere 5. Cuidado com o escapamento.",
            "Escorra pelo bujão de baixo" to "Moto em pé, bacia embaixo, até parar de pingar.",
            "Arruela nova e aperto certo" to "Força demais espana a rosca do motor.",
            "Complete até a marca" to "Entre o mínimo e o máximo. O óleo velho vai para um posto ou oficina.",
        ),
    ),
    Peca(
        "corrente", "Corrente", "Corrente", 500, 0,
        Servico("Lubrificar", "Lubrificou", "Lubrifiquei", "a corrente", "Lubrificação", "da corrente"), "Folga certa e lubrificante",
        "Separe limpador, lubrificante, escova e régua.",
        listOf(
            "Moto desligada e em ponto morto" to "No cavalete. Nunca faça com o motor ligado.",
            "Veja a folga no meio da corrente" to "A medida está no adesivo da balança ou no manual.",
            "Limpe girando a roda com a mão" to "Limpador de corrente e escova macia, sem gasolina.",
            "Passe o lubrificante de corrente" to "Na falta dele, óleo de transmissão SAE 80 ou 90.",
        ),
    ),
    Peca(
        "relacao", "Kit relação", "Relação", 15000, 0, troca("o kit relação", "do kit relação"), "Medida do kit", null,
        listOf(
            "Olhe os dentes da coroa" to "Pontudos ou tortos, como um gancho: está na hora.",
            "Puxe a corrente atrás, na coroa" to "Se ela desencosta dos dentes, está gasta.",
            "Troque os três juntos" to "Coroa, pinhão e corrente velhos acabam com o novo.",
            "Confira o alinhamento da roda" to "As marcas dos dois lados da balança têm que bater.",
        ),
    ),
    Peca(
        "correia", "Correia", "Correia", 20000, 0, troca("a correia", "da correia"), "Código da correia", null,
        listOf(
            "Fique de olho nos sinais" to "Moto que treme na saída, patina ou perdeu força.",
            "É serviço de oficina" to "Precisa abrir a tampa da transmissão e de ferramenta própria.",
            "Peça para olhar os roletes" to "Eles gastam junto com a correia.",
            "Não estique o prazo" to "Se a correia arrebenta, a moto para na hora.",
        ),
    ),
    Peca(
        "oleo_trans", "Óleo da transmissão", "Transm.", 12000, 730, troca("o óleo da transmissão", "do óleo da transmissão"), "Óleo certo e quanto vai", null,
        listOf(
            "Não é o óleo do motor" to "A scooter tem um óleo separado, na roda de trás.",
            "É pouquinho óleo" to "O manual diz qual é e quanto vai.",
            "Olhe se tem vazamento" to "Mancha na roda ou no chão pede oficina.",
        ),
    ),
    Peca(
        "oleo_carda", "Óleo do cardã", "Cardã", 20000, 730, troca("o óleo do cardã", "do óleo do cardã"), "Óleo certo e quanto vai", null,
        listOf(
            "Não é o óleo do motor" to "O cardã usa um óleo mais grosso, só dele.",
            "Olhe se tem vazamento" to "Mancha na roda de trás pede oficina.",
            "Escute ao soltar o acelerador" to "Batida ou folga atrás é sinal de desgaste.",
        ),
    ),
    Peca(
        "freio", "Freios", "Freios", 6000, 0,
        Servico("Olhar", "Olhou", "Olhei", "os freios", "Conferência", "dos freios"), "Medida da pastilha ou da lona", null, emptyList(),
    ),
    Peca(
        "fluido", "Fluido de freio", "Fluido", 0, 730, troca("o fluido de freio", "do fluido de freio"), "Tipo do fluido", null,
        listOf(
            "Olhe o nível no reservatório" to "Entre o mínimo e o máximo, com o guidão reto.",
            "Escuro é hora de trocar" to "O fluido puxa umidade, e o freio perde força.",
            "Só o tipo escrito na tampa" to "DOT 3, DOT 4: use o que a sua moto pede.",
            "A troca é na oficina" to "Se entrar ar no freio, ele falha.",
        ),
    ),
    Peca(
        "radiador", "Líquido do radiador", "Radiador", 0, 730, troca("o líquido do radiador", "do líquido do radiador"), "Líquido certo", null,
        listOf(
            "Só com o motor frio" to "Nunca abra a tampa quente: o líquido espirra fervendo.",
            "Olhe o reservatório" to "Entre o mínimo e o máximo.",
            "Complete com o líquido certo" to "Água da torneira enferruja o motor por dentro.",
            "Baixou de novo? É vazamento" to "Passe na oficina antes de viajar.",
        ),
    ),
    Peca(
        "pneus", "Pneus", "Pneus", 12000, 0, troca("os pneus", "dos pneus"), "Medida dos pneus", null,
        listOf(
            "Olhe os sulcos" to "Borracha gasta até a marca do TWI: troque.",
            "Procure corte, bolha e prego" to "Olhe a volta toda, na frente e atrás.",
            "Veja a idade no DOT" to "Os quatro números são a semana e o ano em que foi feito.",
            "Pneu novo escorrega" to "Nos primeiros 100 km, vá com calma nas curvas.",
        ),
    ),
    Peca(
        "calibragem", "Calibragem", "Calibrar", 0, 15,
        Servico("Calibrar", "Calibrou", "Calibrei", "os pneus", "Calibragem", "dos pneus"), null, null,
        listOf(
            "Com os pneus frios" to "Antes de rodar, ou no posto mais perto de casa.",
            "Use a pressão da sua moto" to "Está no manual e no adesivo da moto.",
            "Com garupa ou bagagem, muda" to "O pneu de trás costuma levar mais ar.",
            "Tampinha de volta" to "Ela segura a sujeira e o vazamento.",
        ),
    ),
    Peca(
        "vela", "Vela", "Vela", 10000, 0, troca("a vela", "da vela"), "Modelo da vela", null,
        listOf(
            "Motor frio" to "Quente, a rosca espana fácil.",
            "Limpe em volta antes de tirar" to "Para não cair sujeira dentro do motor.",
            "Comece a rosca com a mão" to "Só no fim aperte com a chave, sem força demais.",
            "Use o modelo do manual" to "Vela errada falha ou esquenta o motor.",
        ),
    ),
    Peca(
        "filtro", "Filtro de ar", "Filtro", 10000, 0, troca("o filtro de ar", "do filtro de ar"), "Código do filtro", null,
        listOf(
            "Abra a caixa do filtro" to "O manual mostra onde ela fica.",
            "Olhe contra a luz" to "Escuro e tapado: troque.",
            "Filtro de papel não se lava" to "O de espuma, sim: lave, seque e passe o óleo próprio.",
            "Anda na terra? Olhe antes" to "A poeira acaba com o filtro bem mais cedo.",
        ),
    ),
    Peca(
        "filtro_oleo", "Filtro de óleo", "F. óleo", 10000, 0, troca("o filtro de óleo", "do filtro de óleo"), "Código do filtro", null,
        listOf(
            "Aproveite a troca do óleo" to "Com o motor vazio, o filtro sai limpo.",
            "Tela se lava, cartucho se troca" to "O manual diz qual é o da sua moto.",
            "Óleo na borracha do cartucho" to "Um pouco, com o dedo, antes de rosquear.",
            "Ligue e olhe embaixo" to "Um minuto sem pingar. Depois confira o nível.",
        ),
    ),
    Peca(
        "valvula", "Folga das válvulas", "Válvulas", 12000, 0,
        Servico("Regular", "Regulou", "Regulei", "as válvulas", "Regulagem", "das válvulas"), "Folga certa", null,
        listOf(
            "É com o motor frio" to "Deixe a moto na oficina umas horas antes.",
            "Escute o motor" to "Tec-tec em cima dele, como máquina de costura, pede regulagem.",
            "Folga de menos é pior" to "A válvula não fecha, e o motor perde força.",
        ),
    ),
    Peca(
        "bateria", "Bateria", "Bateria", 0, 180,
        Servico("Conferir", "Conferiu", "Conferi", "a bateria", "Conferência", "da bateria"), "Modelo da bateria", null,
        listOf(
            "Partida fraca é aviso" to "Farol que cai muito na hora de ligar também.",
            "Polos limpos e apertados" to "Para mexer, solte primeiro o negativo.",
            "Moto parada descarrega" to "Rode uns 20 minutos por semana.",
        ),
    ),
)

private val POR_ID = PECAS.associateBy { it.id }

/** A peça [id]. Uma que o app não conhece (de um backup, por exemplo) vira um item simples. */
fun peca(id: String): Peca =
    POR_ID[id] ?: Peca(id, id, id, 0, 0, Servico("Fazer", "Fez", "Fiz", "o serviço", "Vez", "do serviço"))

/** O passo a passo da peça. O dos freios muda com a moto: disco, tambor ou um de cada. */
fun passosDaPeca(id: String, p: PerfilMoto): List<Pair<String, String>> {
    if (id != "freio") return peca(id).passos
    return buildList {
        if (p.temDisco) add("No disco, olhe a pastilha" to "Se o risco no meio dela sumiu, troque.")
        if (p.temTambor) add("No tambor, olhe a setinha" to "Com o freio apertado, se ela passa da marca, troque a lona.")
        add("Aperte e sinta" to "Mole, ou encostando no fim: não rode, leve na oficina.")
        add("Trocou? Freie leve no começo" to "A peça nova leva uns quilômetros para assentar.")
    }
}

/** "a pastilha", "a lona" ou "a pastilha e a lona": o que se troca nos freios desta moto. */
fun oqueTrocaNoFreio(p: PerfilMoto): String = when {
    !p.temTambor -> "a pastilha"
    !p.temDisco -> "a lona"
    else -> "a pastilha e a lona"
}

/** Quantas peças cabem em volta da moto. */
const val MAX_PECAS = 10

/** As peças que esta moto tem, na ordem de importância. */
fun pecasPadrao(p: PerfilMoto): List<String> = buildList {
    add("oleo")
    when (p.transmissao) {
        Transmissao.CORRENTE -> { add("corrente"); add("relacao") }
        Transmissao.CORREIA -> { add("correia"); add("oleo_trans") }
        Transmissao.CARDA -> add("oleo_carda")
    }
    add("freio")
    if (p.temDisco) add("fluido")
    if (p.radiador) add("radiador")
    add("pneus"); add("calibragem"); add("vela"); add("filtro")
    // Com número ímpar sobra uma vaga em volta da moto: o filtro de óleo entra nela
    if (size % 2 == 1 && size < MAX_PECAS) add("filtro_oleo")
}

/** As peças que fazem sentido para esta moto, para a pessoa escolher outras. */
fun pecasPossiveis(p: PerfilMoto): List<String> = PECAS.map { it.id }.filter {
    when (it) {
        "corrente", "relacao" -> p.transmissao == Transmissao.CORRENTE
        "correia", "oleo_trans" -> p.transmissao == Transmissao.CORREIA
        "oleo_carda" -> p.transmissao == Transmissao.CARDA
        "fluido" -> p.temDisco
        "radiador" -> p.radiador
        else -> true
    }
}

private val DE_UM_LADO = listOf("filtro", "relacao", "correia", "oleo_carda", "corrente", "oleo_trans", "pneus")
private val DO_OUTRO = listOf("fluido", "radiador", "vela", "oleo", "filtro_oleo", "freio")

/** De que lado da moto fica cada peça, de cima para baixo. Os dois lados ficam do mesmo tamanho, ou quase. */
fun ladosDasPecas(ids: List<String>): Pair<List<String>, List<String>> {
    val esq = DE_UM_LADO.filter { it in ids }.toMutableList()
    val dir = DO_OUTRO.filter { it in ids }.toMutableList()
    val soltas = ids.filter { it !in DE_UM_LADO && it !in DO_OUTRO }.sortedBy { it == "calibragem" }
    soltas.forEach { if (esq.size <= dir.size) esq += it else dir += it }
    while (abs(esq.size - dir.size) >= 2) {
        val (cheio, vago) = if (esq.size > dir.size) esq to dir else dir to esq
        val muda = listOf("filtro_oleo", "vela", "pneus").firstOrNull { it in cheio } ?: cheio.last()
        cheio.remove(muda)
        vago.add(minOf(1, vago.size), muda)
    }
    return esq to dir
}

// ---------- O que se sabe de cada peça ----------

/** O que o app sabe da última vez que o serviço foi feito. */
enum class Saber(val id: String) {
    /** Ninguém contou ainda: a barra não pode aparecer cheia. */
    FALTA("falta"),
    CERTO("certo"),
    /** A pessoa contou mais ou menos ("faz umas semanas"). */
    QUASE("quase"),
    NAO_LEMBRA("nao_lembra"),
}

/** De onde veio o prazo da peça. */
enum class Origem(val id: String, val texto: String) {
    SUGESTAO("sugestao", "sugestão"), MANUAL("manual", "do manual"), MEU("meu", "você escolheu"),
}

/**
 * Um item da revisão. O serviço se repete a cada [intervalo] km ou a cada [dias] dias, o que chegar
 * primeiro (0 = não conta por isso). A última vez foi com [ultima] km, em [ultimaData].
 */
data class ItemRevisao(
    val id: String,
    val nome: String,
    val intervalo: Int,
    val ultima: Int,
    val dias: Int = 0,
    val ultimaData: Long = 0L,
    val saber: Saber = Saber.CERTO,
    val origem: Origem = Origem.SUGESTAO,
    /** O que a pessoa copiou do manual ("10W-30, 0,8 L"). */
    val nota: String = "",
    /** Só no óleo: olhar o nível a cada tantos km, antes da troca (0 = troca direto). Ver Nivel.kt. */
    val olhar: Int = 0,
    val niveis: List<Nivel> = emptyList(),
) {
    val servico: Servico get() = peca(id).servico
}

/** O item de uma peça que entrou agora: prazo sugerido pelo app, e a última vez ainda por contar. */
fun itemNovo(id: String, moto: Moto): ItemRevisao {
    val p = peca(id)
    val oleoSabido = id == "oleo" && moto.kmUltimaTroca > 0
    return ItemRevisao(
        id, p.nome, if (id == "oleo") moto.intervaloOleo else p.km, if (oleoSabido) moto.kmUltimaTroca else moto.kmAtual, p.dias,
        saber = if (oleoSabido) Saber.CERTO else Saber.FALTA,
    )
}

/** Os itens de uma moto nova no app. Os prazos são um ponto de partida: valem até a pessoa copiar os do manual. */
fun itensPadrao(moto: Moto, perfil: PerfilMoto = PerfilMoto()): List<ItemRevisao> = pecasPadrao(perfil).map { itemNovo(it, moto) }

/** Os prazos que as versões antigas do app traziam prontos. */
private val PRAZOS_ANTIGOS = mapOf("oleo" to 1000, "corrente" to 500, "relacao" to 15000, "freio" to 8000, "pneus" to 12000, "vela" to 10000, "filtro" to 10000)

/**
 * Um item guardado por uma versão antiga, que só tinha o intervalo e o km da última vez. O que nunca foi
 * registrado nem mudado à mão estava só com o km de quando o app foi instalado: aí falta contar a última vez.
 */
fun itemAntigo(id: String, nome: String, intervalo: Int, ultima: Int, manutencoes: List<Manutencao>, kmInicial: Int): ItemRevisao {
    val p = peca(id)
    val registro = manutencoes.filter { m -> m.itens.any { pecaDoFeito(it) == id } }.maxByOrNull { it.data }
    val mudou = intervalo != (PRAZOS_ANTIGOS[id] ?: 0)
    return ItemRevisao(
        id, if (p.nome == id) nome else p.nome, if (mudou || id == "oleo") intervalo else p.km, ultima, p.dias,
        if (registro != null && registro.km == ultima) registro.data else 0L,
        if (registro != null || ultima != kmInicial) Saber.CERTO else Saber.FALTA,
        if (mudou) Origem.MEU else Origem.SUGESTAO,
    )
}

enum class Estado {
    OK, PERTO,
    /** Hora de olhar o nível do óleo. A troca ainda não venceu. */
    OLHAR,
    AGORA, FALTA_CONTAR,
}

/** Quanto falta, em km. Null quando a peça não conta por km. */
fun ItemRevisao.faltaKm(km: Int): Int? = if (intervalo > 0) ultima + intervalo - km else null

/** Quanto falta, em dias. Null quando a peça não conta por tempo, ou não se sabe o dia da última vez. */
fun ItemRevisao.faltaDias(hoje: Long): Int? = if (dias > 0 && ultimaData > 0) (diaDe(ultimaData) + dias - hoje).toInt() else null

private fun ItemRevisao.partes(km: Int, hoje: Long): Pair<Float?, Float?> =
    faltaKm(km)?.let { it.toFloat() / intervalo } to faltaDias(hoje)?.let { it.toFloat() / dias }

/** Quanto ainda falta do prazo, de 0 (chegou a hora) a 1 (acabou de ser feito). Vale o que acabar primeiro. */
fun ItemRevisao.vida(km: Int, hoje: Long): Float {
    if (saber == Saber.FALTA) return 0f
    val (a, b) = partes(km, hoje)
    return listOfNotNull(a, b).minOrNull()?.coerceIn(0f, 1f) ?: 1f
}

/** É o tempo que manda no prazo agora, e não os quilômetros? */
fun ItemRevisao.mandaOTempo(km: Int, hoje: Long): Boolean {
    val (a, b) = partes(km, hoje)
    return b != null && (a == null || b < a)
}

/** Perto da hora: 100 km ou 10% do prazo; no tempo, 10% do prazo, de 1 a 30 dias. */
fun ItemRevisao.estado(km: Int, hoje: Long): Estado {
    if (saber == Saber.FALTA) return Estado.FALTA_CONTAR
    val k = faltaKm(km)
    val d = faltaDias(hoje)
    return when {
        k != null && k <= 0 || d != null && d <= 0 -> Estado.AGORA
        k != null && k <= maxOf(100, intervalo / 10) -> Estado.PERTO
        // Antes do aviso por tempo, que dura um mês e esconderia a hora de olhar
        horaDeOlhar(km) -> Estado.OLHAR
        d != null && d <= (dias / 10).coerceIn(1, 30) -> Estado.PERTO
        else -> Estado.OK
    }
}

/** Itens vencidos ou perto de vencer, para os avisos. A calibragem fica só na aba Revisão, para não encher. */
fun itensPertoDeVencer(itens: List<ItemRevisao>, km: Int, hoje: Long): List<ItemRevisao> =
    itens.filter { it.id != "calibragem" && it.estado(km, hoje).let { e -> e == Estado.AGORA || e == Estado.PERTO || e == Estado.OLHAR } }

// ---------- Em palavras ----------

private val MESES_DO_ANO = listOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto", "setembro", "outubro", "novembro", "dezembro")

/** "12 dias", "5 meses", "2 anos". */
fun tempo(dias: Int): String = when {
    dias >= 365 && (dias % 365 <= 15 || dias >= 730) -> plural((dias / 365).toLong(), "ano", "anos")
    dias >= 60 -> plural(((dias + 8) / 30).toLong(), "mês", "meses")
    else -> plural(dias.toLong(), "dia", "dias")
}

/** "500 km", "6.000 km ou 1 ano", "2 anos". */
fun textoDoPrazo(km: Int, dias: Int): String =
    listOfNotNull(if (km > 0) "${fmtInt(km)} km" else null, if (dias > 0) tempo(dias) else null).joinToString(" ou ").ifEmpty { "sem prazo" }

/** Um dia que ainda vem, do jeito que se fala: "amanhã", "dia 29/12", "meio de janeiro", "maio", "maio de 2028". */
fun quando(dia: Long, hoje: Long): String {
    val d = LocalDate.ofEpochDay(dia)
    val falta = dia - hoje
    val mes = MESES_DO_ANO[d.monthValue - 1]
    return when {
        falta <= 0 -> "hoje"
        falta == 1L -> "amanhã"
        falta <= 20 -> "dia %02d/%02d".format(d.dayOfMonth, d.monthValue)
        falta <= 75 -> (if (d.dayOfMonth <= 10) "começo de " else if (d.dayOfMonth <= 20) "meio de " else "fim de ") + mes
        falta <= 330 -> mes
        else -> "$mes de ${d.year}"
    }
}

/** O mesmo, dentro de uma frase: "lá pelo dia 29/12", "lá por maio". */
fun laPor(dia: Long, hoje: Long): String = quando(dia, hoje).let {
    when {
        it == "hoje" || it == "amanhã" -> it
        it.startsWith("dia") || it.contains("ço de") || it.startsWith("meio") || it.startsWith("fim") -> "lá pelo $it"
        else -> "lá por $it"
    }
}

/** Um dia que já passou: "05/dez" (até uns 10 meses) ou "dezembro de 2024". */
fun diaPassado(dia: Long, hoje: Long): String {
    val d = LocalDate.ofEpochDay(dia)
    val mes = MESES_DO_ANO[d.monthValue - 1]
    return if (hoje - dia <= 300) "%02d/%s".format(d.dayOfMonth, mes.take(3)) else "$mes de ${d.year}"
}

/** "faltam 500 km", "chegou a hora", "passou 30 km do prazo" (ou em dias, quando é o tempo que manda). */
fun ItemRevisao.situacao(km: Int, hoje: Long): String {
    if (saber == Saber.FALTA) return "falta contar a última vez"
    if (saber == Saber.NAO_LEMBRA) return "conferir logo"
    if (estado(km, hoje) == Estado.OLHAR) return "olhar o nível"
    val r = if (mandaOTempo(km, hoje)) faltaDias(hoje)!! else faltaKm(km) ?: return "sem prazo"
    val emDias = mandaOTempo(km, hoje)
    fun quanto(n: Int) = if (emDias) tempo(n) else "${fmtInt(n)} km"
    return when {
        r == 0 -> "chegou a hora"
        r < 0 -> "passou ${quanto(-r)} do prazo"
        else -> "${if (r == 1 || emDias && quanto(r).startsWith("1 ")) "falta" else "faltam"} ${quanto(r)}"
    }
}

/** A linha dos avisos: "Lubrificar a corrente: faltam 100 km". */
fun ItemRevisao.aviso(km: Int, hoje: Long): String =
    if (estado(km, hoje) == Estado.OLHAR) "Hora de olhar o nível do óleo" else "${servico.fazer}: ${situacao(km, hoje)}"

/** O título da ficha: "Passou 52 km do prazo", "Trocar em 400 km", "Calibrar amanhã". */
fun ItemRevisao.titulo(km: Int, hoje: Long): String {
    if (saber == Saber.FALTA) return "Conte a última vez"
    if (saber == Saber.NAO_LEMBRA) return "Confira logo"
    val emDias = mandaOTempo(km, hoje)
    val r = if (emDias) faltaDias(hoje)!! else faltaKm(km) ?: return "Sem prazo"
    return when {
        r <= 0 -> situacao(km, hoje).replaceFirstChar(Char::uppercase)
        emDias -> if (r == 1) "${servico.verbo} amanhã" else "${servico.verbo} em ${tempo(r)}"
        else -> "${servico.verbo} em ${fmtInt(r)} km"
    }
}

/** "Última lubrificação em 05/dez, com 6.750 km." */
fun ItemRevisao.fraseDaUltima(hoje: Long): String {
    val u = servico.ultima
    return when (saber) {
        Saber.FALTA -> "Assim a barrinha começa certa, e não cheia."
        Saber.NAO_LEMBRA -> "Você não lembrava da ${u.replaceFirstChar(Char::lowercase)}. Registre quando fizer."
        else -> {
            val uns = if (saber == Saber.QUASE) "uns " else ""
            val quando = if (ultimaData > 0) " em ${diaPassado(diaDe(ultimaData), hoje)}" else ""
            when {
                intervalo > 0 && ultima == 0 -> "Ainda é a peça que veio na moto."
                intervalo > 0 && quando.isEmpty() -> "$u com $uns${fmtInt(ultima)} km."
                intervalo > 0 -> "$u$quando, com $uns${fmtInt(ultima)} km."
                quando.isNotEmpty() -> "$u$quando."
                else -> "Não sei o dia da ${u.replaceFirstChar(Char::lowercase)}."
            }
        }
    }
}

// ---------- O ritmo e as datas ----------

/**
 * Quantos km a moto roda por dia. Usa os registros dos últimos 60 dias (dia e hodômetro); sem uma semana
 * de registros, vale o que a pessoa contou. 0 = não se sabe.
 */
fun ritmoDaMoto(registros: List<Pair<Long, Int>>, informado: Int, hoje: Long): Double {
    val l = registros.filter { it.second > 0 && it.first in hoje - 60..hoje }.sortedBy { it.first }
    if (l.size >= 2) {
        val dias = l.last().first - l.first().first
        val km = l.maxOf { it.second } - l.minOf { it.second }
        if (dias >= 7 && km > 0) return km.toDouble() / dias
    }
    return informado.toDouble()
}

/** Uma viagem marcada, do jeito que a revisão enxerga: o dia da saída e quantos km ela soma. */
data class ViagemMarcada(val id: String, val origem: String, val destino: String, val saida: Long, val km: Int, val idaEVolta: Boolean) {
    val dia: Long get() = diaDe(saida)
}

/** O plano salvo só tem a ida; a moto roda a volta também (menos quando a viagem já termina onde começou). */
fun viagemMarcada(id: String, titulo: String, saida: Long, kmDaIda: Double): ViagemMarcada {
    val (de, ate) = titulo.split(" → ").let { it.first() to it.last() }
    val volta = de != ate
    return ViagemMarcada(id, de, ate, saida, (kmDaIda * if (volta) 2 else 1).toInt(), volta)
}

/** O hodômetro de hoje em diante: com [ritmo] km por dia, e a viagem marcada somando os km dela. */
class Agenda(val km: Int, val ritmo: Double, val hoje: Long, val viagem: ViagemMarcada? = null) {
    val kmNaSaida: Int get() = km + (ritmo * ((viagem?.dia ?: hoje) - hoje).coerceAtLeast(0)).toInt()
    val kmNaVolta: Int get() = kmNaSaida + (viagem?.km ?: 0)

    /** O dia em que o hodômetro chega em [alvo]. Null quando não se sabe o ritmo. */
    fun diaDoKm(alvo: Int): Long? {
        if (alvo <= km) return hoje
        if (viagem != null && alvo > kmNaSaida && alvo <= kmNaVolta) return viagem.dia
        if (ritmo <= 0) return null
        val daViagem = if (viagem != null && alvo > kmNaVolta) viagem.km else 0
        return hoje + ceil((alvo - km - daViagem) / ritmo).toLong()
    }

    fun kmDoDia(dia: Long): Int = km + (ritmo * (dia - hoje)).toInt() + if (viagem != null && dia > viagem.dia) viagem.km else 0
}

/** O dia em que o cuidado vence, pelo km ou pelo tempo, o que vier primeiro. */
fun ItemRevisao.vence(ag: Agenda): Long? = listOfNotNull(
    if (intervalo > 0) ag.diaDoKm(ultima + intervalo) else null,
    if (dias > 0 && ultimaData > 0) diaDe(ultimaData) + dias else null,
).minOrNull()

/** Para pôr em ordem: quantos dias faltam. Sem ritmo conhecido, faz a conta com 30 km por dia. */
fun ItemRevisao.urgencia(ag: Agenda): Double {
    if (saber == Saber.FALTA) return 1e6
    val ritmo = if (ag.ritmo > 0) ag.ritmo else 30.0
    return listOfNotNull(faltaKm(ag.km)?.let { it / ritmo }, proximaOlhada()?.let { (it - ag.km) / ritmo }, faltaDias(ag.hoje)?.toDouble()).minOrNull() ?: 1e5
}

fun emOrdem(itens: List<ItemRevisao>, ag: Agenda): List<ItemRevisao> = itens.sortedBy { it.urgencia(ag) }

/** O cuidado vence no meio da viagem marcada? Então é para fazer antes de sair. */
fun ItemRevisao.venceNaViagem(ag: Agenda): Boolean {
    val v = ag.viagem ?: return false
    if (saber == Saber.FALTA || estado(ag.km, ag.hoje) == Estado.AGORA) return false
    val porKm = intervalo > 0 && ultima + intervalo in ag.kmNaSaida + 1..ag.kmNaVolta
    val porDia = faltaDias(ag.hoje)?.let { ag.hoje + it == v.dia } ?: false
    return porKm || porDia
}

/** O que vai na lista "Em seguida": "em 400 km, após a viagem", "amanhã", "fazer agora". */
fun ItemRevisao.resumo(ag: Agenda): String {
    if (saber == Saber.FALTA) return "conte a última vez"
    if (estado(ag.km, ag.hoje) == Estado.AGORA) return "fazer agora"
    if (estado(ag.km, ag.hoje) == Estado.OLHAR) return "olhar o nível"
    val emDias = mandaOTempo(ag.km, ag.hoje)
    val base = if (emDias) faltaDias(ag.hoje)!!.let { if (it == 1) "amanhã" else "em ${tempo(it)}" } else faltaKm(ag.km)?.let { "em ${fmtInt(it)} km" } ?: return "sem prazo"
    val v = ag.viagem ?: return base
    val dia = vence(ag)
    return when {
        venceNaViagem(ag) -> "$base, na viagem"
        !emDias && dia != null && dia - v.dia in 0..15 && ultima + intervalo > ag.kmNaVolta -> "$base, após a viagem"
        else -> base
    }
}

/** O texto da peça escolhida: quanto falta (ou passou), quando deve ser, e a última vez. */
fun ItemRevisao.explicacao(ag: Agenda): String {
    if (saber == Saber.FALTA) return "${servico.quando} ${fraseDaUltima(ag.hoje)}"
    if (temNivel) return "${fraseDoNivel(ag.km, ag.hoje)} ${fraseDaOlhada(ag.hoje) ?: fraseDaUltima(ag.hoje)}"
    val frase = when {
        saber == Saber.NAO_LEMBRA -> null
        estado(ag.km, ag.hoje) == Estado.AGORA && mandaOTempo(ag.km, ag.hoje) && faltaDias(ag.hoje)!! < 0 -> "Passou ${tempo(-faltaDias(ag.hoje)!!)} do prazo."
        estado(ag.km, ag.hoje) == Estado.AGORA -> "${titulo(ag.km, ag.hoje)}."
        venceNaViagem(ag) -> "${titulo(ag.km, ag.hoje)}, no meio da viagem. Faça antes de sair."
        mandaOTempo(ag.km, ag.hoje) -> "${titulo(ag.km, ag.hoje)}."
        else -> titulo(ag.km, ag.hoje) + (vence(ag)?.let { ", ${laPor(it, ag.hoje)}" } ?: "") + "."
    }
    return listOfNotNull(frase, fraseDaUltima(ag.hoje)).joinToString(" ")
}

// ---------- Registrar ----------

/** Quem fez o serviço, ou quem costuma cuidar da moto. */
enum class QuemCuida(val id: String, val nome: String) {
    MECANICO("mecanico", "Mecânico de confiança"), CONCESSIONARIA("concessionaria", "Concessionária"), EU("eu", "Eu mesmo"),
}

/** Quem cuida da moto. [lugar] é o nome ou o endereço da oficina, para traçar a rota. */
data class Cuidador(val quem: QuemCuida = QuemCuida.MECANICO, val nome: String = "", val fone: String = "", val lugar: String = "") {
    /** "Zé", o primeiro nome. */
    val chamado: String get() = nome.trim().substringBefore(' ')
    /** "com o Zé, seu mecânico", "na concessionária", "por sua conta". */
    val onde: String get() = when (quem) {
        QuemCuida.MECANICO -> if (chamado.isEmpty()) "com o seu mecânico" else "$chamado, seu mecânico"
        QuemCuida.CONCESSIONARIA -> "na concessionária"
        QuemCuida.EU -> "por sua conta"
    }
}

/**
 * Um serviço registrado. Em [itens] vão as peças; "freio" é a troca e "freio_ok" é só a olhada.
 * [garantia] é o último dia da garantia do serviço, e [geral] o km da revisão que ele fechou (0 = serviço avulso).
 */
data class Manutencao(
    val data: Long,
    val km: Int,
    val itens: List<String>,
    val valor: Double = 0.0,
    val noPrazo: List<String> = emptyList(),
    val quem: String = "",
    val nome: String = "",
    val garantia: Long = 0L,
    val foto: String = "",
    val geral: Int = 0,
) {
    /** "Zé", "Concessionária", "Eu mesmo" ou vazio. */
    val porQuem: String get() = when (quem) {
        QuemCuida.MECANICO.id -> nome.ifBlank { "Mecânico" }
        QuemCuida.CONCESSIONARIA.id -> "Concessionária"
        QuemCuida.EU.id -> "Você mesmo"
        else -> ""
    }
}

/** De que peça é o serviço feito ("freio_ok" também é dos freios). */
fun pecaDoFeito(id: String): String = id.removeSuffix("_ok")

/** O nome do serviço feito, para o histórico. */
fun nomeDoFeito(id: String): String = when (id) {
    "freio" -> "Troca da lona ou pastilha"
    "freio_ok" -> "Conferência dos freios"
    "rodas" -> "Conferência de rodas, direção e suspensão"
    else -> peca(id).servico.registro
}

/** O registro dos serviços [feitos] com [km], e a lista de itens já contando a partir daí. */
fun registrarServico(
    itens: List<ItemRevisao>, feitos: Set<String>, km: Int, valor: Double = 0.0, data: Long = System.currentTimeMillis(),
): Pair<Manutencao, List<ItemRevisao>> {
    val pecas = feitos.map { pecaDoFeito(it) }.toSet()
    val dia = diaDe(data)
    val noPrazo = itens.filter { it.id in pecas && it.saber != Saber.FALTA && (it.faltaKm(km) ?: 0) >= 0 && (it.faltaDias(dia) ?: 0) >= 0 }.map { it.id }
    val naOrdem = itens.flatMap { i -> feitos.filter { pecaDoFeito(it) == i.id } } + feitos.filter { f -> itens.none { it.id == pecaDoFeito(f) } }
    return Manutencao(data, km, naOrdem, valor, noPrazo) to
        itens.map { if (it.id in pecas) it.copy(ultima = km, ultimaData = data, saber = Saber.CERTO, niveis = emptyList()) else it }
}

/** Quantos serviços já foram com quem cuida da moto: "já fez 3 serviços nela". */
fun historicoCom(c: Cuidador, manutencoes: List<Manutencao>): String {
    val n = manutencoes.count { it.quem == c.quem.id && (c.quem != QuemCuida.MECANICO || it.nome.equals(c.chamado, true)) }
    return if (n == 0) "nenhum serviço registrado ainda" else "já fez ${plural(n.toLong(), "serviço", "serviços")} nela"
}

/** O serviço que ainda está na garantia para esta peça, se houver. */
fun naGarantia(id: String, manutencoes: List<Manutencao>, hoje: Long): Manutencao? =
    manutencoes.filter { m -> m.garantia >= hoje && m.itens.any { it != "freio_ok" && pecaDoFeito(it) == id } }.maxByOrNull { it.data }

/** A última vez da peça, perguntada na primeira vez que se usa a revisão. */
enum class QuandoFoi(val texto: String, val detalhe: String, val dias: Int) {
    DIAS("Faz poucos dias", "", 3),
    SEMANAS("Faz umas semanas", "", 21),
    RECENTE("Faz pouco tempo", "uns 2 meses", 45),
    MESES_DO_ANO("Faz uns meses", "perto de meio ano", 170),
    ANO("Faz mais de um ano", "", 420),
    NUNCA("Nunca", "ainda é a que veio na moto", 0),
    SEI("Sei o km", "digitar", 0),
    NAO_LEMBRO("Não lembro", "conferir logo", 0),
}

fun opcoesDeQuando(i: ItemRevisao): List<QuandoFoi> {
    val curto = i.intervalo in 1..2000 || i.intervalo == 0 && i.dias in 1..60
    return buildList {
        if (curto) { add(QuandoFoi.DIAS); add(QuandoFoi.SEMANAS) } else { add(QuandoFoi.RECENTE); add(QuandoFoi.MESES_DO_ANO) }
        if (i.intervalo > 0) { if (!curto && i.id != "freio") add(QuandoFoi.NUNCA); add(QuandoFoi.SEI) } else if (!curto) add(QuandoFoi.ANO)
        add(QuandoFoi.NAO_LEMBRO)
    }
}

/** O item com a última vez contada pela pessoa. O que ela não lembra vence hoje, para conferir logo. */
fun ItemRevisao.contada(q: QuandoFoi, ag: Agenda, kmDigitado: Int = 0): ItemRevisao {
    val ritmo = if (ag.ritmo > 0) ag.ritmo else 30.0
    return when (q) {
        QuandoFoi.NAO_LEMBRO -> copy(ultima = ag.km - intervalo, ultimaData = if (dias > 0) msDoDia(ag.hoje - dias) else 0L, saber = Saber.NAO_LEMBRA)
        QuandoFoi.NUNCA -> copy(ultima = 0, ultimaData = 0L, saber = Saber.CERTO)
        QuandoFoi.SEI -> copy(ultima = kmDigitado, ultimaData = 0L, saber = Saber.CERTO)
        else -> copy(ultima = (ag.km - ritmo * q.dias).toInt().coerceAtLeast(0), ultimaData = msDoDia(ag.hoje - q.dias), saber = Saber.QUASE)
    }
}

// ---------- A estrada: o que vem pela frente ----------

sealed class Marco {
    /** O que já passou da hora. */
    class Agora(val itens: List<ItemRevisao>) : Marco()
    class Viagem(val viagem: ViagemMarcada, val recado: String, val alerta: Boolean) : Marco()
    /** Uma parada de cuidado; o que vence quase junto entra na mesma. */
    class Cuidados(val km: Int, val dia: Long?, val itens: List<ItemRevisao>, val lugar: Lugar) : Marco()
    class Geral(val km: Int, val dia: Long?) : Marco()

    enum class Lugar { NORMAL, ANTES_DA_VIAGEM, NA_VIAGEM, DEPOIS_DA_VIAGEM }
}

/** Quanto dá para adiantar um cuidado para fazer junto com outro. */
private fun ItemRevisao.adianta(): Int = if (intervalo > 0) minOf(500, intervalo / 4) else 0

/**
 * As próximas paradas, em ordem. Faz de conta que o vencido é feito hoje, junta o que vence quase no
 * mesmo km e põe antes da saída o que venceria no meio da viagem.
 */
fun estradaDaRevisao(itens: List<ItemRevisao>, ag: Agenda, revisao: Int?, paradas: Int = 3): List<Marco> {
    val conta = itens.filter { it.id != "calibragem" && it.saber != Saber.FALTA && (it.intervalo > 0 || it.dias > 0) }
    val agora = emOrdem(conta.filter { it.estado(ag.km, ag.hoje) == Estado.AGORA }, ag)
    val proximo = HashMap<String, Int>()
    fun marcar(i: ItemRevisao, km: Int?, dia: Long?) {
        val porKm = if (i.intervalo > 0 && km != null) km + i.intervalo else null
        val porDia = if (i.dias > 0 && dia != null && ag.ritmo > 0) ag.kmDoDia(dia + i.dias) else null
        listOfNotNull(porKm, porDia).minOrNull()?.let { proximo[i.id] = it } ?: proximo.remove(i.id)
    }
    conta.forEach { if (it in agora) marcar(it, ag.km, ag.hoje) else marcar(it, it.ultima, if (it.ultimaData > 0) diaDe(it.ultimaData) else null) }

    val v = ag.viagem
    val lista = mutableListOf<Marco.Cuidados>()
    val antes = mutableSetOf<String>()
    while (lista.size < paradas) {
        val (primeiro, km) = proximo.minByOrNull { it.value }?.toPair() ?: break
        if (revisao != null && km >= revisao) break
        val naViagem = v != null && km > ag.kmNaSaida && km <= ag.kmNaVolta
        val adiantar = naViagem && primeiro !in antes
        val x = if (adiantar) ag.kmNaSaida else km
        val junto = emOrdem(conta.filter { i -> proximo[i.id]?.let { it <= km + i.adianta() || adiantar && it <= ag.kmNaVolta } ?: false }, ag)
        val lugar = when {
            adiantar -> Marco.Lugar.ANTES_DA_VIAGEM
            naViagem -> Marco.Lugar.NA_VIAGEM
            v != null && km > ag.kmNaVolta && (ag.diaDoKm(km) ?: Long.MAX_VALUE) - v.dia <= 15 -> Marco.Lugar.DEPOIS_DA_VIAGEM
            else -> Marco.Lugar.NORMAL
        }
        val dia = if (adiantar) v!!.dia else ag.diaDoKm(x)
        lista += Marco.Cuidados(x, dia, junto, lugar)
        if (adiantar) antes += junto.map { it.id }
        junto.forEach { marcar(it, x, dia) }
    }
    return buildList {
        // Olhar o nível também é para agora, mas não conta como óleo trocado
        val olhar = conta.filter { it.estado(ag.km, ag.hoje) == Estado.OLHAR }
        if (agora.isNotEmpty() || olhar.isNotEmpty()) add(Marco.Agora(agora + olhar))
        val (primeiras, resto) = lista.partition { v != null && it.km <= ag.kmNaSaida }
        addAll(primeiras)
        if (v != null) recadoDaViagem(conta, ag).let { (t, alerta) -> add(Marco.Viagem(v, t, alerta)) }
        addAll(resto)
        if (revisao != null) add(Marco.Geral(revisao, ag.diaDoKm(revisao)))
    }
}

/** O que dizer da viagem: o que vence no caminho ou, se tudo aguenta, quanto ainda sobra na volta. */
fun recadoDaViagem(itens: List<ItemRevisao>, ag: Agenda): Pair<String, Boolean> {
    val noCaminho = emOrdem(itens.filter { it.venceNaViagem(ag) }, ag)
    if (noCaminho.isNotEmpty()) {
        return "Vence no caminho: ${noCaminho.joinToString(" e ") { it.servico.fazer.replaceFirstChar(Char::lowercase) }}. Faça antes de sair." to true
    }
    val (item, sobra) = itens.filter { it.intervalo > 0 && it.saber != Saber.FALTA && it.id != "calibragem" }
        .map { it to (if (it.estado(ag.km, ag.hoje) == Estado.AGORA) ag.km else it.ultima) + it.intervalo - ag.kmNaVolta }
        .minByOrNull { it.second } ?: return "Boa viagem!" to false
    if (sobra < 0) return "Não aguenta a viagem toda: ${item.servico.fazer.replaceFirstChar(Char::lowercase)} no caminho." to true
    val oque = item.servico.oque.replaceFirstChar(Char::uppercase)
    val varios = oque.startsWith("Os ") || oque.startsWith("As ")
    return "$oque ${if (varios) "aguentam" else "aguenta"} e ${if (sobra == 1) "sobra" else "sobram"} ${fmtInt(sobra)}\u00A0km." to false
}

// ---------- A revisão geral ----------

const val REVISAO_CADA = 6000
/** A primeira revisão de uma moto nova vem cedo, em quase todas as marcas. */
const val PRIMEIRA_REVISAO = 1000

/** A revisão geral que já passou, quando a pessoa começa a usar: a dos 6.000, para quem está com 7.302 km. */
fun revisaoPassada(km: Int, cada: Int): Int = if (km < PRIMEIRA_REVISAO) 0 else maxOf(PRIMEIRA_REVISAO, km / cada.coerceAtLeast(1) * cada)

/** A que vem depois da [feita]: a dos 1.000 na moto nova, e daí em diante de [cada] em [cada] km. */
fun proximaRevisao(feita: Int, cada: Int): Int = if (feita < minOf(PRIMEIRA_REVISAO, cada)) minOf(PRIMEIRA_REVISAO, cada) else (feita / cada + 1) * cada

/** Fez a revisão [alvo] com [km]: qual fica sendo a última. Quem deixou passar mais de uma não fica devendo todas. */
fun revisaoFeita(alvo: Int, km: Int, cada: Int): Int = maxOf(alvo, revisaoPassada(km, cada))

/** Uma linha da lista da revisão. [pedir] é a frase da mensagem, quando ela é diferente da lista. */
class Pedido(val id: String, val fazer: String, val detalhe: String, val marcado: Boolean, val pedir: String = fazer)

/** O que entra na revisão [alvo]: o que vence até ela (com 10% de folga) vem marcado; o resto fica à mão. */
fun pedidosDaRevisao(itens: List<ItemRevisao>, alvo: Int, cada: Int, ag: Agenda, perfil: PerfilMoto): List<Pedido> {
    val limite = alvo + cada / 10
    val dia = ag.diaDoKm(alvo)
    val pecas = itens.filter { it.id != "calibragem" }.map { i ->
        val porKm = i.intervalo > 0 && i.ultima + i.intervalo <= limite
        val porDia = i.dias > 0 && i.ultimaData > 0 && dia != null && diaDe(i.ultimaData) + i.dias <= dia + 30
        // Freio e corrente se olham em toda revisão, mesmo fora do prazo deles
        val entra = porKm || porDia || i.saber == Saber.FALTA || i.saber == Saber.NAO_LEMBRA || i.id == "freio" || i.id == "corrente"
        val detalhe = when {
            !entra && i.intervalo > 0 -> "só aos ${fmtInt(i.ultima + i.intervalo)} km"
            !entra && i.dias > 0 && i.ultimaData > 0 -> "só em ${quando(diaDe(i.ultimaData) + i.dias, ag.hoje)}"
            i.nota.isNotBlank() -> i.nota
            i.id == "freio" -> oqueTrocaNoFreio(perfil).split(" e ").joinToString(" e ") { it.removePrefix("a ") }
            i.id == "corrente" -> "limpar, lubrificar e ver a folga"
            else -> i.prazoPorExtenso()
        }
        Pedido(i.id, i.servico.fazer, detalhe, entra)
    }
    val extras = buildList {
        if (itens.none { it.id == "valvula" }) add(Pedido("valvula", "Folga das válvulas", "conferir", true, "Conferir a folga das válvulas"))
        add(Pedido("rodas", "Rodas, direção e suspensão", "conferir as folgas", true, "Conferir rodas, direção e suspensão"))
    }
    return pecas.filter { it.marcado } + extras + pecas.filter { !it.marcado }
}

/** Os serviços da lista marcada. Na revisão, os freios são olhados. */
fun feitosDaRevisao(marcados: Collection<String>): Set<String> = marcados.map { if (it == "freio") "freio_ok" else it }.toSet()

private fun nomeDaMoto(modelo: String) = if (modelo.isBlank() || modelo == "Minha moto") "moto" else modelo.trim()

private fun oi(c: Cuidador) = if (c.quem == QuemCuida.MECANICO && c.chamado.isNotEmpty()) "Oi, ${c.chamado}!" else "Oi!"

/** O aviso de viagem perto, que dá pressa: vazio quando não tem nenhuma nos próximos 20 dias. */
private fun avisoDeViagem(ag: Agenda): String = ag.viagem?.takeIf { it.dia - ag.hoje in 0..20 }?.let {
    val d = LocalDate.ofEpochDay(it.dia)
    "Vou viajar ${if (it.dia == ag.hoje) "hoje" else "no dia %02d/%02d".format(d.dayOfMonth, d.monthValue)} e queria a moto pronta antes.\n\n"
} ?: ""

/**
 * A mensagem pronta para o mecânico. A pessoa confere e muda antes de mandar. A viagem só entra como pressa
 * se a revisão dos [alvo] km cai antes dela ou logo depois: a que vence daqui a meses não é para já.
 */
fun mensagemDaRevisao(c: Cuidador, modelo: String, ag: Agenda, pedidos: List<Pedido>, alvo: Int): String = buildString {
    append("${oi(c)} Quero marcar a revisão da ${nomeDaMoto(modelo)}.\n\nEla está com ${fmtInt(ag.km)} km. A lista:\n")
    pedidos.forEach { p ->
        // Só vai entre parênteses o que a pessoa anotou do manual ("10W-30, 0,8 L")
        val nota = p.detalhe.takeIf { d -> d.any(Char::isDigit) && !d.startsWith("a cada") && !d.startsWith("só ") }
        append("• ${p.pedir}" + (if (nota != null) " ($nota)" else "") + "\n")
    }
    append("\n${if (alvo <= ag.kmNaVolta + 500) avisoDeViagem(ag) else ""}Quanto fica, e que dia você tem?")
}

/** A mensagem de um serviço só: "Preciso trocar a vela". [oque] começa com o verbo. */
fun mensagemDeServico(c: Cuidador, modelo: String, ag: Agenda, oque: String): String =
    "${oi(c)} Preciso ${oque.replaceFirstChar(Char::lowercase)} da ${nomeDaMoto(modelo)}, que está com ${fmtInt(ag.km)} km.\n\n${avisoDeViagem(ag)}Quanto fica, e que dia você tem?"

/** A mensagem do que não passou na conferência antes de viajar. */
fun mensagemDaConferencia(c: Cuidador, modelo: String, ag: Agenda, faltas: List<String>): String =
    "${oi(c)} Conferi a ${nomeDaMoto(modelo)} e preciso de uma olhada nisto:\n" + faltas.joinToString("") { "• $it\n" } + "\n${avisoDeViagem(ag)}Que dia você tem?"

// ---------- Conferir a moto antes da viagem ----------

/** Um passo da conferência. [peca] é o desenho e o lugar da moto que acende. */
class Passo(val id: String, val peca: String, val titulo: String, val texto: String, val extra: Pair<String, String>? = null, val pronto: String)

/** Os passos para esta moto: só entra o que ela tem. */
fun passosDaConferencia(p: PerfilMoto, cal: Calibragem): List<Passo> = buildList {
    add(Passo("oleo", "oleo", "Óleo no nível", "Moto em pé, no plano, uns 5 minutos depois de desligar. Entre o mínimo e o máximo.", null, "no nível"))
    add(
        Passo(
            "pneus", "calibragem", "Calibre os pneus", if (cal.anotada) "Com os pneus frios, em libras (psi)." else "Com os pneus frios. A pressão certa está no manual e no adesivo da moto.",
            "Olhe os sulcos" to "Se a borracha gastou até a marca do TWI, troque antes de viajar.", if (cal.anotada) "${cal.frente} na frente, ${cal.tras} atrás" else "calibrados",
        ),
    )
    when (p.transmissao) {
        Transmissao.CORRENTE -> add(Passo("corrente", "corrente", "Corrente lubrificada", "Olhe a folga no meio dela e veja se nenhum elo está preso.", null, "lubrificada"))
        Transmissao.CORREIA -> add(Passo("correia", "correia", "Transmissão sem tranco", "Saia devagar e sinta: não pode tremer nem patinar.", null, "sem tranco"))
        Transmissao.CARDA -> add(Passo("oleo_carda", "oleo_carda", "Cardã sem vazamento", "Olhe a roda de trás e o chão embaixo dela.", null, "sem vazamento"))
    }
    add(
        Passo(
            "freio", "freio", "Os dois freios seguram", "Aperte o da frente, depois o de trás, e tente empurrar a moto.",
            if (p.temDisco) "Olhe o fluido" to "O nível fica entre o mínimo e o máximo do reservatório." else null, "segurando",
        ),
    )
    add(Passo("comandos", "comandos", "Acelerador volta sozinho", if (p.manete) "Gire e solte. Na embreagem, confira a folga do manete." else "Gire e solte, com o guidão reto e virado.", null, "volta sozinho"))
    add(Passo("luzes", "farol", "Luzes e buzina", "Farol alto e baixo, setas, luz de freio e buzina.", null, "funcionando"))
    if (p.radiador) add(Passo("radiador", "radiador", "Líquido do radiador", "Com o motor frio, entre o mínimo e o máximo do reservatório.", null, "no nível"))
    add(Passo("gasolina", "gasolina", "Tanque cheio", "E a tampa bem fechada. Documentos e ferramentas na bagagem.", null, "tanque cheio"))
}

// ---------- Consumo ----------

/**
 * Aviso de piora no consumo: o último trecho medido ficou 15% ou mais abaixo
 * da média dos anteriores. Precisa de pelo menos 3 trechos.
 */
fun pioraNoConsumo(lista: List<Abastecimento>): Double? {
    val t = trechos(lista)
    if (t.size < 3) return null
    val ultimo = t.last().consumo
    val anteriores = t.dropLast(1).takeLast(4)
    val media = anteriores.sumOf { it.km } / anteriores.sumOf { it.litros }
    val queda = 1 - ultimo / media
    return if (queda >= 0.15) queda else null
}
