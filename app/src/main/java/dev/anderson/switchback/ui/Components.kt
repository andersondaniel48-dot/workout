package dev.anderson.switchback.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.anderson.switchback.data.Rating
import dev.anderson.switchback.plan.Grade
import kotlinx.coroutines.launch

fun Grade.label(): String = when (this) {
    Grade.GREEN -> "Green"
    Grade.BLUE -> "Blue"
    Grade.BLACK -> "Black"
    Grade.DOUBLE -> "Double black"
}

fun Rating.grade(): Grade = when (this) {
    Rating.EASY -> Grade.GREEN
    Rating.SOLID -> Grade.BLUE
    Rating.BRUTAL -> Grade.BLACK
}

fun Rating.label(): String = when (this) {
    Rating.EASY -> "Easy"
    Rating.SOLID -> "Solid"
    Rating.BRUTAL -> "Brutal"
}

private fun gradeColor(g: Grade, onDark: Boolean): Color = when (g) {
    Grade.GREEN -> Sb.PisteGreen
    Grade.BLUE -> Sb.PisteBlue
    Grade.BLACK, Grade.DOUBLE -> if (onDark) Sb.Snow else Sb.Ink
}

private fun DrawScope.diamond(center: Offset, r: Float, color: Color, filled: Boolean) {
    val p = Path().apply {
        moveTo(center.x, center.y - r)
        lineTo(center.x + r, center.y)
        lineTo(center.x, center.y + r)
        lineTo(center.x - r, center.y)
        close()
    }
    drawPath(p, color, style = if (filled) Fill else Stroke(1.6f * density))
}

/** Trail-sign difficulty mark: green circle, blue square, black diamond. */
@Composable
fun PisteMark(grade: Grade, size: Dp = 14.dp, filled: Boolean = true, onDark: Boolean = false) {
    val color = gradeColor(grade, onDark)
    val width = if (grade == Grade.DOUBLE) size * 1.9f else size
    Canvas(Modifier.size(width, size)) {
        val s = this.size.height
        val stroke = Stroke(1.6f * density)
        when (grade) {
            Grade.GREEN -> drawCircle(color, radius = s / 2.2f, style = if (filled) Fill else stroke)
            Grade.BLUE -> {
                val side = s * 0.82f
                drawRect(
                    color,
                    topLeft = Offset((this.size.width - side) / 2f, (s - side) / 2f),
                    size = Size(side, side),
                    style = if (filled) Fill else stroke,
                )
            }
            Grade.BLACK -> diamond(Offset(this.size.width / 2f, s / 2f), s / 2f, color, filled)
            Grade.DOUBLE -> {
                diamond(Offset(s / 2f, s / 2f), s / 2f, color, filled)
                diamond(Offset(this.size.width - s / 2f, s / 2f), s / 2f, color, filled)
            }
        }
    }
}

@Composable
fun BeaconButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Box(
        modifier
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(30.dp))
            .background(if (enabled) Sb.Beacon else Sb.Ice)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 28.dp, vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.bodyBold, color = Sb.Ink, textAlign = TextAlign.Center, maxLines = 2)
    }
}

@Composable
fun QuietButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Sb.Ink,
    outline: Color = Sb.GlacierFaint,
) {
    Box(
        modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.5.dp, outline, RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Type.smallBold, color = color, textAlign = TextAlign.Center, maxLines = 1, softWrap = false)
    }
}

/** Skipping takes a deliberate press-and-hold, not a stray tap. */
@Composable
fun HoldToConfirm(
    text: String,
    onConfirmed: () -> Unit,
    modifier: Modifier = Modifier,
    holdMillis: Int = 1600,
) {
    val fill = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(28.dp))
            .drawBehind { drawRect(Sb.Ink, size = Size(size.width * fill.value, size.height)) }
            .border(1.5.dp, Sb.Ink, RoundedCornerShape(28.dp))
            .semantics { contentDescription = "$text. Press and hold." }
            .pointerInput(Unit) {
                detectTapGestures(onPress = {
                    val job = scope.launch {
                        fill.animateTo(1f, tween((holdMillis * (1f - fill.value)).toInt(), easing = LinearEasing))
                        onConfirmed()
                    }
                    tryAwaitRelease()
                    if (fill.value < 1f) {
                        job.cancel()
                        scope.launch { fill.animateTo(0f, tween(250)) }
                    }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Text(
                text,
                style = Type.bodyBold,
                color = if (fill.value > 0.5f) Sb.Snow else Sb.Ink,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
            )
        }
    }
}
