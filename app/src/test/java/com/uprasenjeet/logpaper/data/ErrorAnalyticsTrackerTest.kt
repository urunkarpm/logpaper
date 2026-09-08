package com.uprasenjeet.logpaper.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorAnalyticsTrackerTest {

    @Test
    fun testTrackErrorsAndWarnings() {
        val tracker = ErrorAnalyticsTracker()
        tracker.track('E')
        tracker.track('E')
        tracker.track('W')
        tracker.track('I')

        assertEquals(2, tracker.getErrorsPerMinute())
        assertEquals(1, tracker.getWarningsPerMinute())
    }

    @Test
    fun test60SecondEviction() {
        var currentTime = 1_000_000L
        val tracker = ErrorAnalyticsTracker { currentTime }

        tracker.track('E')
        tracker.track('W')
        assertEquals(1, tracker.getErrorsPerMinute())
        assertEquals(1, tracker.getWarningsPerMinute())

        // Advance 61 seconds
        currentTime += 61_000L
        assertEquals(0, tracker.getErrorsPerMinute())
        assertEquals(0, tracker.getWarningsPerMinute())
    }
}
