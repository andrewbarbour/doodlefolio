package com.boox.day.documents

import com.boox.day.data.db.TextAnnotation
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Highlighted text gone over again loses its highlight (28 Dec 2026, owner): only the words gone
 * over, wherever they are in it. A quad is one line of text, as in [TextQuads]: its corners from the
 * top left, clockwise, turned with the text.
 */
internal object TextHighlights {
    /** This much of a selection already highlighted: it is there to be removed. The rest is the spaces between highlights. */
    private const val ALREADY = 0.85f
    /** Pieces shorter than this (page units) are the rounding of a word's edge. */
    private const val SLIVER = 1f

    /** Whether the text at [selected] is highlighted already, by one of [highlights] or by several together. */
    fun covers(highlights: List<TextAnnotation>, selected: List<List<Float>>): Boolean {
        val marked = highlights.flatMap(ReviewStore::quadsOf)
        val total = selected.sumOf { length(it).toDouble() }
        val bare = selected.sumOf { q -> without(q, marked).sumOf { length(it).toDouble() } }
        return total > 0 && bare <= total * (1 - ALREADY)
    }

    /**
     * What is left of the highlight [quads] without [selected]: each run of text still highlighted,
     * as its own list. Null when [selected] doesn't touch it.
     */
    fun remaining(quads: List<List<Float>>, selected: List<List<Float>>): List<List<List<Float>>>? {
        val runs = ArrayList<ArrayList<List<Float>>>()
        var open = false // the last run goes on in the next line
        var touched = false
        for (quad in quads) {
            val pieces = without(quad, selected)
            if (pieces.singleOrNull() === quad) {
                if (!open) runs += ArrayList<List<Float>>()
                runs.last() += quad
                open = true
                continue
            }
            touched = true
            pieces.forEachIndexed { i, piece ->
                val fromStart = i == 0 && hypot(piece[0] - quad[0], piece[1] - quad[1]) < SLIVER
                if (!(fromStart && open)) runs += ArrayList<List<Float>>()
                runs.last() += piece
            }
            open = pieces.lastOrNull()?.let { hypot(it[2] - quad[2], it[3] - quad[3]) < SLIVER } == true
        }
        return if (touched) runs else null
    }

    private fun length(q: List<Float>) = hypot(q[2] - q[0], q[3] - q[1])

    /** The parts of the line [quad] that none of [cuts] covers; [quad] itself when they all miss it. */
    private fun without(quad: List<Float>, cuts: List<List<Float>>): List<List<Float>> {
        val length = length(quad)
        val height = hypot(quad[6] - quad[0], quad[7] - quad[1])
        if (length <= 0f || height <= 0f) return listOf(quad)
        fun along(x: Float, y: Float) = ((x - quad[0]) * (quad[2] - quad[0]) + (y - quad[1]) * (quad[3] - quad[1])) / length
        fun down(x: Float, y: Float) = ((x - quad[0]) * (quad[6] - quad[0]) + (y - quad[1]) * (quad[7] - quad[1])) / height
        var left = listOf(0f to length)
        for (cut in cuts) {
            // On the same line when its middle is
            val middle = down((cut[0] + cut[4]) / 2, (cut[1] + cut[5]) / 2)
            if (middle < 0f || middle > height) continue
            val ends = listOf(along(cut[0], cut[1]), along(cut[2], cut[3]), along(cut[4], cut[5]), along(cut[6], cut[7]))
            val from = ends.min()
            val to = ends.max()
            if (min(to, length) - max(from, 0f) < SLIVER) continue
            left = left.flatMap { (a, b) -> listOf(a to min(b, from), max(a, to) to b) }.filter { (a, b) -> b - a >= SLIVER }
        }
        return if (left == listOf(0f to length)) listOf(quad) else left.map { (a, b) -> part(quad, a / length, b / length) }
    }

    /** The line [q] from the fraction [a] of its length to [b]. */
    fun part(q: List<Float>, a: Float, b: Float): List<Float> {
        fun top(t: Float) = listOf(q[0] + (q[2] - q[0]) * t, q[1] + (q[3] - q[1]) * t)
        fun bottom(t: Float) = listOf(q[6] + (q[4] - q[6]) * t, q[7] + (q[5] - q[7]) * t)
        return top(a) + top(b) + bottom(b) + bottom(a)
    }
}
