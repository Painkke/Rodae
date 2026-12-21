package com.painkke.rodae

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LeituraTest {
    private fun bomba(texto: String, total: Double, litros: Double, preco: Double) {
        val l = lerBomba(texto)
        assertEquals(total, l.total!!, 0.001)
        assertEquals(litros, l.litros!!, 0.0001)
        assertEquals(preco, l.preco!!, 0.001)
    }

    @Test fun bombaComPontos() = bomba("LADO B\n25.00\n3.883\nPREÇO POR LITRO\n6.44\nGASOLINA\n6", 25.0, 3.883, 6.44)

    @Test fun bombaSemPontos() = bomba("LADO B\n2500\n3883\nPRECO POR LITRO\n644\n2027\nG\nGASOLINA", 25.0, 3.883, 6.44)

    @Test fun bombaComLetrasTrocadas() = bomba("25.OO\n3.8B3\n6.44", 25.0, 3.883, 6.44)

    @Test fun bombaComLixoEmVolta() =
        bomba("Verificação Subsequente N 0.035.820-0 2027\nLADO B 25.00 3.883\n6.44\n1 2 3\n4 5 6\n7 8 9", 25.0, 3.883, 6.44)

    @Test fun bombaIlegivel() {
        val l = lerBomba("LADO B GASOLINA")
        assertNull(l.total); assertNull(l.litros)
    }

    @Test fun hodometroMecanico() = assertEquals(7302, lerHodometro("N\n40\n60\n20\n80\n073026\n100\nkm/h", 7242))

    @Test fun hodometroComEspacos() = assertEquals(7302, lerHodometro("0 7 3 0 2 6\nkm/h", 7242))

    @Test fun hodometroComLetraO() = assertEquals(7302, lerHodometro("O73O26", 7242))

    @Test fun hodometroSemHistorico() = assertEquals(73026, lerHodometro("073026", 0))
}
