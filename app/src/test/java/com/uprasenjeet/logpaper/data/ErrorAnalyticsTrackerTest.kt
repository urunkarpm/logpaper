package com.uprasenjeet.logpaper.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorAnalyticsTrackerTest {

    @Test
    fun testTrackErrorsAndWarnings() {
        val tracker = ErrorAnalyticsTracker()
        tracker.track('E')
        tracker.track('F')
        tracker.track('A')
        tracker.track('W')
        tracker.track('I')

        assertEquals(3, tracker.getErrorsPerMinute())
        assertEquals(1, tracker.getWarningsPerMinute())
    }

    @Test
    fun test60SecondEviction() {
        var currentTime = 1_000_000L
        val tracker = ErrorAnalyticsTracker { currentTime }

        tracker.track('E')
        tracker.track('W')
        currentTime += 30_000L
        tracker.track('E')

        assertEquals(2, tracker.getErrorsPerMinute())
        assertEquals(1, tracker.getWarningsPerMinute())

        // Advance past first events (61s from start, 31s from second 'E')
        currentTime += 31_000L
        assertEquals(1, tracker.getErrorsPerMinute())
        assertEquals(0, tracker.getWarningsPerMinute())

        // Advance past second 'E'
        currentTime += 30_000L
        assertEquals(0, tracker.getErrorsPerMinute())
    }
}
