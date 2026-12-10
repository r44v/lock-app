package com.nathanb.lock.usage

import com.nathanb.lock.usage.ForegroundEvent.Kind.START
import com.nathanb.lock.usage.ForegroundEvent.Kind.STOP
import com.nathanb.lock.usage.ForegroundEvent.Kind.STOP_ALL
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class UsageCounterTest {

    private val zone = ZoneId.of("Europe/Amsterdam")
    private val min = UsageCounter.MINUTE_MS
    private val yt = "com.google.android.youtube"
    private val insta = "com.instagram.android"
    private val other = "com.example.mail"

    // 2026-03-10 00:00 local; all event times below are minutes after this midnight.
    private val day = ZonedDateTime.of(2026, 3, 10, 0, 0, 0, 0, zone)
    private val midnight = day.toInstant().toEpochMilli()
    private fun at(minutes: Long) = midnight + minutes * min
    private fun ev(pkg: String, minutes: Long, kind: ForegroundEvent.Kind, cls: String = "Main") =
        ForegroundEvent(pkg, cls, at(minutes), kind)

    private fun used(events: List<ForegroundEvent>, packages: Set<String>, nowMinutes: Long) =
        UsageCounter.foregroundMs(events, packages, midnight, at(nowMinutes)) / min

    @Test
    fun `switching to another app pauses the counter but does not reset it`() {
        val events = listOf(
            ev(yt, 600, START), ev(yt, 620, STOP),       // 20 min
            ev(other, 620, START), ev(other, 650, STOP), // mail in between
            ev(yt, 650, START), ev(yt, 675, STOP),       // 25 min
        )
        assertEquals(45, used(events, setOf(yt), 700))
    }

    @Test
    fun `an app still in front counts up to now`() {
        val events = listOf(ev(yt, 600, STOP), ev(yt, 610, START))
        // 00:00-10:00 open since before midnight (first event is a STOP), then 10:10-now
        assertEquals(600 + 5, used(events, setOf(yt), 615))
    }

    @Test
    fun `an app opened before midnight counts only from midnight`() {
        val events = listOf(ev(yt, 30, STOP))
        assertEquals(30, used(events, setOf(yt), 60))
    }

    @Test
    fun `events before midnight are ignored, so the counter resets each day`() {
        val events = listOf(
            ForegroundEvent(yt, "Main", midnight - 120 * min, START),
            ForegroundEvent(yt, "Main", midnight - 10 * min, STOP),
            ev(yt, 100, START), ev(yt, 105, STOP),
        )
        assertEquals(5, used(events, setOf(yt), 200))
    }

    @Test
    fun `apps in one limit share the budget and overlap counts once`() {
        val events = listOf(
            ev(yt, 0, START), ev(insta, 5, START), // split screen from 5 to 10
            ev(yt, 10, STOP), ev(insta, 15, STOP),
            ev(insta, 30, START), ev(insta, 40, STOP),
        )
        assertEquals(25, used(events, setOf(yt, insta), 60))
    }

    @Test
    fun `moving between activities of one app keeps counting`() {
        val events = listOf(
            ev(yt, 0, START, "Home"), ev(yt, 10, START, "Player"), ev(yt, 10, STOP, "Home"),
            ev(yt, 30, STOP, "Player"),
        )
        assertEquals(30, used(events, setOf(yt), 60))
    }

    @Test
    fun `device shutdown closes every app`() {
        val events = listOf(
            ev(yt, 0, START),
            ForegroundEvent("android", null, at(20), STOP_ALL),
            ev(yt, 40, START), ev(yt, 50, STOP),
        )
        assertEquals(30, used(events, setOf(yt), 60))
    }

    @Test
    fun `other apps never count`() {
        val events = listOf(ev(other, 0, START), ev(other, 50, STOP))
        assertEquals(0, used(events, setOf(yt), 60))
    }

    @Test
    fun `check fires at the limit, waits before it, and fires once a day`() {
        val limit = UsageLimit(1, setOf(yt), 60)
        assertEquals(UsageCounter.Check.Wait(15 * min), UsageCounter.check(limit, 45 * min, firedToday = false))
        assertEquals(UsageCounter.Check.Fire, UsageCounter.check(limit, 60 * min, firedToday = false))
        assertEquals(UsageCounter.Check.Fire, UsageCounter.check(limit, 90 * min, firedToday = false))
        assertEquals(UsageCounter.Check.DoneToday, UsageCounter.check(limit, 90 * min, firedToday = true))
    }

    @Test
    fun `day boundaries follow local midnight, also on a DST day`() {
        val noon = ZonedDateTime.of(2026, 3, 29, 12, 0, 0, 0, zone) // clocks go forward at 02:00
        val start = UsageCounter.dayStartMillis(noon)
        val end = UsageCounter.nextDayStartMillis(noon)
        assertEquals(23 * 60 * min, end - start)
        assertEquals(UsageCounter.dayKey(noon), UsageCounter.dayKey(noon.withHour(23)))
        assertEquals(UsageCounter.dayKey(noon) + 1, UsageCounter.dayKey(noon.plusDays(1)))
    }

    @Test
    fun `limits survive an encode-decode round trip and bad lines are skipped`() {
        val limits = listOf(UsageLimit(1, setOf(yt), 60), UsageLimit(2, setOf(yt, insta), 30))
        val encoded = UsageCounter.encodeLimits(limits)
        assertEquals(limits, UsageCounter.decodeLimits(encoded))
        assertEquals(limits, UsageCounter.decodeLimits("$encoded\ngarbage\n3;0;$yt\n4;10;"))
    }

    @Test
    fun `fired days survive an encode-decode round trip`() {
        val fired = mapOf(1L to 20_000L, 2L to 20_001L)
        assertEquals(fired, UsageCounter.decodeFired(UsageCounter.encodeFired(fired)))
        assertEquals(emptyMap<Long, Long>(), UsageCounter.decodeFired(null))
    }
}
