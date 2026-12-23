package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Test

class IconesTest {
    private val todos = mapOf(
        "bomba" to IC_BOMBA, "chave" to IC_CHAVE, "lista" to IC_LISTA, "oleo" to IC_OLEO, "corrente" to IC_CORRENTE, "pneu" to IC_PNEU,
        "freio" to IC_FREIO, "doc" to IC_DOC, "chuva" to IC_CHUVA, "sol" to IC_SOL, "cama" to IC_CAMA, "cafe" to IC_CAFE, "galao" to IC_GALAO,
        "chegada" to IC_CHEGADA, "casa" to IC_CASA, "mapa" to IC_MAPA, "mais" to IC_MAIS, "terra" to IC_TERRA, "trofeu" to IC_TROFEU,
        "sino" to IC_SINO, "capacete" to IC_CAPACETE, "moto" to IC_MOTO, "alerta" to IC_ALERTA, "gravar" to IC_GRAVAR, "seta" to IC_SETA,
        "camera" to IC_CAMERA, "diario" to IC_DIARIO, "cruz" to IC_CRUZ, "escudo" to IC_ESCUDO, "grafico" to IC_GRAFICO, "carimbo" to IC_CARIMBO,
        "ajustes" to IC_AJUSTES, "enviar" to IC_ENVIAR, "vela" to IC_VELA, "filtro" to IC_FILTRO, "lua" to IC_LUA, "telefone" to IC_TELEFONE,
    )

    @Test fun todosTem16Por16() = todos.forEach { (nome, l) ->
        assertEquals(nome, 16, l.size)
        l.forEach { assertEquals(nome, 16, it.length) }
    }

    @Test fun figurasDoMapaSaoRetangulos() = listOf(FIG_CIDADE, FIG_VILA, FIG_PINO, FIG_CAMA, FIG_CHEGADA, FIG_GARAGEM).forEach { f ->
        assertEquals(1, f.map { it.length }.distinct().size)
    }
}
