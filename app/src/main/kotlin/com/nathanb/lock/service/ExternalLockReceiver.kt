package com.nathanb.lock.service

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nathanb.lock.BuildConfig
import com.nathanb.lock.LockApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Lets another app (Tasker, Home Assistant, adb) START a lock:
 *
 *     adb shell am broadcast -a <applicationId>.action.LOCK -p <applicationId>
 *
 * Optional extras: [EXTRA_PROFILE_ID] (long) or [EXTRA_PROFILE_NAME] (string). Without
 * them the default profile starts.
 *
 * Exported without a permission on purpose: Tasker and adb cannot hold a custom
 * permission. The guards are:
 * - the user must switch it on in Settings > Automation (off by default);
 * - it only starts a session, never ends or changes one (a running session wins);
 * - it never starts a no-escape profile, so the user can always end the session
 *   with the tag, an emergency unlock or the safety timeout.
 *
 * For an ordered broadcast (adb's `am broadcast` is one) the result code is
 * [Activity.RESULT_OK] when a lock started, else [Activity.RESULT_CANCELED], and the
 * result data names the [BackgroundLock.Result].
 */
class ExternalLockReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_LOCK) return
        val profileId = intent.getLongExtra(EXTRA_PROFILE_ID, -1L).takeIf { it > 0L }
        val profileName = intent.getStringExtra(EXTRA_PROFILE_NAME)
        val ordered = isOrderedBroadcast

        val pendingResult = goAsync()
        val app = context.applicationContext as LockApplication
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val result = withTimeoutOrNull(RECEIVER_TIMEOUT_MS) {
                    BackgroundLock.start(
                        context = app,
                        source = "broadcast",
                        enabled = app.repository.externalLockEnabled.first(),
                        profileId = profileId,
                        profileName = profileName,
                        allowNoEscape = false,
                    )
                }
                if (ordered) {
                    pendingResult.resultCode =
                        if (result == BackgroundLock.Result.STARTED) Activity.RESULT_OK else Activity.RESULT_CANCELED
                    pendingResult.resultData = result?.name ?: "TIMEOUT"
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        /** `<applicationId>.action.LOCK`, so the fork and the official app never share it. */
        const val ACTION_LOCK = "${BuildConfig.APPLICATION_ID}.action.LOCK"
        const val EXTRA_PROFILE_ID = "profile_id"
        const val EXTRA_PROFILE_NAME = "profile_name"
        private const val RECEIVER_TIMEOUT_MS = 8_000L
    }
}
