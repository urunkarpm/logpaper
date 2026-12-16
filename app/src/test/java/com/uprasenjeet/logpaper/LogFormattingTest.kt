package com.uprasenjeet.logpaper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogFormattingTest {

    @Test
    fun severityOrdering_handlesAllLogcatLevels() {
        assertTrue(getSeverityIndex('V') < getSeverityIndex('D'))
        assertTrue(getSeverityIndex('D') < getSeverityIndex('I'))
        assertTrue(getSeverityIndex('I') < getSeverityIndex('W'))
        assertTrue(getSeverityIndex('W') < getSeverityIndex('E'))
        assertTrue(getSeverityIndex('E') < getSeverityIndex('F'))
        assertEquals(getSeverityIndex('F'), getSeverityIndex('A'))
        assertEquals(getSeverityIndex('e'), getSeverityIndex('E'))
        assertEquals(0, getSeverityIndex('?'))
    }

    @Test
    fun logFilterSpec_filtersByLevelAndTagsCaseInsensitively() {
        val spec = LogFilterSpec.parse("W", " -SensorHub , ActivityManager, - ")
        assertEquals('W', spec.minLevel)
        assertEquals(listOf("SensorHub"), spec.exclusionTags)
        assertEquals(listOf("ActivityManager"), spec.inclusionTags)

        assertFalse(spec.matches('I', "ActivityManager"))
        assertFalse(spec.matches('E', "sensorhub"))
        assertFalse(spec.matches('E', "WifiService"))
        assertTrue(spec.matches('W', "activitymanager"))
        assertTrue(spec.matches('F', "ActivityManager"))
        assertTrue(spec.matches('A', "ActivityManager"))
    }

    @Test
    fun logFilterSpec_exclusionsOnlyAllowsOtherTags() {
        val spec = LogFilterSpec.parse("V", "-dalvikvm, -Sensors")
        assertFalse(spec.matches('D', "DALVIKVM"))
        assertFalse(spec.matches('E', "Sensors"))
        assertTrue(spec.matches('V', "Kernel"))
    }

    @Test
    fun wrapText_respectsWordBoundariesAndEdgeCases() {
        assertEquals(listOf(""), wrapText("", 20))
        assertEquals(listOf("short"), wrapText("short", 20))

        val wrapped = wrapText("123456789012345 hello world", 20)
        assertEquals(listOf("123456789012345", "hello world"), wrapped)

        val unbreakable = wrapText("abcdefghij", 4)
        assertEquals(listOf("abcd", "efgh", "ij"), unbreakable)

        val tiny = wrapText("a b", 1)
        assertEquals(listOf("a", " ", "b"), tiny)
    }
}
