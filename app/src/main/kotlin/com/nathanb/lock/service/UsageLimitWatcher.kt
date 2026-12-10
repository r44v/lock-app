package com.nathanb.lock.service

import android.content.Context
import android.util.Log
import com.nathanb.lock.BuildConfig
import com.nathanb.lock.LockApplication
import com.nathanb.lock.usage.UsageCounter
import com.nathanb.lock.usage.UsageStatsSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZonedDateTime
import kotlin.coroutines.coroutineContext

/**
 * Starts a lock when an app with a usage limit has used its daily time.
 *
 * Battery: there is no polling loop. [AppBlockerService] already gets an event each
 * time the app in front changes and passes it to [onForeground]. Only while a limited
 * app is in front does a single coroutine wait, and it waits until the moment its
 * budget can run out (or midnight). The daily total itself comes from
 * UsageStatsManager, so it stays right after a restart and when the user switches apps.
 */
class UsageLimitWatcher(
    private val context: Context,
    private val scope: CoroutineScope,
) {
    private var job: Job? = null
    private var watchedPackage: String? = null

    /** The activity in front changed to [packageName]. */
    fun onForeground(packageName: String) {
        if (packageName == watchedPackage && job?.isActive == true) return
        job?.cancel()
        watchedPackage = packageName
        job = scope.launch(Dispatchers.IO) { watch(packageName) }
    }

    fun stop() {
        job?.cancel()
        job = null
        watchedPackage = null
    }

    private suspend fun watch(packageName: String) {
        val app = context.applicationContext as LockApplication
        val repository = app.repository
        while (coroutineContext.isActive) {
            val limits = repository.usageLimits.first().filter { packageName in it.packages }
            if (limits.isEmpty()) return
            // A running session already blocks; when it ends the user opens the app again
            // and that event starts a new check.
            if (repository.getLockState().isLocked) return
            if (!UsageStatsSource.hasPermission(app)) {
                if (BuildConfig.DEBUG) Log.d(TAG, "No usage access, limit not checked")
                return
            }

            val now = ZonedDateTime.now()
            val nowMs = now.toInstant().toEpochMilli()
            val dayStart = UsageCounter.dayStartMillis(now)
            val today = UsageCounter.dayKey(now)
            val fired = repository.getUsageLimitsFired()
            val packages = limits.flatMap { it.packages }.toSet()
            val events = UsageStatsSource.events(app, dayStart, nowMs, packages)

            var nextCheckMs = UsageCounter.nextDayStartMillis(now) - nowMs
            for (limit in limits) {
                val used = UsageCounter.foregroundMs(events, limit.packages, dayStart, nowMs)
                when (val check = UsageCounter.check(limit, used, fired[limit.id] == today)) {
                    UsageCounter.Check.Fire -> {
                        // Not cancellable: the lock sends the user home, and that window
                        // event cancels this job before the day could be marked.
                        withContext(NonCancellable) {
                            val result = BackgroundLock.start(
                                context = app,
                                source = "usage-limit",
                                enabled = true,
                                extraPackages = limit.packages,
                                allowNoEscape = true,
                            )
                            if (result == BackgroundLock.Result.STARTED) {
                                repository.markUsageLimitFired(limit.id, today)
                            }
                        }
                        return
                    }
                    is UsageCounter.Check.Wait -> nextCheckMs = minOf(nextCheckMs, check.remainingMs)
                    UsageCounter.Check.DoneToday -> Unit
                }
            }
            // The wait runs on the uptime clock, which stops in deep sleep; the app is not
            // in use then either, and the next round recomputes the real total anyway.
            if (BuildConfig.DEBUG) Log.d(TAG, "Next usage check in ${nextCheckMs / 1000}s")
            delay(nextCheckMs.coerceAtLeast(MIN_CHECK_INTERVAL_MS))
        }
    }

    private companion object {
        const val TAG = "UsageLimitWatcher"

        /** Floor between two checks, in case the usage history lags behind a little. */
        const val MIN_CHECK_INTERVAL_MS = 15_000L
    }
}
