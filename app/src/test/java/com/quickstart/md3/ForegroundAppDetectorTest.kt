package com.quickstart.md3

import com.quickstart.md3.backtap.ForegroundAppDetector
import com.quickstart.md3.backtap.UsageEventRecord
import com.quickstart.md3.data.AppSettings
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundAppDetectorTest {

    @Test
    fun resolveForegroundReturnsLatestResumedAndIgnoresPausedStopped() {
        val events = listOf(
            UsageEventRecord("com.tencent.mm", 1, 1000L),
            UsageEventRecord("com.miHoYo.Yuanshen", 1, 2000L),
            UsageEventRecord("com.tencent.mm", 2, 2100L), // PAUSED
            UsageEventRecord("com.tencent.mm", 23, 2200L) // STOPPED
        )
        assertEquals(
            "com.miHoYo.Yuanshen",
            ForegroundAppDetector.resolveForegroundFromEvents(events, setOf("com.miHoYo.Yuanshen"))
        )
    }

    @Test
    fun resolveForegroundUpdatesAfterExitingDisabledAppToLauncher() {
        val events = listOf(
            UsageEventRecord("com.miHoYo.Yuanshen", 1, 1000L),
            UsageEventRecord("com.miHoYo.Yuanshen", 2, 2000L),
            UsageEventRecord("com.android.launcher", 1, 2100L)
        )
        assertEquals(
            "com.android.launcher",
            ForegroundAppDetector.resolveForegroundFromEvents(events, setOf("com.miHoYo.Yuanshen"))
        )
    }

    @Test
    fun resolveForegroundIgnoresSystemUiUnlessExplicitlyDisabled() {
        val events = listOf(
            UsageEventRecord("com.miHoYo.Yuanshen", 1, 1000L),
            UsageEventRecord("com.android.systemui", 1, 2000L)
        )
        assertEquals(
            "com.miHoYo.Yuanshen",
            ForegroundAppDetector.resolveForegroundFromEvents(events, setOf("com.miHoYo.Yuanshen"))
        )
        assertEquals(
            "com.android.systemui",
            ForegroundAppDetector.resolveForegroundFromEvents(events, setOf("com.android.systemui"))
        )
    }

    @Test
    fun resolveForegroundReturnsNullWhenEmptyOrNoResumedEvents() {
        assertNull(ForegroundAppDetector.resolveForegroundFromEvents(emptyList(), emptySet()))
        val onlyPaused = listOf(UsageEventRecord("com.tencent.mm", 2, 1000L))
        assertNull(ForegroundAppDetector.resolveForegroundFromEvents(onlyPaused, setOf("com.tencent.mm")))
    }

    @Test
    fun appSettingsBackTapDisabledPackagesRoundTripAndDefaultEmpty() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val legacy = json.decodeFromString<AppSettings>("{}")
        assertTrue(legacy.backTapDisabledPackages.isEmpty())

        val configured = AppSettings(backTapDisabledPackages = setOf("com.tencent.tmgp.sgame", "com.android.camera"))
        val encoded = json.encodeToString(configured)
        val decoded = json.decodeFromString<AppSettings>(encoded)
        assertEquals(setOf("com.tencent.tmgp.sgame", "com.android.camera"), decoded.backTapDisabledPackages)
    }
}
