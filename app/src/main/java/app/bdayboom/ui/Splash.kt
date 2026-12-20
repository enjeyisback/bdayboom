package app.bdayboom.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.bdayboom.R
import app.bdayboom.ui.theme.AppTheme
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Whether the opening animation is on screen; cards wait for it before their own confetti pop. */
object SplashState {
    var showing by androidx.compose.runtime.mutableStateOf(false)
}

// Confetti and balloon colours taken from the logo.
private val confetti = listOf(Color(0xFFFF4FA3), Color(0xFFFFC21A), Color(0xFF29B6F6), Color(0xFFFFFFFF), Color(0xFFFF8A1F), Color(0xFF7BE0B8))

private class Bit(val angle: Float, val speed: Float, val spin: Float, val color: Color, val round: Boolean, val size: Float)
private class Balloon(val x: Float, val delay: Float, val speed: Float, val sway: Float, val color: Color, val r: Float)

/**
 * Opening screen on the brand violet: balloons drift up, the logo pops in with a big confetti burst,
 * the promise fades in under it, then the whole overlay fades into the app. About 2 s. Solid colours only.
 */
@Composable
fun SplashOverlay(onDone: () -> Unit) {
    val scale = remember { Animatable(0.3f) }
    val tilt = remember { Animatable(-12f) }
    val burst = remember { Animatable(0f) }
    val rise = remember { Animatable(0f) }
    val words = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }

    val bits = remember {
        val r = Random(42)
        List(70) {
            // Mostly upward, like a popper: angles around "up", spread wide.
            Bit(
                angle = (-PI / 2 + (r.nextFloat() - 0.5f) * 2.6f).toFloat(),
                speed = 0.55f + r.nextFloat() * 0.75f,
                spin = (r.nextFloat() - 0.5f) * 900f,
                color = confetti[it % confetti.size],
                round = r.nextInt(3) == 0,
                size = 0.7f + r.nextFloat() * 0.7f,
            )
        }
    }
    val balloons = remember {
        val r = Random(7)
        List(7) {
            Balloon(
                x = 0.08f + it * 0.14f + (r.nextFloat() - 0.5f) * 0.06f,
                delay = r.nextFloat() * 0.25f,
                speed = 0.75f + r.nextFloat() * 0.5f,
                sway = 6f + r.nextFloat() * 10f,
                color = confetti[(it * 2) % confetti.size].let { c -> if (c == Color.White) confetti[0] else c },
                r = 20f + r.nextFloat() * 12f,
            )
        }
    }

    LaunchedEffect(Unit) {
        // The first frames after a cold start stutter while the app loads; start the show once frames come
        // smoothly (two in a row under ~34 ms), so the burst isn't spent while nothing is on screen. Max ~1.2 s.
        var last = withFrameNanos { it }
        var smooth = 0
        val gaveUpAt = last + 1_200_000_000L
        while (smooth < 2 && last < gaveUpAt) {
            val now = withFrameNanos { it }
            smooth = if (now - last < 34_000_000L) smooth + 1 else 0
            last = now
        }
        val balloonsUp = async { rise.animateTo(1f, tween(2000, easing = LinearEasing)) }
        delay(100)
        val pop = async { scale.animateTo(1f, spring(dampingRatio = 0.42f, stiffness = Spring.StiffnessLow)) }
        val turn = async { tilt.animateTo(0f, spring(dampingRatio = 0.4f, stiffness = Spring.StiffnessLow)) }
        delay(150)
        val boom = async { burst.animateTo(1f, tween(1400, easing = LinearEasing)) }
        delay(450)
        words.animateTo(1f, tween(400, easing = FastOutSlowInEasing))
        pop.await(); turn.await()
        delay(550)
        fade.animateTo(0f, tween(300))
        boom.cancel(); balloonsUp.cancel()
        onDone()
    }

    val fill = AppTheme.colors.heroAnniversary
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = fade.value }.background(fill),
        contentAlignment = Alignment.Center,
    ) {
        // Balloons rising from below the screen, swaying a little.
        Canvas(Modifier.fillMaxSize()) {
            val t = rise.value
            balloons.forEach { b ->
                val p = ((t - b.delay) * b.speed).coerceAtLeast(0f)
                if (p <= 0f) return@forEach
                val r = b.r.dp.toPx()
                val cx = b.x * size.width + sin(p * 6f + b.x * 10f) * b.sway.dp.toPx()
                val cy = size.height + r * 2 - p * (size.height + r * 5)
                val body = Size(r * 1.7f, r * 2f)
                drawOval(b.color, topLeft = Offset(cx - body.width / 2, cy - body.height / 2), size = body)
                drawOval(Color.White.copy(alpha = 0.35f), topLeft = Offset(cx - r * 0.5f, cy - r * 0.7f), size = Size(r * 0.35f, r * 0.55f))
                val knot = Path().apply {
                    moveTo(cx, cy + r); lineTo(cx - r * 0.15f, cy + r * 1.18f); lineTo(cx + r * 0.15f, cy + r * 1.18f); close()
                }
                drawPath(knot, b.color)
                val string = Path().apply {
                    moveTo(cx, cy + r * 1.18f)
                    cubicTo(cx - r * 0.4f, cy + r * 1.8f, cx + r * 0.4f, cy + r * 2.4f, cx, cy + r * 3.2f)
                }
                drawPath(string, Color.White.copy(alpha = 0.55f), style = Stroke(width = 1.5.dp.toPx()))
            }
        }
        // Confetti: shoots out from behind the logo, then falls with gravity, spinning.
        Canvas(Modifier.fillMaxSize()) {
            val p = burst.value
            if (p <= 0f || p >= 1f) return@Canvas
            val reach = size.minDimension * 0.75f
            val gravity = size.height * 0.9f
            val unit = 5.dp.toPx()
            bits.forEach { b ->
                val x = center.x + cos(b.angle) * b.speed * reach * p
                val y = center.y + sin(b.angle) * b.speed * reach * p + gravity * p * p * 0.6f
                val alpha = if (p < 0.7f) 1f else (1f - p) / 0.3f
                val color = b.color.copy(alpha = alpha)
                val s = unit * b.size
                if (b.round) {
                    drawCircle(color, radius = s * 0.6f, center = Offset(x, y))
                } else {
                    rotate(b.spin * p, Offset(x, y)) {
                        drawRect(color, topLeft = Offset(x - s, y - s * 0.35f), size = Size(s * 2, s * 0.7f))
                    }
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painterResource(R.drawable.splash_logo),
                contentDescription = "BdayBoom",
                modifier = Modifier.size(230.dp).graphicsLayer {
                    scaleX = scale.value; scaleY = scale.value; rotationZ = tilt.value
                    alpha = (scale.value * 2.5f - 0.75f).coerceIn(0f, 1f)
                },
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Birthday reminders that actually arrive.",
                style = AppTheme.type.base,
                color = Color.White,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 32.dp).graphicsLayer {
                    alpha = words.value
                    translationY = (1f - words.value) * 16.dp.toPx()
                },
            )
        }
    }
}
