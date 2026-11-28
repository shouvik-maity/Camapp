package com.yourapp.hiddencam.scan

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GlintTrackerTest {
    @Test
    fun sameWorldPointSeenAcrossYawPositionsConfirms() {
        val tracker = GlintTracker()
        val first = tracker.observe(listOf(0.8f to 0.5f), yaw = 0f, nowMs = 0)
        tracker.observe(listOf(0.6f to 0.5f), yaw = 12f, nowMs = 100)
        val final = tracker.observe(listOf(0.4f to 0.5f), yaw = 24f, nowMs = 200)
        assertFalse(first.single().confirmed)
        assertTrue(final.single().confirmed)
    }

    @Test
    fun screenFixedArtifactDoesNotConfirmAcrossYaw() {
        val tracker = GlintTracker()
        tracker.observe(listOf(0.5f to 0.5f), yaw = 0f, nowMs = 0)
        tracker.observe(listOf(0.5f to 0.5f), yaw = 20f, nowMs = 100)
        val points = tracker.observe(listOf(0.5f to 0.5f), yaw = 40f, nowMs = 200)
        assertTrue(points.none { it.confirmed })
    }

    @Test
    fun unobservedTracksExpireAfterTwoSeconds() {
        val tracker = GlintTracker()
        tracker.observe(listOf(0.5f to 0.5f), yaw = 0f, nowMs = 0)
        assertTrue(tracker.observe(emptyList(), yaw = 0f, nowMs = 2_001).isEmpty())
    }

    @Test
    fun dismissedPointCreatesFiveDegreeSuppressionZone() {
        val tracker = GlintTracker()
        val point = tracker.observe(listOf(0.5f to 0.5f), yaw = 0f, nowMs = 0).single()
        tracker.dismiss(point.id)
        assertTrue(tracker.observe(listOf(0.54f to 0.5f), yaw = 0f, nowMs = 100).isEmpty())
    }
}
