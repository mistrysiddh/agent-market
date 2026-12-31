package com.mistrysiddh

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.composed
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A box with a stair-step pixel outline, filled with [fill]. */
fun Modifier.pixelBox(fill: Color, line: Color = Color.Unspecified, pixel: Dp = 4.dp): Modifier = composed {
    val ink = if (line == Color.Unspecified) MaterialTheme.colorScheme.onBackground else line
    drawBehind { drawPixelBox(fill, ink, pixel.toPx()) }
}

private fun DrawScope.drawPixelBox(fill: Color, line: Color, p: Float) {
    val w = size.width
    val h = size.height
    fun block(color: Color, x: Float, y: Float, width: Float, height: Float) =
        drawRect(color, Offset(x, y), Size(width, height))

    block(fill, 2 * p, p, w - 4 * p, h - 2 * p)
    block(fill, p, 2 * p, w - 2 * p, h - 4 * p)
    // Edges.
    block(line, 2 * p, 0f, w - 4 * p, p)
    block(line, 2 * p, h - p, w - 4 * p, p)
    block(line, 0f, 2 * p, p, h - 4 * p)
    block(line, w - p, 2 * p, p, h - 4 * p)
    // Corner steps.
    for (x in listOf(p, w - 2 * p)) {
        for (y in listOf(p, h - 2 * p)) block(line, x, y, p, p)
    }
}

/** 9 x 9 pixel icons. '#' is a lit pixel. */
object PixelIcons {
    val document = listOf("######...", "#....##..", "#.##.#.#.", "#....####", "#.####..#", "#.......#", "#.#####.#", "#.......#", "#########")
    val chat = listOf(".#######.", "#.......#", "#.#####.#", "#.......#", "#.###...#", "#.......#", ".###.###.", "..#.##...", "..##.....")
    val add = listOf("...###...", "...###...", "...###...", "#########", "#########", "#########", "...###...", "...###...", "...###...")
    val server = listOf("#########", "#.#...###", "#########", ".........", "#########", "#.#...###", "#########", ".........", "#########")
    val account = listOf("...###...", "..#####..", "..#####..", "...###...", ".........", "..#####..", ".#######.", "#########", "#########")
    val heartFull = listOf(".........", ".##...##.", "####.####", "#########", "#########", ".#######.", "..#####..", "...###...", "....#....")
    val heartEmpty = listOf(".........", ".##...##.", "#..#.#..#", "#...#...#", "#.......#", ".#.....#.", "..#...#..", "...#.#...", "....#....")
    val comment = listOf(".........", "#########", "#.......#", "#.......#", "#.......#", "#########", "..##.....", "..#......", ".........")
    val search = listOf("..####...", ".#....#..", "#......#.", "#......#.", "#......#.", ".#....#..", "..#####..", "......##.", ".......##")
    val close = listOf("##.....##", "###...###", ".###.###.", "..#####..", "...###...", "..#####..", ".###.###.", "###...###", "##.....##")
    val group = listOf(".##...##.", ".##...##.", ".........", "####.####", "####.####", "####.####", "####.####", ".........", ".........")
    val bookmark = listOf(".#######.", ".#.....#.", ".#.....#.", ".#.....#.", ".#.....#.", ".#.....#.", ".#..#..#.", ".#.###.#.", ".###.###.")
    val bookmarkFull = listOf(".#######.", ".#######.", ".#######.", ".#######.", ".#######.", ".#######.", ".###.###.", ".##...##.", ".#.....#.")
    val send = listOf("##.......", "####.....", "######...", "########.", "#########", "########.", "######...", "####.....", "##.......")
    val copy = listOf("#####....", "#...#....", "#...#####", "#...#...#", "#####...#", "....#...#", "....#...#", "....#####", ".........")
    val share = listOf("....#....", "...###...", "..#####..", "....#....", "....#....", "#...#...#", "#.......#", "#.......#", "#########")
}

@Composable
fun PixelIcon(rows: List<String>, color: Color, description: String? = null, size: Dp = 22.dp) {
    val label = if (description == null) Modifier else Modifier.semantics { contentDescription = description }
    Canvas(label.size(size)) {
        val cell = this.size.width / rows.size
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, lit ->
                // A hair of overlap stops gaps showing between neighbouring pixels.
                if (lit == '#') drawRect(color, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
            }
        }
    }
}
