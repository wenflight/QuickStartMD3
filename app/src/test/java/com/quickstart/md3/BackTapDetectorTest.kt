package com.quickstart.md3

import android.hardware.Sensor
import com.quickstart.md3.backtap.BackTapDetector
import com.quickstart.md3.backtap.FloatRingBuffer
import com.quickstart.md3.backtap.Resample3C
import com.quickstart.md3.backtap.SamsungBackTapDetector
import com.quickstart.md3.backtap.TapClassifier
import com.quickstart.md3.backtap.TapPrediction
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackTapDetectorTest {

    @Test
    fun ringBufferWrapsTrimsAndCopiesWindow() {
        val buf = FloatRingBuffer(5)
        for (i in 1..7) {
            buf.addLast(i.toFloat())
        }
        assertEquals(5, buf.size)

        val all = FloatArray(5)
        buf.copyWindow(0, 5, all, 0)
        assertArrayEquals(floatArrayOf(3f, 4f, 5f, 6f, 7f), all, 1e-6f)

        buf.trimTo(3)
        assertEquals(3, buf.size)
        val trimmed = FloatArray(3)
        buf.copyWindow(0, 3, trimmed, 0)
        assertArrayEquals(floatArrayOf(5f, 6f, 7f), trimmed, 1e-6f)
    }

    @Test
    fun doubleTapTimingWindowRejectsTooCloseOrTooFarAndAcceptsValidWindow() {
        var predictBack = false
        var predictCount = 0
        val fakeClassifier = object : TapClassifier {
            override fun predictClass(features: FloatArray): Int {
                predictCount++
                return if (predictBack) {
                    predictBack = false
                    BackTapDetector.TAP_CLASS_BACK
                } else {
                    BackTapDetector.TAP_CLASS_OTHERS
                }
            }

            override fun close() = Unit
        }

        val detector = BackTapDetector(fakeClassifier)
        detector.configure(sensitivityLevel = 10)

        var ts = 1_000_000_000L
        val stepNs = 2_500_000L

        fun feedIdle(samples: Int): Boolean {
            var triggered = false
            repeat(samples) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0f, 0f, 9.8f, ts)) {
                    triggered = true
                }
                if (detector.onSensorSample(Sensor.TYPE_GYROSCOPE, 0f, 0f, 0f, ts)) {
                    triggered = true
                }
                ts += stepNs
            }
            return triggered
        }

        // Feed baseline samples so resamplers & 64-sample ring buffers warm up.
        feedIdle(80)

        fun feedTapAndDrain(zSpike: Float, tailIdleSamples: Int): Boolean {
            var triggered = false
            predictBack = true
            val wave = floatArrayOf(0f, zSpike, zSpike * 1.5f, zSpike * 0.4f, 0f, 0f)
            for (v in wave) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0f, 0f, 9.8f + v, ts)) {
                    triggered = true
                }
                if (detector.onSensorSample(Sensor.TYPE_GYROSCOPE, 0.2f, 0.2f, 0.2f, ts)) {
                    triggered = true
                }
                ts += stepNs
            }
            if (feedIdle(tailIdleSamples)) triggered = true
            return triggered
        }

        // First tap registers timestamp, should not trigger double tap yet.
        assertFalse(feedTapAndDrain(8.0f, tailIdleSamples = 60))
        assertEquals(1, predictCount)

        // Second tap 220ms later (66 samples * 2.5ms = 165ms + 55ms idle) -> triggers double tap.
        feedIdle(22)
        assertTrue(feedTapAndDrain(8.0f, tailIdleSamples = 60))
        assertEquals(2, predictCount)

        // Wait 600ms (>500ms max gap) so window expires, single tap again should NOT trigger.
        ts += 600_000_000L
        feedIdle(80)
        assertFalse(feedTapAndDrain(8.0f, tailIdleSamples = 60))
        assertEquals(3, predictCount)
    }

    @Test
    fun flatOnTableDetectionTracksInclination() {
        val dummyClassifier = object : TapClassifier {
            override fun predictClass(features: FloatArray): Int = BackTapDetector.TAP_CLASS_OTHERS
            override fun close() = Unit
        }
        val detector = BackTapDetector(dummyClassifier)

        // Flat face up: z ~= 9.8
        detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0f, 0f, 9.8f, 1_000_000_000L)
        assertTrue(detector.isFlatOnTable)

        // Upright held in hand 600ms later: y ~= 9.8, z ~= 0
        detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0f, 9.8f, 0.2f, 1_600_000_000L)
        assertFalse(detector.isFlatOnTable)
    }

    @Test
    fun samsungDetectorRequiresOnlyAccelerometerAndDetectsDoubleTap() {
        var predictCount = 0
        val fakeClassifier = object : TapClassifier {
            override fun predictClass(features: FloatArray): Int {
                assertEquals(288, features.size)
                predictCount++
                return SamsungBackTapDetector.TAP_CLASS_SAMSUNG
            }

            override fun close() = Unit
        }

        val detector = SamsungBackTapDetector(fakeClassifier, sensitivityLevel = 6)
        assertFalse(detector.requiresGyroscope)

        var ts = 1_000_000_000L
        val stepNs = 2_500_000L

        fun feedIdle(samples: Int, y: Float = 9.8f, z: Float = 0.5f): Boolean {
            var hit = false
            repeat(samples) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, y, z, ts)) {
                    hit = true
                }
                ts += stepNs
            }
            return hit
        }

        // Fill 400-sample baseline queue (~1 second at 400Hz).
        assertFalse(feedIdle(420))

        fun feedSingleTapAndDrain(): Boolean {
            var hit = false
            val wave = floatArrayOf(0f, 3.0f, 7.5f, 3.5f, 0f, -2.0f, 0f)
            for (dz in wave) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f + dz, ts)) {
                    hit = true
                }
                ts += stepNs
            }
            if (feedIdle(32)) hit = true
            return hit
        }

        // First tap records timestamp, no double tap yet.
        assertFalse(feedSingleTapAndDrain())
        assertEquals(1, predictCount)

        // Second tap ~220ms later hits double tap.
        feedIdle(50)
        assertTrue(feedSingleTapAndDrain())
        assertEquals(2, predictCount)
        assertFalse(detector.isFlatOnTable)
    }

    @Test
    fun samsungDetectorRejectsWeakDeskVibrationsAndHonorsSensitivity() {
        var predictCount = 0
        val fakeClassifier = object : TapClassifier {
            override fun predictClass(features: FloatArray): Int {
                predictCount++
                return SamsungBackTapDetector.TAP_CLASS_SAMSUNG
            }

            override fun close() = Unit
        }

        val detector = SamsungBackTapDetector(fakeClassifier, sensitivityLevel = 5)
        var ts = 1_000_000_000L
        val stepNs = 2_500_000L

        fun feedIdle(samples: Int): Boolean {
            var hit = false
            repeat(samples) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f, ts)) {
                    hit = true
                }
                ts += stepNs
            }
            return hit
        }

        fun feedPulse(dz: Float): Boolean {
            var hit = false
            val wave = floatArrayOf(0f, dz * 0.5f, dz, dz * 0.45f, 0f, 0f)
            for (v in wave) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f + v, ts)) {
                    hit = true
                }
                ts += stepNs
            }
            if (feedIdle(32)) hit = true
            return hit
        }

        feedIdle(420)

        // Weak desk/keyboard vibrations (dz = 0.8f) should not even invoke ML or trigger at level 5.
        assertFalse(feedPulse(0.8f))
        feedIdle(50)
        assertFalse(feedPulse(0.8f))
        assertEquals(0, predictCount)

        // Moderate-firm tap (dz = 7.5f) triggers at tightened default level 5 (minPeakFloor = 0.16f).
        feedIdle(80)
        assertFalse(feedPulse(7.5f))
        feedIdle(50)
        assertTrue(feedPulse(7.5f))
        assertEquals(2, predictCount)

        // Same tap is rejected at strictest level 0.
        detector.setSensitivity(0)
        predictCount = 0
        feedIdle(120)
        assertFalse(feedPulse(7.5f))
        feedIdle(50)
        assertFalse(feedPulse(7.5f))
        assertEquals(0, predictCount)
    }

    @Test
    fun samsungDetectorRejectsLowConfidencePrediction() {
        var score = 0.50f
        val fakeClassifier = object : TapClassifier {
            override fun predict(features: FloatArray): TapPrediction = TapPrediction(
                classIndex = SamsungBackTapDetector.TAP_CLASS_SAMSUNG,
                topScore = score,
                backScore = score
            )

            override fun predictClass(features: FloatArray): Int = SamsungBackTapDetector.TAP_CLASS_SAMSUNG
            override fun close() = Unit
        }

        val detector = SamsungBackTapDetector(fakeClassifier, sensitivityLevel = 5)
        var ts = 1_000_000_000L
        val stepNs = 2_500_000L

        fun feedIdle(samples: Int): Boolean {
            var hit = false
            repeat(samples) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f, ts)) {
                    hit = true
                }
                ts += stepNs
            }
            return hit
        }

        fun feedStrongTap(): Boolean {
            var hit = false
            val wave = floatArrayOf(0f, 3.0f, 7.5f, 3.5f, 0f, -2.0f, 0f)
            for (dz in wave) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f + dz, ts)) {
                    hit = true
                }
                ts += stepNs
            }
            if (feedIdle(32)) hit = true
            return hit
        }

        feedIdle(420)

        // 0.50 confidence < 0.70 threshold at level 5 -> rejected.
        assertFalse(feedStrongTap())
        feedIdle(50)
        assertFalse(feedStrongTap())

        // Raising sensitivity to 10 (minTapConfidence = 0.35) accepts 0.50 confidence.
        detector.setSensitivity(10)
        feedIdle(120)
        assertFalse(feedStrongTap())
        feedIdle(50)
        assertTrue(feedStrongTap())
    }

    @Test
    fun samsungDetectorDetectsFlatOnTableImmediatelyAndUpTo18Degrees() {
        val dummyClassifier = object : TapClassifier {
            override fun predictClass(features: FloatArray): Int = SamsungBackTapDetector.TAP_CLASS_SAMSUNG
            override fun close() = Unit
        }
        val detector = SamsungBackTapDetector(dummyClassifier)
        var ts = 1_000_000_000L
        val stepNs = 2_500_000L

        // ~11.8 degrees tilt (e.g., phone with camera bump resting on desk).
        repeat(10) {
            detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 2.0f, 0f, 9.6f, ts)
            ts += stepNs
        }
        assertTrue(detector.isFlatOnTable)

        // Upright held in hand quickly clears flat state.
        repeat(100) {
            detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f, ts)
            ts += stepNs
        }
        assertFalse(detector.isFlatOnTable)
    }

    @Test
    fun samsungDetectorRejectsWildlyMismatchedTapAmplitudes() {
        val fakeClassifier = object : TapClassifier {
            override fun predictClass(features: FloatArray): Int = SamsungBackTapDetector.TAP_CLASS_SAMSUNG
            override fun close() = Unit
        }
        val detector = SamsungBackTapDetector(fakeClassifier, sensitivityLevel = 8)
        var ts = 1_000_000_000L
        val stepNs = 2_500_000L

        fun feedIdle(samples: Int): Boolean {
            var hit = false
            repeat(samples) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f, ts)) {
                    hit = true
                }
                ts += stepNs
            }
            return hit
        }

        fun feedPulse(dz: Float): Boolean {
            var hit = false
            val wave = floatArrayOf(0f, dz * 0.5f, dz, dz * 0.45f, 0f, 0f)
            for (v in wave) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f + v, ts)) {
                    hit = true
                }
                ts += stepNs
            }
            if (feedIdle(32)) hit = true
            return hit
        }

        feedIdle(420)
        assertFalse(feedPulse(3.0f))
        feedIdle(50)
        // 6x stronger spike paired with small bump should be rejected by amplitude ratio guard.
        assertFalse(feedPulse(18.0f))
    }

    @Test
    fun columbusDetectorRejectsLowConfidencePrediction() {
        var score = 0.50f
        val fakeClassifier = object : TapClassifier {
            override fun predict(features: FloatArray): TapPrediction = TapPrediction(
                classIndex = BackTapDetector.TAP_CLASS_BACK,
                topScore = score,
                backScore = score
            )

            override fun predictClass(features: FloatArray): Int = BackTapDetector.TAP_CLASS_BACK
            override fun close() = Unit
        }

        val detector = BackTapDetector(fakeClassifier)
        detector.configure(sensitivityLevel = 5)
        var ts = 1_000_000_000L
        val stepNs = 2_500_000L

        fun feedIdle(samples: Int): Boolean {
            var triggered = false
            repeat(samples) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0f, 0f, 9.8f, ts)) triggered = true
                if (detector.onSensorSample(Sensor.TYPE_GYROSCOPE, 0f, 0f, 0f, ts)) triggered = true
                ts += stepNs
            }
            return triggered
        }

        fun feedTap(zSpike: Float): Boolean {
            var triggered = false
            val wave = floatArrayOf(0f, zSpike, zSpike * 1.5f, zSpike * 0.4f, 0f, 0f)
            for (v in wave) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0f, 0f, 9.8f + v, ts)) triggered = true
                if (detector.onSensorSample(Sensor.TYPE_GYROSCOPE, 0.2f, 0.2f, 0.2f, ts)) triggered = true
                ts += stepNs
            }
            if (feedIdle(60)) triggered = true
            return triggered
        }

        feedIdle(80)
        assertFalse(feedTap(8.0f))
        feedIdle(22)
        assertFalse(feedTap(8.0f))

        score = 0.95f
        feedIdle(120)
        assertFalse(feedTap(8.0f))
        feedIdle(22)
        assertTrue(feedTap(8.0f))
    }

    @Test
    fun resample3CInterpolates200HzAnd100HzWithoutNegativeRatio() {
        val intervalNs = 2_500_000L

        // 200Hz input (5ms steps): expect 2 interpolated points per raw sample, monotonically rising.
        val r200 = Resample3C()
        r200.init(0f, 0f, 0f, 0L, intervalNs)
        val out200 = mutableListOf<Float>()
        for (step in 1..4) {
            val t = step * 5_000_000L
            val z = step * 2.0f
            while (r200.update(0f, 0f, z, t)) {
                out200.add(r200.point.z)
            }
        }
        assertEquals(8, out200.size)
        for (i in out200.indices) {
            assertEquals((i + 1) * 1.0f, out200[i], 1e-4f)
            if (i > 0) assertTrue("200Hz non-monotonic at $i: ${out200[i - 1]} -> ${out200[i]}", out200[i] >= out200[i - 1])
        }

        // 100Hz input (10ms steps): expect 4 interpolated points per raw sample, monotonically rising.
        val r100 = Resample3C()
        r100.init(0f, 0f, 0f, 0L, intervalNs)
        val out100 = mutableListOf<Float>()
        for (step in 1..3) {
            val t = step * 10_000_000L
            val z = step * 4.0f
            while (r100.update(0f, 0f, z, t)) {
                out100.add(r100.point.z)
            }
        }
        assertEquals(12, out100.size)
        for (i in out100.indices) {
            assertEquals((i + 1) * 1.0f, out100[i], 1e-4f)
            if (i > 0) assertTrue("100Hz non-monotonic at $i: ${out100[i - 1]} -> ${out100[i]}", out100[i] >= out100[i - 1])
        }
    }

    @Test
    fun samsungDetectorRejectsFrontTapNegativeZRebound() {
        var predictCount = 0
        val fakeClassifier = object : TapClassifier {
            override fun predictClass(features: FloatArray): Int {
                predictCount++
                return SamsungBackTapDetector.TAP_CLASS_SAMSUNG
            }

            override fun close() = Unit
        }
        val detector = SamsungBackTapDetector(fakeClassifier, sensitivityLevel = 5)
        var ts = 1_000_000_000L
        val stepNs = 2_500_000L

        fun feedIdle(samples: Int) {
            repeat(samples) {
                detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f, ts)
                ts += stepNs
            }
        }

        feedIdle(420)

        // Front tap / button press: strong -Z shock immediately followed by smaller +Z rebound.
        val frontReboundWave = floatArrayOf(0f, -10.0f, -12.0f, -12.0f, -8.0f, -2.0f, 3.0f, 2.0f, 0f)
        var hit = false
        for (dz in frontReboundWave) {
            if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f + dz, ts)) {
                hit = true
            }
            ts += stepNs
        }
        repeat(40) {
            if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f, ts)) {
                hit = true
            }
            ts += stepNs
        }
        assertFalse(hit)
        assertEquals(0, predictCount)
    }

    @Test
    fun samsungDetectorRejectsBurstVibration() {
        var predictCount = 0
        val fakeClassifier = object : TapClassifier {
            override fun predictClass(features: FloatArray): Int {
                predictCount++
                return SamsungBackTapDetector.TAP_CLASS_SAMSUNG
            }

            override fun close() = Unit
        }
        val detector = SamsungBackTapDetector(fakeClassifier, sensitivityLevel = 5)
        var ts = 1_000_000_000L
        val stepNs = 2_500_000L

        fun feedIdle(samples: Int): Boolean {
            var hit = false
            repeat(samples) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f, ts)) hit = true
                ts += stepNs
            }
            return hit
        }

        feedIdle(420)

        // Burst vibration: 3 consecutive strong spikes inside a 60ms window -> minorPeaks >= 2.
        val burstWave = floatArrayOf(
            0f, 4f, 8f, 2f, 0f, -2f,
            0f, 4f, 8f, 2f, 0f, -2f,
            0f, 4f, 8f, 2f, 0f, -2f
        )
        var hit = false
        for (dz in burstWave) {
            if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f + dz, ts)) hit = true
            ts += stepNs
        }
        if (feedIdle(32)) hit = true
        assertFalse(hit)
        assertEquals(0, predictCount)

        // A single clean tap shortly after (inside 350ms suppression period) should still be ignored.
        val singleTap = floatArrayOf(0f, 3.0f, 7.5f, 3.5f, 0f, -2.0f, 0f)
        for (dz in singleTap) {
            if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f + dz, ts)) hit = true
            ts += stepNs
        }
        if (feedIdle(32)) hit = true
        assertFalse(hit)
        assertEquals(0, predictCount)
    }

    @Test
    fun samsungDetectorRejectsAmplitudeMismatchOver2_5x() {
        val fakeClassifier = object : TapClassifier {
            override fun predictClass(features: FloatArray): Int = SamsungBackTapDetector.TAP_CLASS_SAMSUNG
            override fun close() = Unit
        }
        val detector = SamsungBackTapDetector(fakeClassifier, sensitivityLevel = 8)
        var ts = 1_000_000_000L
        val stepNs = 2_500_000L

        fun feedIdle(samples: Int): Boolean {
            var hit = false
            repeat(samples) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f, ts)) hit = true
                ts += stepNs
            }
            return hit
        }

        fun feedPulse(dz: Float): Boolean {
            var hit = false
            val wave = floatArrayOf(0f, dz * 0.5f, dz, dz * 0.45f, 0f, 0f)
            for (v in wave) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0.1f, 9.8f, 0.5f + v, ts)) hit = true
                ts += stepNs
            }
            if (feedIdle(32)) hit = true
            return hit
        }

        feedIdle(420)
        assertFalse(feedPulse(4.0f))
        feedIdle(50)
        // 3.0x ratio exceeds tightened MAX_TAP_AMPLITUDE_RATIO = 2.5f.
        assertFalse(feedPulse(12.0f))
    }

    @Test
    fun columbusDetectorRejectsNonZAxisAndAmplitudeMismatch() {
        var predictCount = 0
        val fakeClassifier = object : TapClassifier {
            override fun predict(features: FloatArray): TapPrediction {
                predictCount++
                return TapPrediction(
                    classIndex = BackTapDetector.TAP_CLASS_BACK,
                    topScore = 0.95f,
                    backScore = 0.95f
                )
            }

            override fun predictClass(features: FloatArray): Int = BackTapDetector.TAP_CLASS_BACK
            override fun close() = Unit
        }

        val detector = BackTapDetector(fakeClassifier)
        detector.configure(sensitivityLevel = 5)
        var ts = 1_000_000_000L
        val stepNs = 2_500_000L

        fun feedIdle(samples: Int): Boolean {
            var triggered = false
            repeat(samples) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, 0f, 0f, 9.8f, ts)) triggered = true
                if (detector.onSensorSample(Sensor.TYPE_GYROSCOPE, 0f, 0f, 0f, ts)) triggered = true
                ts += stepNs
            }
            return triggered
        }

        fun feedTap(xSpike: Float, zSpike: Float): Boolean {
            var triggered = false
            val wave = floatArrayOf(0f, 1.0f, 1.5f, 0.4f, 0f, 0f)
            for (k in wave) {
                if (detector.onSensorSample(Sensor.TYPE_ACCELEROMETER, xSpike * k, 0f, 9.8f + zSpike * k, ts)) {
                    triggered = true
                }
                if (detector.onSensorSample(Sensor.TYPE_GYROSCOPE, 0.2f, 0.2f, 0.2f, ts)) {
                    triggered = true
                }
                ts += stepNs
            }
            if (feedIdle(60)) triggered = true
            return triggered
        }

        feedIdle(80)

        // Non-Z-axis dominant shock (X stronger than Z) must be rejected before ML inference.
        assertFalse(feedTap(xSpike = 12.0f, zSpike = 6.0f))
        feedIdle(22)
        assertFalse(feedTap(xSpike = 12.0f, zSpike = 6.0f))
        assertEquals(0, predictCount)

        // Valid Z-axis taps with 3.0x amplitude mismatch (6.0 vs 18.0) must not trigger double tap.
        feedIdle(120)
        assertFalse(feedTap(xSpike = 0f, zSpike = 6.0f))
        feedIdle(22)
        assertFalse(feedTap(xSpike = 0f, zSpike = 18.0f))
        assertEquals(2, predictCount)
    }
}
