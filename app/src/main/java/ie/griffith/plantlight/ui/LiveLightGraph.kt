package ie.griffith.plantlight.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ie.griffith.plantlight.R
import ie.griffith.plantlight.data.LightClassifier
import ie.griffith.plantlight.data.LightLevel
import ie.griffith.plantlight.ui.theme.ForestDark
import ie.griffith.plantlight.ui.theme.PlantLightTheme
import ie.griffith.plantlight.ui.theme.TextMuted
import ie.griffith.plantlight.ui.theme.levelColor
import kotlin.math.log10

/** How many readings the graph keeps (one is added about every half second). */
const val MAX_GRAPH_POINTS = 120

/**
 * A simple live line graph of the light readings, drawn with Canvas (Lecture 6).
 *
 * - The background has three coloured bands for Low, Medium and Bright,
 *   so you can see which zone the light is in.
 * - The Y axis grows if the light goes above 2,000 lux.
 * - The Y axis uses a log scale, so low indoor readings (10-200 lux) are
 *   still clearly visible instead of hugging the bottom of the graph.
 */
@Composable
fun LiveLightGraph(points: List<Float>, modifier: Modifier = Modifier) {
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = TextMuted, fontSize = 11.sp)
    val description = stringResource(R.string.track_light)

    Canvas(modifier = modifier.semantics { contentDescription = description }) {
        val w = size.width
        val h = size.height

        // Top of the graph: 2,000 lux, or higher if a reading goes above it.
        val topLux = maxOf(LightClassifier.GAUGE_MAX_LUX, (points.maxOrNull() ?: 0f) * 1.1f)
        // Log scale: 0 lux at the bottom, topLux at the top.
        val logTop = log10(topLux + 1f)
        fun yFor(lux: Float): Float =
            h - (log10(lux.coerceAtLeast(0f) + 1f) / logTop) * h

        // Coloured bands: Low (bottom), Medium, Bright (top).
        val lowTop = yFor(LightClassifier.LOW_MAX_LUX)
        val mediumTop = yFor(LightClassifier.MEDIUM_MAX_LUX)
        drawRect(
            color = levelColor(LightLevel.LOW).copy(alpha = 0.18f),
            topLeft = Offset(0f, lowTop),
            size = Size(w, h - lowTop)
        )
        drawRect(
            color = levelColor(LightLevel.MEDIUM).copy(alpha = 0.18f),
            topLeft = Offset(0f, mediumTop),
            size = Size(w, lowTop - mediumTop)
        )
        drawRect(
            color = levelColor(LightLevel.BRIGHT).copy(alpha = 0.18f),
            topLeft = Offset(0f, 0f),
            size = Size(w, mediumTop)
        )
        drawText(
            textMeasurer, LightLevel.BRIGHT.label,
            topLeft = Offset(6.dp.toPx(), 4.dp.toPx()), style = labelStyle
        )
        drawText(
            textMeasurer, LightLevel.MEDIUM.label,
            topLeft = Offset(6.dp.toPx(), mediumTop + 4.dp.toPx()), style = labelStyle
        )
        drawText(
            textMeasurer, LightLevel.LOW.label,
            topLeft = Offset(6.dp.toPx(), h - 20.dp.toPx()), style = labelStyle
        )

        // A line needs at least two readings.
        if (points.size < 2) return@Canvas

        // The line: oldest reading on the left, newest on the right.
        val stepX = w / (MAX_GRAPH_POINTS - 1)
        val startX = w - stepX * (points.size - 1)
        val path = Path()
        points.forEachIndexed { index, lux ->
            val x = startX + index * stepX
            val y = yFor(lux)
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path = path,
            color = ForestDark,
            style = Stroke(width = 3.dp.toPx(), join = StrokeJoin.Round)
        )
    }
}

@Preview(showBackground = true)
@Composable
fun LiveLightGraphPreview() {
    PlantLightTheme {
        LiveLightGraph(
            points = listOf(120f, 180f, 260f, 420f, 380f, 640f, 700f, 900f, 1200f, 800f),
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        )
    }
}
