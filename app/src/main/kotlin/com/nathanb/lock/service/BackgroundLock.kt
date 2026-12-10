package com.nathanb.lock.service

import android.content.Context
import android.util.Log
import com.nathanb.lock.LockApplication
import com.nathanb.lock.data.model.Profile
import com.nathanb.lock.data.model.ProfileType
import kotlinx.coroutines.flow.first

/**
 * Starts a lock without a screen: from another app ([ExternalLockReceiver]) or when a
 * usage limit runs out. Same steps as the schedule engine:
 * persist the session, then post the notification and arm the timeout. There is no
 * grace period, because that is a UI countdown of the home screen.
 *
 * This only ever STARTS a lock. Ending or changing a session stays with the NFC tag
 * and the in-app controls.
 */
object BackgroundLock {

    private const val TAG = "BackgroundLock"

    enum class Result {
        STARTED,
        /** The user did not allow other apps to start a lock. */
        DISABLED,
        /** A session already runs: it is never replaced or changed. */
        ALREADY_LOCKED,
        /** No profile with this id or name, or no default profile. */
        NO_PROFILE,
        /** The profile blocks nothing and there are no extra packages. */
        NOTHING_TO_BLOCK,
        /** A no-escape profile cannot be started by another app. */
        NO_ESCAPE_REFUSED,
    }

    /**
     * Pure decision, unit-tested. [allowNoEscape] is false for other apps: a no-escape
     * session cannot be ended early, so a hostile app could lock the user out for the
     * profile's whole duration.
     */
    fun decide(
        enabled: Boolean,
        isLocked: Boolean,
        profile: Profile?,
        extraPackages: Set<String>,
        allowNoEscape: Boolean,
    ): Result = when {
        !enabled -> Result.DISABLED
        isLocked -> Result.ALREADY_LOCKED
        profile == null -> Result.NO_PROFILE
        !allowNoEscape && ProfileType.fromValue(profile.type) == ProfileType.NO_ESCAPE ->
            Result.NO_ESCAPE_REFUSED
        profile.blockedPackages.isEmpty() && profile.blockedDomains.isEmpty() && extraPackages.isEmpty() ->
            Result.NOTHING_TO_BLOCK
        else -> Result.STARTED
    }

    /**
     * Resolves the profile ([profileId] first, then [profileName], then the default
     * profile) and starts the session when [decide] allows it.
     */
    suspend fun start(
        context: Context,
        source: String,
        enabled: Boolean,
        profileId: Long? = null,
        profileName: String? = null,
        extraPackages: Set<String> = emptySet(),
        allowNoEscape: Boolean,
    ): Result {
        val repository = (context.applicationContext as LockApplication).repository
        val profile = when {
            profileId != null -> repository.getProfile(profileId)
            !profileName.isNullOrBlank() -> repository.profiles.first()
                .firstOrNull { it.name.equals(profileName.trim(), ignoreCase = true) }
            else -> repository.getDefaultProfile()
        }
        val state = repository.getLockState()
        val result = decide(enabled, state.isLocked, profile, extraPackages, allowNoEscape)
        if (result == Result.STARTED && profile != null) {
            repository.startLockSession(profile.id, extraPackages)
            SessionNotifier.start(context)
        }
        // No user data in the log: only the source, the result and the profile id.
        Log.i(TAG, "Lock request from $source: $result (profile=${profile?.id})")
        return result
    }
}
