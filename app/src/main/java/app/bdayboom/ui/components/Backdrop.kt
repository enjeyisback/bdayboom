package app.bdayboom.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.LocalFlorist
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Redeem
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.bdayboom.ui.theme.AppTheme
import kotlin.random.Random

/** The solid colour behind a hero card, by what's being celebrated. No gradients (design rule). */
@Composable
fun heroFill(kind: EntryKind): Color {
    val c = AppTheme.colors
    if (AppTheme.isDark) return c.heroStart
    return when (kind) {
        EntryKind.Birthday -> c.heroStart
        EntryKind.Anniversary -> c.highlight
        EntryKind.Event -> c.text
    }
}

/**
 * Hero card background for [kind]: a solid fill with confetti and a few faint icons that say what the day is
 * (cake and balloons-style confetti for birthdays, hearts and flowers for anniversaries, stars and notes for events).
 * Drawn behind [content]; purely decorative, so it adds nothing for screen readers.
 */
@Composable
fun CelebrationBackdrop(kind: EntryKind, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val c = AppTheme.colors
    val ink = Color.White
    val confetti = when (kind) {
        EntryKind.Birthday -> listOf(c.celebrate, ink, if (AppTheme.isDark) c.accent else c.celebrateSoft)
        EntryKind.Anniversary -> listOf(c.celebrateSoft, ink, if (AppTheme.isDark) c.highlight else c.accentSoft)
        EntryKind.Event -> listOf(c.celebrate, c.highlightSoft, if (AppTheme.isDark) c.accent else c.accentSoft)
    }
    val icons: List<Deco> = when (kind) {
        EntryKind.Birthday -> listOf(
            Deco(Icons.Outlined.Cake, Alignment.TopEnd, 64.dp, 12.dp, (-6).dp, -12f),
            Deco(Icons.Outlined.Celebration, Alignment.BottomStart, 48.dp, (-8).dp, 10.dp, 18f),
            Deco(Icons.Outlined.Redeem, Alignment.CenterEnd, 34.dp, (-14).dp, 30.dp, 10f),
        )
        EntryKind.Anniversary -> listOf(
            Deco(Icons.Outlined.FavoriteBorder, Alignment.TopEnd, 66.dp, 10.dp, (-6).dp, 14f),
            Deco(Icons.Outlined.LocalFlorist, Alignment.BottomStart, 48.dp, (-6).dp, 10.dp, -16f),
            Deco(Icons.Outlined.FavoriteBorder, Alignment.CenterEnd, 30.dp, (-18).dp, 34.dp, -10f),
        )
        EntryKind.Event -> listOf(
            Deco(Icons.Outlined.AutoAwesome, Alignment.TopEnd, 62.dp, 10.dp, (-6).dp, 0f),
            Deco(Icons.Outlined.MusicNote, Alignment.BottomStart, 46.dp, (-4).dp, 10.dp, -14f),
            Deco(Icons.Outlined.Star, Alignment.CenterEnd, 32.dp, (-16).dp, 32.dp, 18f),
        )
    }
    // Fixed seed per kind: the pattern never jumps around between frames or visits.
    val pieces = remember(kind) {
        val r = Random(kind.ordinal + 7)
        List(90) { Piece(r.nextFloat(), r.nextFloat(), r.nextInt(3), r.nextFloat() * 360f, 0.35f + r.nextFloat() * 0.45f, r.nextBoolean()) }
            .filter { it.x < 0.1f || it.x > 0.9f || it.y < 0.1f || it.y > 0.92f } // edges only, never over the text
    }
    Box(modifier.background(heroFill(kind))) {
        Canvas(Modifier.matchParentSize()) {
            val unit = 4.dp.toPx()
            pieces.forEach { p ->
                val at = Offset(p.x * size.width, p.y * size.height)
                val color = confetti[p.color].copy(alpha = p.alpha * 0.55f)
                if (p.round) {
                    drawCircle(color, radius = unit * 0.75f, center = at)
                } else {
                    rotate(p.angle, at) { drawRect(color, topLeft = at - Offset(unit, unit / 3), size = Size(unit * 2, unit * 0.7f)) }
                }
            }
        }
        icons.forEach { d ->
            Icon(
                d.icon, null,
                Modifier.align(d.align).offset(d.dx, d.dy).size(d.size).rotate(d.tilt),
                tint = ink.copy(alpha = 0.14f),
            )
        }
        content()
    }
}

private class Deco(val icon: ImageVector, val align: Alignment, val size: Dp, val dx: Dp, val dy: Dp, val tilt: Float)

private class Piece(val x: Float, val y: Float, val color: Int, val angle: Float, val alpha: Float, val round: Boolean)
