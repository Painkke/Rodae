package com.painkke.rodae

import java.text.Normalizer

/** Os 16 municípios do Amapá, para o passaporte, o desafio e o mapa em pixel. */
val MUNICIPIOS_AP = listOf(
    "Macapá", "Santana", "Mazagão", "Porto Grande", "Ferreira Gomes", "Tartarugalzinho",
    "Amapá", "Calçoene", "Oiapoque", "Pedra Branca do Amapari", "Serra do Navio",
    "Laranjal do Jari", "Vitória do Jari", "Itaubal", "Cutias", "Pracuúba",
)

/** "Pracuúba" -> "pracuuba": para comparar nomes sem acento e maiúscula. */
fun semAcento(s: String): String =
    Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}"), "").lowercase().trim()

/** Quais dos 16 municípios do Amapá já foram carimbados. */
fun municipiosApVisitados(carimbos: Map<String, Long>): Set<String> {
    val doAp = carimbos.keys.filter { it.endsWith("/AP") }.map { semAcento(it.substringBefore("/")) }.toSet()
    return MUNICIPIOS_AP.filter { semAcento(it) in doAp }.toSet()
}
