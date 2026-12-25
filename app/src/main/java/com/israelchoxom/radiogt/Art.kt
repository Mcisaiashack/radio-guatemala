package com.israelchoxom.radiogt

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.ContentScale
import coil.compose.AsyncImage

val Ink = Color(0xFF120E26)
val CardBg = Color(0xFF1E1840)
val Gold = Color(0xFFF2B632)
val Quetzal = Color(0xFF1FA67A)
val Huipil = Color(0xFFD7263D)
val Turq = Color(0xFF2EC4B6)
val Magenta = Color(0xFFC2185B)

private val Palettes = listOf(
    Quetzal to Color(0xFF0B6E5B), Huipil to Color(0xFF7A1530), Gold to Color(0xFFE0752A), Turq to Color(0xFF1B5E9E),
    Magenta to Color(0xFF4A1A7A), Color(0xFF8E5BE8) to Color(0xFF2B2A8A), Color(0xFFFF7A59) to Color(0xFFB0236B),
    Color(0xFF5ED38B) to Color(0xFF14707A),
)

/** Cada emisora tiene siempre los mismos colores, derivados de su nombre. */
fun pal(name: String) = Palettes[(name.hashCode() and 0x7fffffff) % Palettes.size]

private fun DrawScope.cone(cx: Float, baseY: Float, topW: Float, hgt: Float, baseW: Float, color: Color) {
    val p = Path().apply {
        moveTo(cx - baseW / 2, baseY)
        quadraticBezierTo(cx - topW * 1.6f, baseY - hgt * 0.35f, cx - topW / 2, baseY - hgt)
        lineTo(cx + topW / 2, baseY - hgt)
        quadraticBezierTo(cx + topW * 1.6f, baseY - hgt * 0.35f, cx + baseW / 2, baseY)
        close()
    }
    drawPath(p, color)
}

/** Amanecer sobre los volcanes de Antigua y el lago, con ondas de radio saliendo del sol. */
@Composable
fun Skyline(modifier: Modifier = Modifier) {
    val t by rememberInfiniteTransition(label = "waves").animateFloat(
        0f, 1f, infiniteRepeatable(tween(3600, easing = LinearEasing)), label = "p"
    )
    Canvas(modifier) {
        val w = size.width; val h = size.height
        drawRect(Brush.verticalGradient(listOf(Color(0xFF120E26), Color(0xFF3A1C5E), Magenta, Color(0xFFFFA24C)), 0f, h * 0.8f))
        for (i in 0 until 42) {
            val x = (i * 97 % 100) / 100f * w
            val y = (i * 53 % 50) / 100f * h
            drawCircle(Color.White.copy(alpha = 0.35f + (i % 4) * 0.12f), (0.8f + i % 3 * 0.5f) * density, Offset(x, y))
        }
        val sun = Offset(w * 0.74f, h * 0.60f)
        drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = 0.6f), Color.Transparent), sun, h * 0.5f), h * 0.5f, sun)
        for (k in 0..2) {
            val p = (t + k / 3f) % 1f
            drawCircle(Color.White.copy(alpha = (1 - p) * 0.55f), h * 0.12f + p * h * 0.5f, sun, style = Stroke(1.6f * density))
        }
        drawCircle(Gold, h * 0.12f, sun)
        val base = h * 0.80f
        cone(w * 0.20f, base, w * 0.06f, h * 0.40f, w * 0.55f, Color(0xFF4B2A7A))   // Acatenango
        cone(w * 0.42f, base, w * 0.035f, h * 0.47f, w * 0.40f, Color(0xFF3A2468))  // Fuego
        for (i in 0..3) drawCircle(                                                   // humo del Fuego
            Color.White.copy(alpha = 0.28f - i * 0.05f), h * 0.035f * (1 + i * 0.45f),
            Offset(w * 0.42f + i * w * 0.035f, base - h * 0.47f - i * h * 0.06f)
        )
        cone(w * 0.84f, base, w * 0.05f, h * 0.38f, w * 0.62f, Color(0xFF2A1F54))   // Agua
        drawRect(Brush.verticalGradient(listOf(Turq.copy(alpha = 0.55f), Color(0xFF0B3B55)), base, base + h * 0.1f), Offset(0f, base), Size(w, h * 0.1f))
        for (i in 0..5) drawLine(
            Color.White.copy(alpha = 0.18f), Offset(w * (0.1f + i * 0.15f), base + h * (0.02f + i % 3 * 0.025f)),
            Offset(w * (0.2f + i * 0.15f), base + h * (0.02f + i % 3 * 0.025f)), 1.5f * density
        )
        val hills = Path().apply {
            moveTo(0f, h); lineTo(0f, h * 0.9f)
            cubicTo(w * 0.25f, h * 0.82f, w * 0.5f, h * 0.99f, w * 0.75f, h * 0.89f)
            cubicTo(w * 0.88f, h * 0.84f, w * 0.95f, h * 0.9f, w, h * 0.87f)
            lineTo(w, h); close()
        }
        drawPath(hills, Brush.verticalGradient(listOf(Color(0xFF0E5A4A), Ink), h * 0.82f, h))
    }
}

/** Franja inspirada en el tejido de los huipiles: rombos de colores. */
@Composable
fun HuipilBand(modifier: Modifier = Modifier) {
    val cols = listOf(Huipil, Gold, Turq, Magenta, Quetzal)
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val s = size.height
        var x = 0f; var i = 0
        while (x < size.width) {
            drawPath(Path().apply {
                moveTo(x + s / 2, 0f); lineTo(x + s, s / 2); lineTo(x + s / 2, s); lineTo(x, s / 2); close()
            }, cols[i % cols.size])
            drawCircle(Ink, s * 0.12f, Offset(x + s / 2, s / 2))
            x += s; i++
        }
    }
}

private fun freqOf(n: String) =
    Regex("""\d{2,3}[.,]\d""").find(n)?.value?.replace(',', '.') ?: Regex("""\b\d{2,3}\b""").find(n)?.value

private fun initials(n: String) =
    n.split(' ').filter { it.firstOrNull()?.isLetter() == true }.take(2).joinToString("") { it.take(1).uppercase() }

/** Carátula única de cada emisora: degradado propio, rombos mayas y su frecuencia (o iniciales). */
@Composable
fun Cover(s: Station, d: Dp, modifier: Modifier = Modifier) {
    val (a, b) = pal(s.name)
    var logoOk by remember(s.logo) { mutableStateOf(false) }
    Box(
        modifier.size(d).clip(RoundedCornerShape(d * 0.26f)).background(if (logoOk) SolidColor(Color.White) else Brush.linearGradient(listOf(a, b))),
        contentAlignment = Alignment.Center
    ) {
        // logo real de la emisora; mientras carga (o si falla) se ve la carátula generada
        if (s.logo.isNotEmpty()) AsyncImage(s.logo, s.name, Modifier.fillMaxSize().padding(d * 0.06f), onSuccess = { logoOk = true }, contentScale = ContentScale.Fit)
        if (!logoOk) Canvas(Modifier.fillMaxSize()) {
            for (k in 1..4) {
                val r = size.minDimension * 0.14f * k
                val c = center
                drawPath(Path().apply {
                    moveTo(c.x, c.y - r); lineTo(c.x + r, c.y); lineTo(c.x, c.y + r); lineTo(c.x - r, c.y); close()
                }, Color.White.copy(alpha = 0.13f), style = Stroke(1.dp.toPx()))
            }
        }
        val f = freqOf(s.name)
        if (!logoOk) Text(
            f ?: initials(s.name), color = Color.White, fontWeight = FontWeight.Black,
            fontSize = (d.value * (if (f != null && f.length > 4) 0.26f else 0.32f)).sp
        )
    }
}

/** Disco que gira mientras suena, con un sol maya al centro. */
@Composable
fun Disc(s: Station, playing: Boolean, modifier: Modifier = Modifier) {
    var angle by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(playing) {
        if (playing) {
            var last = withFrameNanos { it }
            while (true) {
                val n = withFrameNanos { it }
                angle = (angle + (n - last) / 1e9f * 40f) % 360f
                last = n
            }
        }
    }
    val (a, b) = pal(s.name)
    Canvas(modifier) {
        val r = size.minDimension / 2; val c = center
        rotate(angle, c) {
            drawCircle(Brush.sweepGradient(listOf(a, b, a, b, a), c), r, c)
            for (k in 1..7) drawCircle(Color.Black.copy(alpha = 0.13f), r * (0.97f - k * 0.07f), c, style = Stroke(1.dp.toPx()))
            drawCircle(Ink, r * 0.4f, c)
            for (i in 0 until 12) rotate(i * 30f, c) {
                drawLine(Gold, Offset(c.x, c.y - r * 0.2f), Offset(c.x, c.y - r * 0.35f), 3.dp.toPx(), StrokeCap.Round)
            }
            drawCircle(Gold, r * 0.13f, c)
            drawCircle(Ink, r * 0.045f, c)
        }
        drawArc(
            Color.White.copy(alpha = 0.14f), 200f, 50f, false,
            Offset(c.x - r * 0.93f, c.y - r * 0.93f), Size(r * 1.86f, r * 1.86f), style = Stroke(r * 0.07f)
        )
        drawCircle(Color.White.copy(alpha = 0.28f), r, c, style = Stroke(2.dp.toPx()))
    }
}

/** Ecualizador animado. */
@Composable
fun Eq(playing: Boolean, color: Color, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "eq")
    val hs = listOf(420, 610, 350, 520).map {
        t.animateFloat(0.25f, 1f, infiniteRepeatable(tween(it, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "b")
    }
    Canvas(modifier.size(22.dp, 18.dp)) {
        val bw = size.width / 9f
        hs.forEachIndexed { i, h ->
            val bh = size.height * (if (playing) h.value else 0.2f)
            drawRoundRect(color, Offset(i * bw * 2.2f, size.height - bh), Size(bw, bh), CornerRadius(bw / 2))
        }
    }
}

@Composable
fun PlayIcon(playing: Boolean, color: Color, modifier: Modifier = Modifier) = Canvas(modifier) {
    val w = size.width; val h = size.height
    if (playing) {
        drawRoundRect(color, Offset(w * .22f, h * .18f), Size(w * .2f, h * .64f), CornerRadius(w * .04f))
        drawRoundRect(color, Offset(w * .58f, h * .18f), Size(w * .2f, h * .64f), CornerRadius(w * .04f))
    } else drawPath(Path().apply { moveTo(w * .3f, h * .15f); lineTo(w * .85f, h * .5f); lineTo(w * .3f, h * .85f); close() }, color)
}

@Composable
fun SkipIcon(next: Boolean, color: Color, modifier: Modifier = Modifier) = Canvas(modifier) {
    val w = size.width; val h = size.height
    drawPath(Path().apply {
        if (next) { moveTo(w * .2f, h * .2f); lineTo(w * .7f, h * .5f); lineTo(w * .2f, h * .8f) }
        else { moveTo(w * .8f, h * .2f); lineTo(w * .3f, h * .5f); lineTo(w * .8f, h * .8f) }
        close()
    }, color)
    drawRoundRect(color, Offset(if (next) w * .74f else w * .2f, h * .2f), Size(w * .07f, h * .6f), CornerRadius(w * .03f))
}

@Composable
fun HeartIcon(on: Boolean, modifier: Modifier = Modifier) = Canvas(modifier) {
    val w = size.width; val h = size.height
    val p = Path().apply {
        moveTo(w / 2, h * .88f)
        cubicTo(-w * .1f, h * .45f, w * .1f, h * .02f, w / 2, h * .28f)
        cubicTo(w * .9f, h * .02f, w * 1.1f, h * .45f, w / 2, h * .88f)
        close()
    }
    if (on) drawPath(p, Huipil) else drawPath(p, Color.White.copy(alpha = 0.6f), style = Stroke(2.dp.toPx()))
}

@Composable
fun ChevronDown(color: Color, modifier: Modifier = Modifier) = Canvas(modifier) {
    drawPath(Path().apply { moveTo(size.width * .2f, size.height * .38f); lineTo(size.width / 2, size.height * .66f); lineTo(size.width * .8f, size.height * .38f) },
        color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}
