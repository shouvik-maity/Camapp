package com.yourapp.hiddencam.scan

import kotlin.math.abs

internal class GlintTracker {
    private data class Track(
        val id: Int,
        var x: Float,
        var y: Float,
        var frames: Int,
        val initialYaw: Float,
        var turned: Boolean,
    )

    private val tracks = mutableListOf<Track>()
    private var nextId = 0

    fun clear() {
        tracks.clear()
        nextId = 0
    }

    fun observe(points: List<Pair<Float, Float>>, yaw: Float): List<GlintPoint> {
        points.forEach { (x, y) ->
            val match = tracks.minByOrNull { distance(it.x, it.y, x, y) }
                ?.takeIf { distance(it.x, it.y, x, y) <= 0.03f }
            if (match == null) {
                tracks += Track(nextId++, x, y, 1, yaw, false)
            } else {
                match.x = x
                match.y = y
                match.frames++
                if (yawDistance(match.initialYaw, yaw) > 10f) match.turned = true
            }
        }
        return currentPoints()
    }

    fun currentPoints(): List<GlintPoint> = tracks.map { track ->
        GlintPoint(track.id, track.x, track.y, track.frames >= 3 && track.turned)
    }

    fun dismiss(id: Int) {
        tracks.removeAll { it.id == id }
    }

    private fun distance(x1: Float, y1: Float, x2: Float, y2: Float) =
        kotlin.math.sqrt((x1 - x2) * (x1 - x2) + (y1 - y2) * (y1 - y2))

    private fun yawDistance(first: Float, second: Float): Float =
        abs(((second - first + 540f) % 360f) - 180f)
}
