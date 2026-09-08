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
}
