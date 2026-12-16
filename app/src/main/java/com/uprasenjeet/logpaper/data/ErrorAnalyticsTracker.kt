package com.uprasenjeet.logpaper.data

/**
 * Thread-safe rolling 60-second tracker for warning and error/fatal log rates.
 */
class ErrorAnalyticsTracker(private val timeProvider: () -> Long = System::currentTimeMillis) {
    private val lock = Any()
    private val timestampsE = ArrayDeque<Long>()
    private val timestampsW = ArrayDeque<Long>()

    fun track(level: Char) {
        val isError = level == 'E' || level == 'F' || level == 'A'
        val isWarn = level == 'W'
        if (!isError && !isWarn) return

        val now = timeProvider()
        synchronized(lock) {
            if (isError) {
                timestampsE.addLast(now)
            } else {
                timestampsW.addLast(now)
            }
            cleanOldLocked(now)
        }
    }

    private fun cleanOldLocked(now: Long) {
        val threshold = now - 60_000L
        while (timestampsE.isNotEmpty() && timestampsE.first() < threshold) {
            timestampsE.removeFirst()
        }
        while (timestampsW.isNotEmpty() && timestampsW.first() < threshold) {
            timestampsW.removeFirst()
        }
    }

    fun getErrorsPerMinute(): Int {
        val now = timeProvider()
        synchronized(lock) {
            cleanOldLocked(now)
            return timestampsE.size
        }
    }

    fun getWarningsPerMinute(): Int {
        val now = timeProvider()
        synchronized(lock) {
            cleanOldLocked(now)
            return timestampsW.size
        }
    }
}
