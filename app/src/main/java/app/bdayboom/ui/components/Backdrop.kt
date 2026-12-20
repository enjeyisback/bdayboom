package app.bdayboom.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.bdayboom.R
import app.bdayboom.ui.theme.AppTheme
import kotlin.random.Random
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The solid colour behind a hero card, by what's being celebrated. No gradients (design rule). */
@Composable
fun heroFill(kind: EntryKind): Color {
    val c = AppTheme.colors
    // The same in light and dark: raspberry, electric violet, deep indigo.
    return when (kind) {
        EntryKind.Birthday -> c.heroBirthday
        EntryKind.Anniversary -> c.heroAnniversary
        EntryKind.Event -> c.heroEvent
    }
}

/**
 * The flat illustration for [kind]: balloons, gift and cake; hearts, rings and roses; popper, glasses and bunting.
 * Our own art (generated for BdayBoom, sources in art/cards). Decorative, so screen readers skip it.
 */
@Composable
fun CelebrationArt(kind: EntryKind, size: Dp, modifier: Modifier = Modifier) {
    val res = when (kind) {
        EntryKind.Birthday -> R.drawable.art_birthday
        EntryKind.Anniversary -> R.drawable.art_anniversary
        EntryKind.Event -> R.drawable.art_event
    }
    // A slow float and sway, like balloons on a string. Read in the draw phase only, so nothing recomposes.
    val loop = rememberInfiniteTransition(label = "art")
    val wave by loop.animateFloat(0f, (2 * PI).toFloat(), infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "wave")
    // A confetti pop out of the art the first time the card shows (kept across scrolling).
    var popped by rememberSaveable(kind) { mutableStateOf(false) }
    val pop = remember { Animatable(if (popped) 1f else 0f) }
    LaunchedEffect(kind) {
        if (!popped) {
            // Not behind the opening animation: wait until it's gone, then pop.
            androidx.compose.runtime.snapshotFlow { app.bdayboom.ui.SplashState.showing }.first { !it }
            delay(250)
            pop.animateTo(1f, tween(1100, easing = LinearEasing))
            popped = true
        }
    }
    val c = AppTheme.colors
    val colors = listOf(c.celebrate, Color.White, c.highlightSoft, c.accentSoft)
    Box(modifier.size(size)) {
        Image(
            painterResource(res), contentDescription = null,
            modifier = Modifier.matchParentSize().graphicsLayer {
                translationY = sin(wave) * 4.dp.toPx()
                rotationZ = sin(wave + 1f) * 2.5f
                val grow = if (pop.value < 1f) 0.85f + 0.15f * (pop.value * 3f).coerceAtMost(1f) else 1f
                scaleX = grow; scaleY = grow
            },
        )
        Canvas(Modifier.matchParentSize()) {
            val p = pop.value
            if (p <= 0f || p >= 1f) return@Canvas
            val unit = 4.5.dp.toPx()
            for (i in 0 until 30) {
                val angle = (i * 2 * PI / 30 + i * 0.37).toFloat()
                val dist = this.size.minDimension * (0.25f + 0.55f * p) * (0.7f + (i % 3) * 0.15f)
                val at = center + Offset(cos(angle) * dist, sin(angle) * dist + this.size.height * 0.25f * p * p)
                val color = colors[i % colors.size].copy(alpha = (1f - p).coerceIn(0f, 1f))
                if (i % 3 == 0) drawCircle(color, radius = unit * 0.7f, center = at)
                else rotate(p * 540f + i * 30f, at) { drawRect(color, topLeft = at - Offset(unit, unit / 3), size = Size(unit * 2, unit * 0.7f)) }
            }
        }
    }
}

/**
 * Hero card background for [kind]: a solid fill with a little confetti around the edges, drawn behind [content].
 * Pair it with [CelebrationArt] inside the content.
 */
@Composable
fun CelebrationBackdrop(kind: EntryKind, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = AppTheme.colors
    val confetti = listOf(c.celebrate, Color.White, if (kind == EntryKind.Birthday) c.accentSoft else c.highlightSoft)
    // Fixed seed per kind: the pattern never jumps around between frames or visits.
    val pieces = remember(kind) {
        val r = Random(kind.ordinal + 7)
        List(90) { Piece(r.nextFloat(), r.nextFloat(), r.nextInt(3), r.nextFloat() * 360f, 0.35f + r.nextFloat() * 0.45f, r.nextBoolean()) }
            .filter { it.x < 0.08f || it.y < 0.08f || it.y > 0.94f } // edges only, never over the text or the art
    }
    val loop = rememberInfiniteTransition(label = "confetti")
    val time by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "time")
    Box(modifier.background(heroFill(kind))) {
        Canvas(Modifier.matchParentSize()) {
            val unit = 4.dp.toPx()
            val phase = time * 2 * PI.toFloat()
            pieces.forEachIndexed { i, p ->
                // Each piece twinkles and drifts a few dp on its own rhythm.
                val own = phase + i * 1.7f
                val at = Offset(p.x * size.width + sin(own) * 3.dp.toPx(), p.y * size.height + cos(own * 0.8f) * 3.dp.toPx())
                val color = confetti[p.color].copy(alpha = p.alpha * (0.35f + 0.3f * (1f + sin(own * 2f))))
                if (p.round) {
                    drawCircle(color, radius = unit * 0.75f, center = at)
                } else {
                    rotate(p.angle + sin(own) * 25f, at) { drawRect(color, topLeft = at - Offset(unit, unit / 3), size = Size(unit * 2, unit * 0.7f)) }
                }
            }
        }
        content()
    }
}

private class Piece(val x: Float, val y: Float, val color: Int, val angle: Float, val alpha: Float, val round: Boolean)
