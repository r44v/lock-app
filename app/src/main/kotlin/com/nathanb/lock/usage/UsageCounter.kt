package com.nathanb.lock.usage

import java.time.ZonedDateTime

/**
 * A daily time budget for one or more apps. The apps share the budget: time in any of
 * them counts, and time two of them are in front together (split screen) counts once.
 */
data class UsageLimit(
    val id: Long,
    val packages: Set<String>,
    val limitMinutes: Int,
) {
    val limitMs: Long get() = limitMinutes * UsageCounter.MINUTE_MS
}

/** One foreground change, read from UsageStatsManager. */
data class ForegroundEvent(
    val packageName: String,
    val className: String?,
    val timeMs: Long,
    val kind: Kind,
) {
    enum class Kind {
        /** An activity came to the front (ACTIVITY_RESUMED). */
        START,
        /** An activity left the front (ACTIVITY_PAUSED). */
        STOP,
        /** The device shut down: every app left the front. */
        STOP_ALL,
    }
}

/**
 * Pure usage-limit logic, unit-tested. No Android types: the events come in as
 * [ForegroundEvent] and the clock as arguments.
 *
 * Reset rule: the counter is the total of the current local day, so it starts again at
 * local midnight. Switching to another app pauses the counter, it never resets it.
 */
object UsageCounter {

    /** Local midnight that starts the day of [now], in epoch millis. */
    fun dayStartMillis(now: ZonedDateTime): Long =
        now.toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli()

    /** Local midnight that ends the day of [now], in epoch millis (DST-safe). */
    fun nextDayStartMillis(now: ZonedDateTime): Long =
        now.toLocalDate().plusDays(1).atStartOfDay(now.zone).toInstant().toEpochMilli()

    /** Key of the day of [now], to remember that a limit already fired today. */
    fun dayKey(now: ZonedDateTime): Long = now.toLocalDate().toEpochDay()

    /**
     * Total time in [windowStart, now] in which at least one activity of [packages] was
     * in front. An activity whose first event in the window is a STOP was already in
     * front at [windowStart] (it opened before midnight), so it counts from there.
     * An activity still in front at the end counts up to [now].
     */
    fun foregroundMs(
        events: List<ForegroundEvent>,
        packages: Set<String>,
        windowStart: Long,
        now: Long,
    ): Long {
        if (now <= windowStart) return 0L
        val relevant = events
            .filter { it.kind == ForegroundEvent.Kind.STOP_ALL || it.packageName in packages }
            .filter { it.timeMs in windowStart..now }
            .sortedBy { it.timeMs }

        val open = mutableSetOf<Pair<String, String?>>()
        val seen = mutableSetOf<Pair<String, String?>>()
        for (event in relevant) {
            if (event.kind == ForegroundEvent.Kind.STOP_ALL) continue
            val activity = event.packageName to event.className
            if (seen.add(activity) && event.kind == ForegroundEvent.Kind.STOP) open += activity
        }

        var total = 0L
        var openSince: Long? = if (open.isNotEmpty()) windowStart else null
        for (event in relevant) {
            val activity = event.packageName to event.className
            when (event.kind) {
                ForegroundEvent.Kind.START -> {
                    if (open.isEmpty()) openSince = event.timeMs
                    open += activity
                }
                ForegroundEvent.Kind.STOP -> {
                    if (open.remove(activity) && open.isEmpty()) {
                        total += event.timeMs - (openSince ?: event.timeMs)
                        openSince = null
                    }
                }
                ForegroundEvent.Kind.STOP_ALL -> {
                    if (open.isNotEmpty()) {
                        total += event.timeMs - (openSince ?: event.timeMs)
                        open.clear()
                        openSince = null
                    }
                }
            }
        }
        openSince?.let { total += now - it }
        return total
    }

    /** What the watcher must do for one limit. */
    sealed interface Check {
        /** The budget is used: start the lock now. */
        data object Fire : Check
        /** Budget left: check again after [remainingMs] of use at the earliest. */
        data class Wait(val remainingMs: Long) : Check
        /** The limit already started a lock today: nothing until midnight. */
        data object DoneToday : Check
    }

    fun check(limit: UsageLimit, usedMs: Long, firedToday: Boolean): Check = when {
        firedToday -> Check.DoneToday
        usedMs >= limit.limitMs -> Check.Fire
        else -> Check.Wait(limit.limitMs - usedMs)
    }

    // --- DataStore encoding (newline-joined like the rest of LockRepository) ---
    // Safe: package names never contain ';', ',' or newlines.

    fun encodeLimits(limits: List<UsageLimit>): String =
        limits.joinToString("\n") { "${it.id};${it.limitMinutes};${it.packages.sorted().joinToString(",")}" }

    /** Malformed lines are skipped, never fatal. */
    fun decodeLimits(encoded: String?): List<UsageLimit> {
        if (encoded.isNullOrBlank()) return emptyList()
        return encoded.split('\n').mapNotNull { line ->
            val parts = line.split(';')
            if (parts.size != 3) return@mapNotNull null
            val id = parts[0].toLongOrNull() ?: return@mapNotNull null
            val minutes = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return@mapNotNull null
            val packages = parts[2].split(',').filter { it.isNotBlank() }.toSet()
            if (packages.isEmpty()) null else UsageLimit(id, packages, minutes)
        }
    }

    /** limit id -> day key of the last lock it started. */
    fun encodeFired(fired: Map<Long, Long>): String =
        fired.entries.joinToString("\n") { "${it.key}=${it.value}" }

    fun decodeFired(encoded: String?): Map<Long, Long> {
        if (encoded.isNullOrBlank()) return emptyMap()
        return encoded.split('\n').mapNotNull { line ->
            val (id, day) = line.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
            (id.toLongOrNull() ?: return@mapNotNull null) to (day.toLongOrNull() ?: return@mapNotNull null)
        }.toMap()
    }

    const val MINUTE_MS = 60_000L
}
