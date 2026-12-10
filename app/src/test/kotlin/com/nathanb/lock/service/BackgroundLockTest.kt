package com.nathanb.lock.service

import com.nathanb.lock.data.model.Profile
import com.nathanb.lock.data.model.ProfileType
import com.nathanb.lock.service.BackgroundLock.Result
import org.junit.Assert.assertEquals
import org.junit.Test

/** Guards of a lock started without a screen (other apps, usage limits). */
class BackgroundLockTest {

    private val standard = Profile(id = 1, name = "Work", blockedPackages = listOf("com.example.video"))
    private val noEscape = standard.copy(id = 2, type = ProfileType.NO_ESCAPE.value, durationMs = 60_000L)
    private val empty = standard.copy(id = 3, blockedPackages = emptyList())

    private fun decide(
        enabled: Boolean = true,
        isLocked: Boolean = false,
        profile: Profile? = standard,
        extra: Set<String> = emptySet(),
        allowNoEscape: Boolean = false,
    ) = BackgroundLock.decide(enabled, isLocked, profile, extra, allowNoEscape)

    @Test
    fun `starts a standard profile when allowed and idle`() {
        assertEquals(Result.STARTED, decide())
    }

    @Test
    fun `does nothing while the user has not switched it on`() {
        assertEquals(Result.DISABLED, decide(enabled = false))
    }

    @Test
    fun `never replaces or changes a running session`() {
        assertEquals(Result.ALREADY_LOCKED, decide(isLocked = true))
        assertEquals(Result.ALREADY_LOCKED, decide(isLocked = true, profile = noEscape, allowNoEscape = true))
    }

    @Test
    fun `unknown profile is refused, not replaced by the default`() {
        assertEquals(Result.NO_PROFILE, decide(profile = null))
    }

    @Test
    fun `other apps cannot start a no-escape profile`() {
        assertEquals(Result.NO_ESCAPE_REFUSED, decide(profile = noEscape))
    }

    @Test
    fun `the app itself may start a no-escape profile`() {
        assertEquals(Result.STARTED, decide(profile = noEscape, allowNoEscape = true))
    }

    @Test
    fun `a profile that blocks nothing starts only with extra packages`() {
        assertEquals(Result.NOTHING_TO_BLOCK, decide(profile = empty))
        assertEquals(Result.STARTED, decide(profile = empty, extra = setOf("com.example.video")))
    }

    @Test
    fun `a websites-only profile is enough`() {
        val websites = empty.copy(blockedDomains = listOf("example.com"))
        assertEquals(Result.STARTED, decide(profile = websites))
    }
}
