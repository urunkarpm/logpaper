package com.uprasenjeet.logpaper.data

import java.util.concurrent.ConcurrentLinkedQueue

class ErrorAnalyticsTracker(private val timeProvider: () -> Long = System::currentTimeMillis) {
    private val timestampsE = ConcurrentLinkedQueue<Long>()
    private val timestampsW = ConcurrentLinkedQueue<Long>()

    fun track(level: Char) {
        val now = timeProvider()
        when (level) {
            'E', 'F' -> timestampsE.add(now)
            'W' -> timestampsW.add(now)
        }
        cleanOld(now)
    }

    private fun cleanOld(now: Long) {
        val threshold = now - 60_000L
        while ((timestampsE.peek() ?: Long.MAX_VALUE) < threshold) {
            timestampsE.poll()
        }
        while ((timestampsW.peek() ?: Long.MAX_VALUE) < threshold) {
            timestampsW.poll()
        }
    }

    fun getErrorsPerMinute(): Int {
        cleanOld(timeProvider())
        return timestampsE.size
    }

    fun getWarningsPerMinute(): Int {
        cleanOld(timeProvider())
        return timestampsW.size
    }
}
