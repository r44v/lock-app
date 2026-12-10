package com.nathanb.lock.usage

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.provider.Settings

/**
 * Reads foreground changes from UsageStatsManager. The system keeps this history, so the
 * daily total survives a restart of Lock or of the phone, and Lock never has to run a
 * timer while the limited app is not in front.
 */
object UsageStatsSource {

    /** "Usage access" (PACKAGE_USAGE_STATS), which the user grants in system settings. */
    fun hasPermission(context: Context): Boolean {
        val appOps = context.getSystemService(AppOpsManager::class.java)
        val mode = appOps.unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS,
            Process.myUid(),
            context.packageName,
        )
        return if (mode == AppOpsManager.MODE_DEFAULT) {
            context.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
        } else {
            mode == AppOpsManager.MODE_ALLOWED
        }
    }

    /** Opens the usage access page of this app, or the list when the device has no such page. */
    fun openSettings(context: Context) {
        val base = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(Intent(base).setData(Uri.parse("package:${context.packageName}")))
        } catch (_: ActivityNotFoundException) {
            context.startActivity(base)
        }
    }

    /** Foreground events of [packages] (and device shutdowns) between [beginMs] and [endMs]. */
    fun events(context: Context, beginMs: Long, endMs: Long, packages: Set<String>): List<ForegroundEvent> {
        val usm = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val result = mutableListOf<ForegroundEvent>()
        val query = usm.queryEvents(beginMs, endMs) ?: return emptyList()
        val event = UsageEvents.Event()
        while (query.hasNextEvent()) {
            query.getNextEvent(event)
            val kind = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> ForegroundEvent.Kind.START
                UsageEvents.Event.ACTIVITY_PAUSED -> ForegroundEvent.Kind.STOP
                UsageEvents.Event.DEVICE_SHUTDOWN -> ForegroundEvent.Kind.STOP_ALL
                else -> continue
            }
            val pkg = event.packageName ?: continue
            if (kind != ForegroundEvent.Kind.STOP_ALL && pkg !in packages) continue
            result += ForegroundEvent(pkg, event.className, event.timeStamp, kind)
        }
        return result
    }
}
