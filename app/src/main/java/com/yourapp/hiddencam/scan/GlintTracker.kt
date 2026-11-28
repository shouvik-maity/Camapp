package com.yourapp.hiddencam.scan

import kotlin.math.abs
import kotlin.math.sqrt

data class SweepMetrics(val durationSeconds: Long, val yawRangeDegrees: Float, val meanOffFrameLuma: Float)

internal class GlintTracker {
    private data class Track(
        val id: Int,
        var azimuth: Float,
        var elevation: Float,
        var frames: Int,
        val initialYaw: Float,
        var yawSeparated: Boolean,
        var lastSeenAt: Long,
    )

    private data class Suppression(val azimuth: Float, val elevation: Float)

    private val tracks = mutableListOf<Track>()
    private val suppressions = mutableListOf<Suppression>()
    private var nextId = 0
    private var currentYaw = 0f
    private var horizontalFov = 55f
    private var verticalFov = 40f

    fun clear() {
        tracks.clear()
        suppressions.clear()
        nextId = 0
    }

    fun observe(
        points: List<Pair<Float, Float>>,
        yaw: Float,
        horizontalFovDeg: Float = 55f,
        verticalFovDeg: Float = 40f,
        nowMs: Long = System.currentTimeMillis(),
    ): List<GlintPoint> {
        currentYaw = normalize(yaw)
        horizontalFov = horizontalFovDeg.coerceAtLeast(1f)
        verticalFov = verticalFovDeg.coerceAtLeast(1f)
        tracks.removeAll { nowMs - it.lastSeenAt > EXPIRY_MS }
        points.forEach { (x, y) ->
            val azimuth = normalize(yaw + (x - 0.5f) * horizontalFov)
            val elevation = (0.5f - y) * verticalFov
            if (suppressed(azimuth, elevation)) return@forEach
            val match = tracks.minByOrNull { distance(it.azimuth, it.elevation, azimuth, elevation) }
                ?.takeIf { distance(it.azimuth, it.elevation, azimuth, elevation) <= CLUSTER_DEGREES }
            if (match == null) {
                tracks += Track(nextId++, azimuth, elevation, 1, normalize(yaw), false, nowMs)
            } else {
                match.azimuth = azimuth
                match.elevation = elevation
                match.frames++
                match.yawSeparated = match.yawSeparated || yawDistance(match.initialYaw, yaw) >= 10f
                match.lastSeenAt = nowMs
            }
        }
        return currentPoints()
    }

    fun currentPoints(): List<GlintPoint> = tracks.mapNotNull { track ->
        val screenX = 0.5f + signedAzimuthDifference(track.azimuth, currentYaw) / horizontalFov
        val screenY = 0.5f - track.elevation / verticalFov
        if (screenX !in 0f..1f || screenY !in 0f..1f) return@mapNotNull null
        GlintPoint(
            id = track.id,
            x = screenX,
            y = screenY,
            confirmed = track.frames >= 3 && track.yawSeparated,
            azimuth = track.azimuth,
            elevation = track.elevation,
        )
    }

    fun dismiss(id: Int) {
        tracks.firstOrNull { it.id == id }?.let { suppressions += Suppression(it.azimuth, it.elevation) }
        tracks.removeAll { it.id == id }
    }

    private fun suppressed(azimuth: Float, elevation: Float) = suppressions.any {
        distance(it.azimuth, it.elevation, azimuth, elevation) <= SUPPRESSION_DEGREES
    }

    private fun distance(az1: Float, el1: Float, az2: Float, el2: Float): Float {
        val da = signedAzimuthDifference(az1, az2)
        val de = el1 - el2
        return sqrt(da * da + de * de)
    }

    private fun signedAzimuthDifference(first: Float, second: Float): Float {
        val difference = normalize(first - second)
        return if (difference > 180f) difference - 360f else difference
    }

    private fun yawDistance(first: Float, second: Float): Float = abs(signedAzimuthDifference(first, second))

    private fun normalize(value: Float) = ((value % 360f) + 360f) % 360f

    private companion object {
        const val CLUSTER_DEGREES = 3f
        const val SUPPRESSION_DEGREES = 5f
        const val EXPIRY_MS = 2_000L
    }
}
