package dev.anderson.switchback.ui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

@Composable
fun reducedMotion(): Boolean {
    val ctx = LocalContext.current
    return remember {
        runCatching {
            Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Elevation model for the program. Elevation 0 is the day you started, 1 is the
 * summit (the trip). Contour lines are evenly spaced in time: every third line is
 * an index contour and marks a week. The trail switchbacks up the slope; how far
 * along it you are is the share of planned sessions you've actually done.
 */
class TopoGeometry(val size: Size) {
    private val w = size.width
    private val h = size.height
    val cx = w * 0.64f
    val cy = h * 0.32f
    private val squash = 0.6f
    private val maxR = min(w * 0.80f, (h - cy - h * 0.08f) / (squash * 0.88f))
    private val trailAngle = 2.05f

    fun radius(e: Float, theta: Float): Float {
        val base = maxR * (1f - e).coerceAtLeast(0f).pow(0.85f)
        val d = 0.10f * sin(2 * theta + 0.7f) + 0.06f * sin(3 * theta + 2.1f) + 0.035f * sin(5 * theta + 0.3f)
        return base * (1f + d * (0.6f + 0.4f * (1f - e)))
    }

    fun point(e: Float, theta: Float): Offset {
        val r = radius(e, theta)
        return Offset(cx + r * cos(theta), cy + r * sin(theta) * squash)
    }

    fun ring(e: Float, samples: Int = 140): Path = Path().apply {
        for (k in 0..samples) {
            val t = (2 * PI * k / samples).toFloat()
            val p = point(e, t)
            if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
        close()
    }

    fun trailTheta(e: Float): Float {
        val r = radius(e, trailAngle).coerceAtLeast(w * 0.05f)
        val amp = min(0.11f * w / r, 0.95f)
        return trailAngle + amp * sin(e * PI.toFloat() * 6.5f)
    }

    fun trailPoint(e: Float): Offset = point(e, trailTheta(e))

    fun trail(from: Float, to: Float, samples: Int = 360): Path = Path().apply {
        val n = (samples * (to - from)).toInt().coerceAtLeast(2)
        for (k in 0..n) {
            val e = from + (to - from) * k / n
            val p = trailPoint(e)
            if (k == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
        }
    }
}

@Composable
fun TopoMap(
    progress: Float,
    expected: Float,
    weeks: Int,
    summitLabel: String,
    modifier: Modifier = Modifier,
    night: Boolean = false,
) {
    val measurer = rememberTextMeasurer()
    val still = reducedMotion()
    val anim = remember { Animatable(if (still) progress else 0f) }
    LaunchedEffect(progress) {
        if (still) anim.snapTo(progress) else anim.animateTo(progress, tween(1800, easing = FastOutSlowInEasing))
    }
    val line = Sb.Glacier
    val paper = if (night) Sb.Night else Sb.Snow
    val ink = if (night) Sb.Snow else Sb.Ink
    val labelStyle = TextStyle(fontFamily = Body, fontSize = 11.sp, color = line)
    val summitStyle = TextStyle(fontFamily = Display, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = ink)
    val youStyle = TextStyle(fontFamily = Body, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = ink)

    Canvas(modifier) {
        val g = TopoGeometry(size)
        val perWeek = 3
        val n = (weeks * perWeek).coerceAtLeast(6)
        val thin = 1f * density
        val thick = 1.6f * density

        for (i in -9 until n) {
            val e = i.toFloat() / n
            val index = i >= 0 && i % perWeek == 0
            drawPath(
                g.ring(e),
                color = line.copy(alpha = if (index) 0.62f else 0.26f),
                style = Stroke(width = if (index) thick else thin),
            )
        }

        // Week labels sit on index contours, breaking the line the way survey maps do.
        // Near the summit the contours bunch up, so labels that would collide are dropped.
        val labelTheta = 0.05f
        val summitPoint = g.trailPoint(1f)
        val placed = mutableListOf<androidx.compose.ui.geometry.Rect>()
        val gap = 6f * density
        for (wk in 1 until weeks) {
            val e = wk.toFloat() / weeks
            val layout = measurer.measure("Week $wk", labelStyle)
            for (theta in floatArrayOf(labelTheta, 0.7f, -0.6f, 2.75f, 3.7f)) {
                val p = g.point(e, theta)
                val tl = Offset(p.x - layout.size.width / 2f, p.y - layout.size.height / 2f)
                val rect = androidx.compose.ui.geometry.Rect(tl, Size(layout.size.width.toFloat(), layout.size.height.toFloat()))
                val clearOfSummit = (p - summitPoint).getDistance() > 60f * density
                val fits = rect.left >= 0 && rect.right <= size.width && rect.top >= 64f * density && rect.bottom <= size.height
                val collides = placed.any { it.inflate(gap).overlaps(rect) }
                val nearTrail = (0..20).any { k -> (g.trailPoint(k / 20f) - p).getDistance() < 28f * density }
                if (!fits || !clearOfSummit || collides || nearTrail) continue
                drawRect(paper, topLeft = tl - Offset(4f, 1f), size = Size(layout.size.width + 8f, layout.size.height + 2f))
                drawText(layout, topLeft = tl)
                placed += rect
                break
            }
        }

        // Whole route, dashed.
        drawPath(
            g.trail(0f, 1f),
            color = ink.copy(alpha = 0.38f),
            style = Stroke(
                width = 1.6f * density,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f * density, 5f * density)),
                cap = StrokeCap.Round,
            ),
        )

        // Where the calendar says you should be.
        val exp = g.trailPoint(expected.coerceIn(0f, 1f))
        drawCircle(ink.copy(alpha = 0.55f), radius = 5f * density, center = exp, style = Stroke(1.6f * density))

        // Ground you've actually covered.
        val p = anim.value.coerceIn(0f, 1f)
        if (p > 0.002f) {
            drawPath(
                g.trail(0f, p),
                color = Sb.Beacon,
                style = Stroke(width = 4.5f * density, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        summit(g, ink)
        val summitPos = g.trailPoint(1f)
        val summitLayout = measurer.measure(summitLabel, summitStyle)
        drawText(
            summitLayout,
            topLeft = Offset(
                (summitPos.x - summitLayout.size.width / 2f).coerceIn(8f, size.width - summitLayout.size.width - 8f),
                summitPos.y - 22f * density - summitLayout.size.height,
            ),
        )

        val you = g.trailPoint(p)
        drawCircle(paper, radius = 10f * density, center = you)
        drawCircle(Sb.Beacon, radius = 7f * density, center = you)
        // At the summit the flag says it all.
        if (p < 0.97f) {
            val youLayout = measurer.measure("You", youStyle)
            drawText(
                youLayout,
                topLeft = Offset(you.x - youLayout.size.width / 2f, you.y - 14f * density - youLayout.size.height),
            )
        }
    }
}

private fun DrawScope.summit(g: TopoGeometry, ink: Color) {
    val s = g.trailPoint(1f)
    val d = density
    val flag = Path().apply {
        moveTo(s.x, s.y)
        lineTo(s.x, s.y - 18f * d)
        lineTo(s.x + 11f * d, s.y - 14f * d)
        lineTo(s.x, s.y - 10f * d)
    }
    drawPath(flag, ink, style = Stroke(1.8f * d, join = StrokeJoin.Round, cap = StrokeCap.Round))
    drawCircle(ink, radius = 3f * d, center = s)
}

/** Contour rings rising behind the player as the session goes on. */
@Composable
fun ClimbRings(progress: Float, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val g = TopoGeometry(Size(size.width * 1.25f, size.height * 1.1f))
        val n = 18
        val shown = (progress.coerceIn(0f, 1f) * n).toInt()
        val shift = Offset(-size.width * 0.18f, size.height * 0.12f)
        for (i in -6 until n) {
            val e = i.toFloat() / n
            val lit = i in 0 until shown
            val path = g.ring(e)
            path.translate(shift)
            drawPath(
                path,
                color = if (lit) Sb.Glacier.copy(alpha = 0.55f) else Sb.Glacier.copy(alpha = 0.14f),
                style = Stroke(if (lit) 1.6f * density else 1f * density),
            )
        }
    }
}
