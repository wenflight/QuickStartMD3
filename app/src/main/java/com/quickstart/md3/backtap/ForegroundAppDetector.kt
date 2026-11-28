package com.quickstart.md3.backtap

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings

data class UsageEventRecord(
    val packageName: String,
    val eventType: Int,
    val timeStampMs: Long
)

/**
 * Queries the current foreground package on-demand via UsageStatsManager only when
 * a back-tap candidate occurs, avoiding AccessibilityService and background polling.
 */
object ForegroundAppDetector {

    private const val SYSTEM_UI_PACKAGE = "com.android.systemui"
    private const val EVENT_ACTIVITY_RESUMED = 1
    private val LOOKBACK_WINDOWS_MS = longArrayOf(
        60_000L,
        3_600_000L,
        86_400_000L
    )

    fun hasUsageStatsPermission(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageAccessSettings(context: Context) {
        val withPackage = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val started = runCatching { context.startActivity(withPackage) }.isSuccess
        if (!started) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
    }

    fun getForegroundPackage(context: Context, disabledPackages: Set<String>): String? {
        if (!hasUsageStatsPermission(context)) return null
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return null
        val now = System.currentTimeMillis()

        for (windowMs in LOOKBACK_WINDOWS_MS) {
            val events = usm.queryEvents(now - windowMs, now) ?: continue
            val records = ArrayList<UsageEventRecord>(32)
            val event = UsageEvents.Event()
            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                if (event.eventType == EVENT_ACTIVITY_RESUMED && !event.packageName.isNullOrBlank()) {
                    records.add(
                        UsageEventRecord(
                            packageName = event.packageName,
                            eventType = event.eventType,
                            timeStampMs = event.timeStamp
                        )
                    )
                }
            }
            val resolved = resolveForegroundFromEvents(records, disabledPackages)
            if (resolved != null) return resolved
        }

        val dailyStats = usm.queryUsageStats(
            UsageStatsManager.INTERVAL_DAILY,
            now - 86_400_000L,
            now
        ) ?: return null
        return dailyStats
            .filter { it.lastTimeUsed > 0L && (it.packageName != SYSTEM_UI_PACKAGE || it.packageName in disabledPackages) }
            .maxByOrNull { it.lastTimeUsed }
            ?.packageName
    }

    internal fun resolveForegroundFromEvents(
        events: List<UsageEventRecord>,
        disabledPackages: Set<String>
    ): String? {
        var latestPkg: String? = null
        var latestTs = Long.MIN_VALUE
        for (ev in events) {
            if (ev.eventType != EVENT_ACTIVITY_RESUMED) continue
            if (ev.packageName.isBlank()) continue
            if (ev.packageName == SYSTEM_UI_PACKAGE && ev.packageName !in disabledPackages) continue
            if (ev.timeStampMs >= latestTs) {
                latestTs = ev.timeStampMs
                latestPkg = ev.packageName
            }
        }
        return latestPkg
    }
}
