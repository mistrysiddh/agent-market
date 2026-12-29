package com.mistrysiddh

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

// Size of the drawing area in the units used by the lettering.
private const val WIDTH = 370f
private const val HEIGHT = 220f

// "HELLO WORLD!" as SVG path data, in the order the pen writes it.
private val strokes = listOf(
    "M 41 30 C 45 18 55 18 53 32 L 47 100",
    "M 50 62 C 61 56 71 58 80 58",
    "M 84 20 C 81 45 77 75 77 90 C 77 102 85 102 91 92",
    "M 143 30 C 135 14 111 20 113 40 C 115 58 129 60 137 56 C 119 54 106 66 107 82 C 109 104 135 104 146 88",
    "M 193 32 C 195 16 181 18 179 34 C 177 56 177 82 170 94 C 164 104 161 90 174 91 C 185 92 191 106 205 90",
    "M 251 32 C 253 16 239 18 237 34 C 235 56 235 82 228 94 C 222 104 219 90 232 91 C 243 92 249 106 263 90",
    "M 306 21 C 290 21 281 42 281 64 C 281 86 290 100 302 100 C 317 100 327 80 327 57 C 327 36 319 21 306 21 C 295 21 295 39 306 42 C 314 44 323 40 329 33",
    "M 9 136 C 14 122 26 122 24 138 C 22 164 15 204 28 204 C 39 204 42 172 44 148 C 43 172 42 204 55 204 C 72 204 80 158 74 126",
    "M 119 125 C 103 125 94 146 94 168 C 94 190 103 204 115 204 C 130 204 140 184 140 161 C 140 140 132 125 119 125 C 108 125 108 143 119 146 C 127 148 136 144 142 137",
    "M 169 128 C 169 154 167 184 165 204",
    "M 159 138 C 169 122 200 119 200 142 C 200 160 182 166 169 164 C 184 164 187 180 190 194 C 193 207 201 206 206 196",
    "M 250 136 C 252 120 238 122 236 138 C 234 160 234 186 227 198 C 221 208 218 194 231 195 C 242 196 248 210 262 194",
    "M 290 128 C 290 154 287 184 285 204",
    "M 279 137 C 292 119 328 124 328 160 C 328 194 304 210 282 202",
    "M 355 126 L 351 179",
    "M 350 201 L 350.2 202",
)

/** Writes "HELLO WORLD!" as one moving pen line, holds it, fades, then calls [onDone]. */
@Composable
fun Preloader(color: Color, onDone: () -> Unit) {
    val written = remember { Animatable(0f) }
    val opacity = remember { Animatable(1f) }
    val paths = remember { strokes.map { PathParser().parsePathString(it).toPath() } }
    val lengths = remember {
        val measure = PathMeasure()
        paths.map {
            measure.setPath(it, false)
            measure.length
        }
    }

    LaunchedEffect(Unit) {
        written.animateTo(1f, tween(durationMillis = 3500, easing = LinearEasing))
        delay(1000)
        opacity.animateTo(0f, tween(400))
        onDone()
    }

    Canvas(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .aspectRatio(WIDTH / HEIGHT)
            .semantics { contentDescription = "HELLO WORLD!" },
    ) {
        val measure = PathMeasure()
        val pen = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Total length the pen has travelled, shared out over the strokes in order.
        var remaining = lengths.sum() * written.value
        scale(size.width / WIDTH, pivot = Offset.Zero) {
            paths.forEachIndexed { i, path ->
                if (remaining <= 0f) return@forEachIndexed
                val part = Path()
                measure.setPath(path, false)
                measure.getSegment(0f, minOf(remaining, lengths[i]), part, true)
                remaining -= lengths[i]
                drawPath(part, color, alpha = opacity.value, style = pen)
            }
        }
    }
}
