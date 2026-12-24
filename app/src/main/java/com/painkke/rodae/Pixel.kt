package com.painkke.rodae

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Navy = Color(0xFF15202E)
val Orange = Color(0xFFF2722B)
val Yellow = Color(0xFFFFC94A)
val Cream = Color(0xFFFFF6DF)
val Gold = Color(0xFFB8871A)
/** Papel das plaquinhas e pranchetas: claro também no modo noturno, com letra escura. */
val PapelClaro = Color(0xFFFFF6DF)

/**
 * Aparência escolhida pela pessoa. Como são estados do Compose, a tela muda na hora.
 * modo: "auto" (segue o celular), "claro" ou "escuro". grande: letras e botões maiores.
 */
object Tema {
    var modo by mutableStateOf("claro")
    var sistemaEscuro by mutableStateOf(false)
    var grande by mutableStateOf(false)
    val escuro: Boolean get() = when (modo) { "escuro" -> true; "claro" -> false; else -> sistemaEscuro }
    val escala: Float get() = if (grande) 1.18f else 1f
}

/** Cores que mudam com o modo noturno. */
val Fundo: Color get() = if (Tema.escuro) Color(0xFF121A28) else Color(0xFFFBF6E9)
val CartaoFundo: Color get() = if (Tema.escuro) Color(0xFF1D2740) else Color.White
/** Fundo dos botões de segunda importância. */
val Areia: Color get() = if (Tema.escuro) Color(0xFF26354B) else Color(0xFFEFE6D0)
/** Papel da prancheta: à noite ele escurece para não ofuscar. */
val Papel: Color get() = if (Tema.escuro) Color(0xFF1D2740) else Color(0xFFFFF6DF)
val Madeira: Color get() = if (Tema.escuro) Color(0xFF4A3322) else Color(0xFF8A5A34)
val Tinta: Color get() = if (Tema.escuro) Color(0xFFFBF1DA) else Color(0xFF1B2636)
val Borda: Color get() = if (Tema.escuro) Color(0xFF3A4A63) else Color(0xFFD6C8A4)
val Sombra: Color get() = if (Tema.escuro) Color(0xFF05070D) else Navy
/** Cartão escuro de destaque (texto creme e amarelo), que aparece também no fundo da noite. */
val CartaoEscuro: Color get() = if (Tema.escuro) Color(0xFF223049) else Navy
val AvisoFundo: Color get() = if (Tema.escuro) Color(0xFF3A2418) else Color(0xFFFFE7D6)
val Apagado: Color get() = if (Tema.escuro) Color(0xFF222D42) else Color(0xFFEDE6D6)
val Slate: Color get() = if (Tema.escuro) Color(0xFFB4C0D1) else Color(0xFF4C5A6B)
/** Laranja de texto e links: escuro no claro, claro no escuro, para dar para ler. */
val DarkOrange: Color get() = if (Tema.escuro) Color(0xFFFF9D5C) else Color(0xFFA63F0E)
val Green: Color get() = if (Tema.escuro) Color(0xFF5FD39A) else Color(0xFF1A6F48)

/** Cor de texto que dá para ler em cima do fundo: azul-escuro no claro, creme no escuro. */
fun textoSobre(fundo: Color): Color = if (fundo.luminance() < 0.2f) Cream else Navy

/** Letra pixel: só na marca RODAÊ, nas medalhas e nos carimbos do passaporte. */
val PixelFont = FontFamily(Font(R.font.pixelify_sans))

/** Barlow: inspirada nas placas de estrada. Texto, números e botões do app inteiro. */
val Barlow = FontFamily(
    Font(R.font.barlow_regular, FontWeight.Normal),
    Font(R.font.barlow_medium, FontWeight.Medium),
    Font(R.font.barlow_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_bold, FontWeight.Bold),
)

/** Barlow Condensed: títulos e números grandes (km, horas, preços). */
val BarlowCondensed = FontFamily(
    Font(R.font.barlow_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.barlow_condensed_bold, FontWeight.Bold),
)

/** Títulos e números de destaque. (O nome "pixel" ficou da primeira versão do app.) */
fun pixel(size: Int, color: Color = Tinta) =
    TextStyle(fontFamily = BarlowCondensed, fontWeight = FontWeight.Bold, fontSize = (size * 1.1f * Tema.escala).sp, color = color)

/** A marca RODAÊ e os carimbos: letra pixel. */
fun marca(size: Int, color: Color = Tinta) = TextStyle(fontFamily = PixelFont, fontSize = (size * Tema.escala).sp, color = color)

fun body(size: Int = 15, color: Color = Tinta, peso: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Barlow, fontWeight = peso, fontSize = (size * 1.05f * Tema.escala).sp, color = color)

/** Paleta dos sprites: cada letra é uma cor. Também usada para converter a foto da moto. */
val PALETTE = mapOf(
    'k' to Navy, 'o' to Orange, 'O' to Color(0xFFC9521A), 'y' to Yellow,
    'g' to Color(0xFF8A93A6), 'G' to Color(0xFF4A5468), 'w' to Color(0xFFFFF4DC),
    'p' to Color(0xFFE8B931), 'P' to Color(0xFFB8871A), 'R' to Color(0xFFB23A1E),
    'r' to Color(0xFF3B4256), 'e' to Color(0xFF2E9E6A), 'E' to Color(0xFF1E7A50),
    'b' to Color(0xFF2B6CB0), 'B' to Color(0xFF1E3A6E), 'x' to Color(0xFFC0392B),
    'K' to Color(0xFF111111), 'W' to Color(0xFFFFFFFF), 'L' to Color(0xFFC9CED8),
    'M' to Color(0xFF6B4A2B), 'v' to Color(0xFF7A2E8E), 'c' to Color(0xFF3FA7C9),
)

/** Medalha das conquistas (estrela). Bloqueada aparece em cinza; de aviso, em laranja. */
val MEDALHA = listOf(
    "....kkkkkkkkkk....",
    "..kkppppppppppkk..",
    ".kppPPPPPPPPPPppk.",
    ".kpPPPPPPwwPPPPpk.",
    "kpPPPPPPwwwPPPPPpk",
    "kpPPPPPwwwwPPPPPpk",
    "kpPwwwwwwwwwwwwPpk",
    "kpPPwwwwwwwwwwPPpk",
    "kpPPPwwwwwwwwPPPpk",
    "kpPPPPwwwwwwPPPPpk",
    "kpPPPwwwPPwwwPPPpk",
    "kpPPPwwPPPPwwPPPpk",
    ".kpPPPPPPPPPPPPpk.",
    ".kppPPPPPPPPPPppk.",
    "..kkppppppppppkk..",
    "....kkkkkkkkkk....",
    ".....RRk..koo.....",
    "....RRRk..kooo....",
    "....RRk....kooo...",
)

/** Desenha um sprite a partir de linhas de texto: cada letra é um pixel colorido. */
@Composable
fun PixelSprite(rows: List<String>, pixelSize: Dp, tint: Color? = null, cinza: Boolean = false, extra: Map<Char, Color> = emptyMap()) {
    val w = rows.maxOf { it.length }
    val h = rows.size
    Canvas(Modifier.size(pixelSize * w, pixelSize * h)) {
        val p = Math.round(pixelSize.toPx()).coerceAtLeast(1).toFloat()
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, c ->
                if (c != '.') {
                    var color = tint ?: extra[c] ?: PALETTE[c] ?: Navy
                    if (cinza) {
                        val lum = 0.3f * color.red + 0.59f * color.green + 0.11f * color.blue
                        val v = 0.45f + lum * 0.45f
                        color = Color(v, v, v)
                    }
                    drawRect(color, Offset(x * p, y * p), Size(p, p))
                }
            }
        }
    }
}

/** Cartão com cantos de pixel. */
@Composable
fun PixelCard(modifier: Modifier = Modifier, bg: Color = CartaoFundo, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().background(bg, FormaPixel).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

/** Botão do app. Laranja é a ação principal da tela; as outras usam [Areia]. */
@Composable
fun PixelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    bg: Color = Orange,
    icon: List<String>? = null,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(FormaPixel)
            .background(if (enabled) bg else Apagado)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = if (Tema.grande) 64.dp else 54.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val tinta = if (enabled) textoSobre(bg) else Slate
            if (icon != null) Icone(icon, tinta, 28.dp)
            Text(text, style = body(17, tinta, if (bg == Orange) FontWeight.Bold else FontWeight.SemiBold), textAlign = TextAlign.Center)
        }
    }
}

/** Barra de gomos. [fraction] de 0 a 1. */
@Composable
fun PixelBar(fraction: Float, color: Color, modifier: Modifier = Modifier.fillMaxWidth(), altura: Dp = 14.dp) {
    val vazio = if (Tema.escuro) Color(0xFF33425A) else Color(0xFFDDD2B8)
    Canvas(modifier.height(altura)) {
        val g = 8.dp.toPx().toInt().toFloat()
        val v = 2.dp.toPx().toInt().coerceAtLeast(1).toFloat()
        val n = ((size.width + v) / (g + v)).toInt().coerceAtLeast(1)
        val f = fraction.coerceIn(0f, 1f)
        val cheios = if (f <= 0f) 0 else Math.round(f * n).coerceAtLeast(1)
        for (i in 0 until n) drawRect(if (i < cheios) color else vazio, Offset(i * (g + v), 0f), Size(g, size.height))
    }
}
