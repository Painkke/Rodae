package com.painkke.rodae

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.draw.drawBehind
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

val Navy = Color(0xFF1B2238)
val Orange = Color(0xFFF2722B)
val DarkOrange = Color(0xFFC9521A)
val Yellow = Color(0xFFFFC94A)
val Green = Color(0xFF2E9E6A)
val Cream = Color(0xFFFFF4DC)
val Gold = Color(0xFFB8871A)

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
val Fundo: Color get() = if (Tema.escuro) Color(0xFF12182A) else Cream
val CartaoFundo: Color get() = if (Tema.escuro) Color(0xFF1F2740) else Color.White
val Tinta: Color get() = if (Tema.escuro) Color(0xFFF3E9D2) else Navy
val Borda: Color get() = if (Tema.escuro) Color(0xFF6B7590) else Navy
val Sombra: Color get() = if (Tema.escuro) Color(0xFF05070D) else Navy
val AvisoFundo: Color get() = if (Tema.escuro) Color(0xFF3A2418) else Color(0xFFFFE7D6)
val Apagado: Color get() = if (Tema.escuro) Color(0xFF2A3045) else Color(0xFFEDEAE2)
val Slate: Color get() = if (Tema.escuro) Color(0xFFA9B2C6) else Color(0xFF4A5468)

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
    'k' to Navy, 'o' to Orange, 'O' to DarkOrange, 'y' to Yellow,
    'g' to Color(0xFF8A93A6), 'G' to Color(0xFF4A5468), 'w' to Cream,
    'p' to Color(0xFFE8B931), 'P' to Color(0xFFB8871A), 'R' to Color(0xFFB23A1E),
    'r' to Color(0xFF3B4256), 'e' to Green, 'E' to Color(0xFF1E7A50),
    'b' to Color(0xFF2B6CB0), 'B' to Color(0xFF1E3A6E), 'x' to Color(0xFFC0392B),
    'K' to Color(0xFF111111), 'W' to Color(0xFFFFFFFF), 'L' to Color(0xFFC9CED8),
    'M' to Color(0xFF6B4A2B), 'v' to Color(0xFF7A2E8E), 'c' to Color(0xFF3FA7C9),
)

val MOTO = listOf(
    "..............kkk.......",
    ".............kGGk.......",
    "..............kk........",
    "........kkkkkkokk.......",
    ".......koooooooOoky.....",
    "..kkkkkoooooooooOkk.....",
    ".kGGGGkkOOOOOOOkkGk.....",
    "..kkkkk.kkGGGkk.kk......",
    "...kkkk...kGk...kkkk....",
    "..kgggk...kkk..kgggk....",
    ".kg.k.gk......kg.k.gk...",
    ".kgkGkgk......kgkGkgk...",
    ".kg.k.gk......kg.k.gk...",
    "..kgggk........kgggk....",
    "...kkk..........kkk.....",
)

val ICON_HOME = listOf("....k....", "...kkk...", "..kk.kk..", ".kk...kk.", "kkkkkkkkk", ".k.....k.", ".k.kkk.k.", ".k.k.k.k.", ".kkkkkkk.")
val ICON_MOTO = listOf(".....kk..", "......k..", "..kkkkk..", ".kkkkkkk.", "kk.....kk", "k.k...k.k", "k.k...k.k", ".k.....k.", ".........")
val ICON_FUEL = listOf("kkkkk....", "k...k.k..", "k...k..k.", "kkkkk..k.", "kkkkkk.k.", "kkkkk.kk.", "kkkkk.k..", "kkkkk....", "kkkkkk...")
val ICON_WRENCH = listOf("......kk.", ".....k..k", ".....k.k.", "....kkk..", "...kkk...", "..kkk....", ".kkk.....", "kkk......", "kk.......")
val ICON_TROPHY = listOf("kkkkkkkkk", "k.kkkkk.k", "k.kkkkk.k", ".kkkkkkk.", "..kkkkk..", "...kkk...", "....k....", "...kkk...", "..kkkkk..")
val ICON_CHECK = listOf("kkkkkkkkk", "k.......k", "k......kk", "k.....k.k", "kk...k..k", "k.k.k...k", "k..k....k", "k.......k", "kkkkkkkkk")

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

val ICON_PIN = listOf("..kkkkk..", ".kkkkkkk.", "kkk...kkk", "kkk...kkk", ".kkkkkkk.", "..kkkkk..", "...kkk...", "....k....", "....k....")
val ICON_MAIS = listOf(".........", "kk..kk..k", "kk..kk..k", ".........", ".........", "kk..kk..k", "kk..kk..k", ".........", ".........")

val ICON_DROP = listOf("....k....", "...kkk...", "...kkk...", "..kkkkk..", ".kkkkkkk.", ".kkkkkkk.", ".kkkkkkk.", "..kkkkk..", "...kkk...")

/** Desenha um sprite a partir de linhas de texto: cada letra é um pixel colorido. */
@Composable
fun PixelSprite(rows: List<String>, pixelSize: Dp, tint: Color? = null, cinza: Boolean = false, extra: Map<Char, Color> = emptyMap()) {
    val w = rows.maxOf { it.length }
    val h = rows.size
    Canvas(Modifier.size(pixelSize * w, pixelSize * h)) {
        val p = pixelSize.toPx()
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, c ->
                if (c != '.') {
                    var color = tint ?: extra[c] ?: PALETTE[c] ?: Navy
                    if (cinza) {
                        val lum = 0.3f * color.red + 0.59f * color.green + 0.11f * color.blue
                        val v = 0.45f + lum * 0.45f
                        color = Color(v, v, v)
                    }
                    drawRect(color, Offset(x * p, y * p), Size(p + 0.5f, p + 0.5f))
                }
            }
        }
    }
}

/** Cartão com borda grossa e sombra deslocada, estilo pixel. */
@Composable
fun PixelCard(
    modifier: Modifier = Modifier,
    bg: Color = CartaoFundo,
    shadow: Color = Sombra,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .padding(end = 4.dp, bottom = 4.dp)
            .drawBehind {
                val o = 4.dp.toPx()
                drawRect(shadow, Offset(o, o), size)
            }
            .background(bg)
            .border(3.dp, Borda)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun PixelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    bg: Color = Orange,
    icon: List<String>? = null,
    enabled: Boolean = true,
) {
    val cinza = Color(0xFFC3CADB)
    Box(
        modifier
            .fillMaxWidth()
            .padding(end = 4.dp, bottom = 4.dp)
            .drawBehind {
                // Sombra só quando dá para apertar: desligado, o botão parece "afundado".
                if (enabled) {
                    val o = 4.dp.toPx()
                    drawRect(Navy, Offset(o, o), size)
                }
            }
            .background(if (enabled) bg else Apagado)
            .border(3.dp, if (enabled) Navy else cinza)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = if (Tema.grande) 64.dp else 52.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val tinta = if (enabled) textoSobre(bg) else Slate
            if (icon != null) PixelSprite(icon, 2.dp, tinta)
            Text(text, style = pixel(18, tinta))
        }
    }
}

/** Barra de progresso quadrada. fraction de 0 a 1. */
@Composable
fun PixelBar(fraction: Float, color: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(16.dp)
            .border(2.dp, Borda)
            .background(Fundo)
            .padding(2.dp)
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .background(color)
        )
    }
}
