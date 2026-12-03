package com.lumenconnection.stream.download

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressThrottleTest {

    private var now = 0L
    private val throttle = DownloadService.ProgressThrottle { now }

    @Test
    fun firstTickAlwaysEmits() {
        assertTrue(throttle.shouldEmit(0f))
    }

    @Test
    fun tinyStepsWithinIntervalAreDropped() {
        throttle.shouldEmit(0.10f)
        now += 50
        assertFalse(throttle.shouldEmit(0.101f))
        now += 50
        assertFalse(throttle.shouldEmit(0.104f))
    }

    @Test
    fun onePercentStepEmits() {
        throttle.shouldEmit(0.10f)
        now += 10
        assertTrue(throttle.shouldEmit(0.11f))
    }

    @Test
    fun intervalElapsedEmitsEvenWithoutProgress() {
        throttle.shouldEmit(0.10f)
        now += DownloadService.ProgressThrottle.MIN_INTERVAL_MS
        assertTrue(throttle.shouldEmit(0.10f))
    }

    @Test
    fun completionAlwaysEmits() {
        throttle.shouldEmit(0.995f)
        now += 1
        assertTrue(throttle.shouldEmit(1f))
    }
}
