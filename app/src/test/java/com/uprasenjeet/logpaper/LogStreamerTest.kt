package com.uprasenjeet.logpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class LogStreamerTest {

    @Test
    fun parseBriefLog_extractsLevelTagAndMessage() {
        val parsed = LogStreamer.parseBriefLog("W/BatteryService( 1234): Battery temperature elevated: 38.2C")
        assertNotNull(parsed)
        assertEquals('W', parsed!!.level)
        assertEquals("BatteryService", parsed.tag)
        assertEquals("Battery temperature elevated: 38.2C", parsed.message)
    }

    @Test
    fun parseBriefLog_supportsAssertLevelAndNoPid() {
        val parsed = LogStreamer.parseBriefLog("A/SystemServer: Fatal assertion failed")
        assertNotNull(parsed)
        assertEquals('A', parsed!!.level)
        assertEquals("SystemServer", parsed.tag)
        assertEquals("Fatal assertion failed", parsed.message)
    }

    @Test
    fun parseBriefLog_filtersInternalRenderNoiseOnly() {
        assertNull(LogStreamer.parseBriefLog("   "))
        assertNull(LogStreamer.parseBriefLog("D/LogPaper(100): render frame took 4ms"))
        assertNull(LogStreamer.parseBriefLog("I/LogStreamer(100): draw pass"))
        assertNotNull(LogStreamer.parseBriefLog("I/LogPaper(100): Initializing LogPaper Service..."))
    }

    @Test
    fun parseBriefLog_fallsBackToSystemTagForUnstructuredLines() {
        val parsed = LogStreamer.parseBriefLog("--------- beginning of main")
        assertNotNull(parsed)
        assertEquals('I', parsed!!.level)
        assertEquals("System", parsed.tag)
        assertEquals("--------- beginning of main", parsed.message)
    }

    @Test
    fun parseBriefLog_handlesWhitespaceAndEmptyMessages() {
        val parsed = LogStreamer.parseBriefLog("E/  MyTag  (  42 ):   disk full")
        assertNotNull(parsed)
        assertEquals('E', parsed!!.level)
        assertEquals("MyTag", parsed.tag)
        assertEquals("disk full", parsed.message)

        val emptyMsg = LogStreamer.parseBriefLog("D/EmptyTag:")
        assertNotNull(emptyMsg)
        assertEquals('D', emptyMsg!!.level)
        assertEquals("EmptyTag", emptyMsg.tag)
        assertEquals("", emptyMsg.message)
    }

    @Test
    fun formatSimulatedMessage_substitutesPlaceholdersAndEscapedPercent() {
        val formatted = LogStreamer.formatSimulatedMessage(
            "GC_CONCURRENT freed %dK, 12%% free, pid=%d",
            1234,
            567,
            89
        )
        assertEquals("GC_CONCURRENT freed 1234K, 12% free, pid=567", formatted)
    }
}
