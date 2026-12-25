package com.quickstart.md3.backtap

import android.hardware.Sensor
import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.roundToInt
import kotlin.math.sqrt

interface TapDetectorStrategy {
    val requiresGyroscope: Boolean
    val isFlatOnTable: Boolean
    fun setSensitivity(sensitivityLevel: Int)
    fun reset()
    fun onSensorSample(
        sensorType: Int,
        x: Float,
        y: Float,
        z: Float,
        timestampNs: Long
    ): Boolean
}

/**
 * Pure Columbus ML TapRT double-tap pipeline adapted from KieronQuinn/TapTap.
 * Keeps zero Android framework allocations in the 400Hz hot path and computes
 * flat-on-table inclination inline from accelerometer samples.
 */
class BackTapDetector(
    private var classifier: TapClassifier,
    private val onDiagLog: ((String) -> Unit)? = null
) : TapDetectorStrategy {
    override val requiresGyroscope: Boolean = true
    private val resampleAcc = Resample3C()
    private val resampleGyro = Resample3C()
    private val slopeAcc = Slope3C()
    private val slopeGyro = Slope3C()
    private val lowpassAcc = Lowpass3C()
    private val lowpassGyro = Lowpass3C()
    private val highpassAcc = Highpass3C()
    private val highpassGyro = Highpass3C()
    private val lowpassKey = Lowpass1C()
    private val highpassKey = Highpass1C()
    private val peakDetectorPositive = PeakDetector()

    private val xsAcc = FloatRingBuffer(RING_CAPACITY)
    private val ysAcc = FloatRingBuffer(RING_CAPACITY)
    private val zsAcc = FloatRingBuffer(RING_CAPACITY)
    private val xsGyro = FloatRingBuffer(RING_CAPACITY)
    private val ysGyro = FloatRingBuffer(RING_CAPACITY)
    private val zsGyro = FloatRingBuffer(RING_CAPACITY)

    private data class TapEvent(
        val timestampNs: Long,
        val maxAbsZ: Float
    )

    private val featureVector = FloatArray(NUMBER_FEATURE)
    private val backTapEvents = ArrayDeque<TapEvent>(8)
    private var lastCandidateMaxAbsZ = 0f

    private val tmpSlope = Point3f()
    private val tmpLowpass = Point3f()
    private val tmpHighpass = Point3f()

    private var gotAcc = false
    private var gotGyro = false
    private var syncTime = 0L
    private var lastEventTimeNs = 0L
    private var wasPeakApproaching = true

    private var lastFlatCheckNs = 0L
    private var minTapConfidence: Float = CONFIDENCE_THRESHOLDS[DEFAULT_SENSITIVITY_LEVEL]
    private var zDominanceRatio: Float = Z_DOMINANCE_RATIOS[DEFAULT_SENSITIVITY_LEVEL]
    private var minWindowMaxAbsZ: Float = MIN_WINDOW_MAX_ABS_Z[DEFAULT_SENSITIVITY_LEVEL]
    @Volatile
    override var isFlatOnTable: Boolean = false
        private set

    init {
        configure(DEFAULT_SENSITIVITY_LEVEL)
    }

    fun configure(sensitivityLevel: Int) {
        val idx = sensitivityLevel.coerceIn(0, SENSITIVITY_VALUES.lastIndex)
        lowpassAcc.setPara(1.0f)
        lowpassGyro.setPara(1.0f)
        highpassAcc.setPara(0.05f)
        highpassGyro.setPara(0.05f)
        lowpassKey.setPara(0.2f)
        highpassKey.setPara(0.2f)
        peakDetectorPositive.setWindowSize(PEAK_WINDOW_SIZE)
        peakDetectorPositive.setMinNoiseTolerate(SENSITIVITY_VALUES[idx])
        minTapConfidence = CONFIDENCE_THRESHOLDS[idx]
        zDominanceRatio = Z_DOMINANCE_RATIOS[idx]
        minWindowMaxAbsZ = MIN_WINDOW_MAX_ABS_Z[idx]
        reset()
    }

    override fun setSensitivity(sensitivityLevel: Int) {
        val idx = sensitivityLevel.coerceIn(0, SENSITIVITY_VALUES.lastIndex)
        peakDetectorPositive.setMinNoiseTolerate(SENSITIVITY_VALUES[idx])
        minTapConfidence = CONFIDENCE_THRESHOLDS[idx]
        zDominanceRatio = Z_DOMINANCE_RATIOS[idx]
        minWindowMaxAbsZ = MIN_WINDOW_MAX_ABS_Z[idx]
    }

    fun replaceClassifier(newClassifier: TapClassifier) {
        classifier = newClassifier
        reset()
    }

    override fun reset() {
        xsAcc.clear()
        ysAcc.clear()
        zsAcc.clear()
        xsGyro.clear()
        ysGyro.clear()
        zsGyro.clear()
        gotAcc = false
        gotGyro = false
        syncTime = 0L
        lastEventTimeNs = 0L
        wasPeakApproaching = true
        peakDetectorPositive.reset()
        backTapEvents.clear()
        lastCandidateMaxAbsZ = 0f
    }

    override fun onSensorSample(
        sensorType: Int,
        x: Float,
        y: Float,
        z: Float,
        timestampNs: Long
    ): Boolean {
        if (lastEventTimeNs != 0L && timestampNs - lastEventTimeNs > RESUME_GAP_RESET_NS) {
            reset()
        }
        lastEventTimeNs = timestampNs

        when (sensorType) {
            Sensor.TYPE_ACCELEROMETER -> {
                updateFlatOnTable(x, y, z, timestampNs)
                gotAcc = true
                if (syncTime == 0L) {
                    resampleAcc.init(x, y, z, timestampNs, SAMPLING_INTERVAL_NS)
                }
                if (!gotGyro) return false
            }
            Sensor.TYPE_GYROSCOPE -> {
                gotGyro = true
                if (syncTime == 0L) {
                    resampleGyro.init(x, y, z, timestampNs, SAMPLING_INTERVAL_NS)
                }
                if (!gotAcc) return false
            }
            else -> return false
        }

        if (syncTime == 0L) {
            syncTime = timestampNs
            resampleAcc.setSyncTime(syncTime)
            resampleGyro.setSyncTime(syncTime)
            slopeAcc.init(resampleAcc.point)
            slopeGyro.init(resampleGyro.point)
            val zero = Point3f(0f, 0f, 0f)
            lowpassAcc.init(zero)
            lowpassGyro.init(zero)
            highpassAcc.init(zero)
            highpassGyro.init(zero)
            lowpassKey.init(0f)
            highpassKey.init(0f)
            return false
        }

        if (sensorType == Sensor.TYPE_ACCELEROMETER) {
            while (resampleAcc.update(x, y, z, timestampNs)) {
                processAccAndKeySignal()
                val pred = recognizeTapML()
                if (pred.classIndex == TAP_CLASS_BACK && pred.backScore >= minTapConfidence) {
                    backTapEvents.addLast(TapEvent(timestampNs, lastCandidateMaxAbsZ))
                    onDiagLog?.invoke("BackTap recorded (acc) queue=${backTapEvents.size} az=${"%.3f".format(lastCandidateMaxAbsZ)}")
                }
            }
        } else {
            while (resampleGyro.update(x, y, z, timestampNs)) {
                processGyro()
            }
            val pred = recognizeTapML()
            if (pred.classIndex == TAP_CLASS_BACK && pred.backScore >= minTapConfidence) {
                backTapEvents.addLast(TapEvent(timestampNs, lastCandidateMaxAbsZ))
                onDiagLog?.invoke("BackTap recorded (gyro) queue=${backTapEvents.size} az=${"%.3f".format(lastCandidateMaxAbsZ)}")
            }
        }

        if (abs(resampleAcc.tResampledLast - resampleGyro.tResampledLast) > DRIFT_RESET_NS) {
            onDiagLog?.invoke(
                "Reset due to acc/gyro drift=${(resampleAcc.tResampledLast - resampleGyro.tResampledLast) / 1_000_000L}ms"
            )
            reset()
            return false
        }

        return checkDoubleTapTiming(timestampNs) == 2
    }

    private fun updateFlatOnTable(x: Float, y: Float, z: Float, timestampNs: Long) {
        if (timestampNs - lastFlatCheckNs < FLAT_CHECK_INTERVAL_NS) return
        lastFlatCheckNs = timestampNs
        val norm = sqrt(x * x + y * y + z * z)
        if (norm < 1e-3f) return
        val cosZ = (z / norm).coerceIn(-1f, 1f)
        val inclination = Math.toDegrees(acos(cosZ.toDouble())).roundToInt()
        isFlatOnTable = inclination < FLAT_ANGLE_DEG || inclination > 180 - FLAT_ANGLE_DEG
    }

    private fun processAccAndKeySignal() {
        val interval = resampleAcc.interval.coerceAtLeast(1L)
        val scale = SAMPLING_INTERVAL_NS.toFloat() / interval.toFloat()
        slopeAcc.update(resampleAcc.point, scale, tmpSlope)
        lowpassAcc.update(tmpSlope, tmpLowpass)
        highpassAcc.update(tmpLowpass, tmpHighpass)

        xsAcc.addLast(tmpHighpass.x)
        ysAcc.addLast(tmpHighpass.y)
        zsAcc.addLast(tmpHighpass.z)

        val maxWindow = (SIZE_WINDOW_NS / interval).toInt()
        xsAcc.trimTo(maxWindow)
        ysAcc.trimTo(maxWindow)
        zsAcc.trimTo(maxWindow)

        val lKey = lowpassKey.update(tmpSlope.z)
        val hKey = highpassKey.update(lKey)
        peakDetectorPositive.update(hKey)
    }

    private fun processGyro() {
        val interval = resampleGyro.interval.coerceAtLeast(1L)
        val scale = SAMPLING_INTERVAL_NS.toFloat() / interval.toFloat()
        slopeGyro.update(resampleGyro.point, scale, tmpSlope)
        lowpassGyro.update(tmpSlope, tmpLowpass)
        highpassGyro.update(tmpLowpass, tmpHighpass)

        xsGyro.addLast(tmpHighpass.x)
        ysGyro.addLast(tmpHighpass.y)
        zsGyro.addLast(tmpHighpass.z)

        val maxWindow = (SIZE_WINDOW_NS / interval).toInt()
        xsGyro.trimTo(maxWindow)
        ysGyro.trimTo(maxWindow)
        zsGyro.trimTo(maxWindow)
    }

    private fun recognizeTapML(): TapPrediction {
        val resampleInterval = resampleAcc.interval.coerceAtLeast(1L)
        val resampleOffset = ((resampleAcc.tResampledLast - resampleGyro.tResampledLast) / resampleInterval).toInt()
        val majorPeakId = peakDetectorPositive.idMajorPeak
        if (majorPeakId > FRAME_ALIGN_PEAK) {
            wasPeakApproaching = true
        }

        val adjustedPeakId = majorPeakId - 6
        val adjustedGyroStart = adjustedPeakId - resampleOffset
        val accSize = zsAcc.size
        val gyroSize = xsGyro.size

        if (wasPeakApproaching && majorPeakId in 0..FRAME_ALIGN_PEAK) {
            if (adjustedPeakId < 0 ||
                adjustedGyroStart < 0 ||
                adjustedPeakId + SIZE_FEATURE_WINDOW >= accSize ||
                adjustedGyroStart + SIZE_FEATURE_WINDOW > gyroSize
            ) {
                onDiagLog?.invoke(
                    "Peak skipped align: major=$majorPeakId adj=$adjustedPeakId gyroStart=$adjustedGyroStart offset=$resampleOffset accSize=$accSize gyroSize=$gyroSize"
                )
                return TapPrediction(TAP_CLASS_OTHERS)
            }

            wasPeakApproaching = false
            xsAcc.copyWindow(adjustedPeakId, SIZE_FEATURE_WINDOW, featureVector, 0)
            ysAcc.copyWindow(adjustedPeakId, SIZE_FEATURE_WINDOW, featureVector, SIZE_FEATURE_WINDOW)
            zsAcc.copyWindow(adjustedPeakId, SIZE_FEATURE_WINDOW, featureVector, SIZE_FEATURE_WINDOW * 2)
            xsGyro.copyWindow(adjustedGyroStart, SIZE_FEATURE_WINDOW, featureVector, SIZE_FEATURE_WINDOW * 3)
            ysGyro.copyWindow(adjustedGyroStart, SIZE_FEATURE_WINDOW, featureVector, SIZE_FEATURE_WINDOW * 4)
            zsGyro.copyWindow(adjustedGyroStart, SIZE_FEATURE_WINDOW, featureVector, SIZE_FEATURE_WINDOW * 5)

            for (i in (NUMBER_FEATURE / 2) until NUMBER_FEATURE) {
                featureVector[i] *= GYRO_SCALE
            }

            // Physical pre-filtering: Z-axis dominance & minimum amplitude.
            var maxAbsX = 0f
            var maxAbsY = 0f
            var maxAbsZ = 0f
            var posIdx = 0
            var peakPosZ = 0f
            for (i in 0 until SIZE_FEATURE_WINDOW) {
                val vx = abs(featureVector[i])
                val vy = abs(featureVector[SIZE_FEATURE_WINDOW + i])
                val zVal = featureVector[SIZE_FEATURE_WINDOW * 2 + i]
                val vz = abs(zVal)
                if (vx > maxAbsX) maxAbsX = vx
                if (vy > maxAbsY) maxAbsY = vy
                if (vz > maxAbsZ) maxAbsZ = vz
                if (zVal > peakPosZ) {
                    peakPosZ = zVal
                    posIdx = i
                }
            }

            if (maxAbsZ < minWindowMaxAbsZ) {
                onDiagLog?.invoke(
                    "Columbus weak Z: az=${"%.3f".format(maxAbsZ)} reqZ=${"%.3f".format(minWindowMaxAbsZ)}"
                )
                return TapPrediction(TAP_CLASS_OTHERS)
            }

            if (maxAbsZ < maxAbsX * zDominanceRatio || maxAbsZ < maxAbsY * zDominanceRatio) {
                onDiagLog?.invoke(
                    "Columbus non-Z axis: ax=${"%.2f".format(maxAbsX)} ay=${"%.2f".format(maxAbsY)} az=${"%.2f".format(maxAbsZ)} ratio=${"%.2f".format(zDominanceRatio)}"
                )
                return TapPrediction(TAP_CLASS_OTHERS)
            }

            // Reject front-tap / button-press rebound: strong -Z shock preceding the positive Z peak.
            var prePeakMinZ = 0f
            for (i in (posIdx - 8).coerceAtLeast(0) until posIdx) {
                val zVal = featureVector[SIZE_FEATURE_WINDOW * 2 + i]
                if (zVal < prePeakMinZ) prePeakMinZ = zVal
            }
            if (prePeakMinZ < 0f && -prePeakMinZ >= peakPosZ * FRONT_TAP_REBOUND_RATIO) {
                onDiagLog?.invoke(
                    "Columbus front-tap rebound rejected: preMinZ=${"%.3f".format(prePeakMinZ)} peakPosZ=${"%.3f".format(peakPosZ)}"
                )
                return TapPrediction(TAP_CLASS_OTHERS)
            }

            lastCandidateMaxAbsZ = maxAbsZ
            val pred = classifier.predict(featureVector)
            onDiagLog?.invoke(
                "Tap ML: cls=${pred.classIndex} backScore=${"%.3f".format(pred.backScore)} topScore=${"%.3f".format(pred.topScore)} offset=$resampleOffset az=${"%.3f".format(maxAbsZ)}"
            )
            return pred
        }
        return TapPrediction(TAP_CLASS_OTHERS)
    }

    fun checkDoubleTapTiming(timestampNs: Long): Int {
        while (backTapEvents.isNotEmpty()) {
            val first = backTapEvents.peekFirst() ?: break
            val ageMs = (timestampNs - first.timestampNs) / 1_000_000L
            if (timestampNs - first.timestampNs > MAX_TIME_GAP_NS) {
                backTapEvents.removeFirst()
                onDiagLog?.invoke("BackTap expired age=${ageMs}ms")
            } else {
                break
            }
        }
        if (backTapEvents.isEmpty()) return 0

        val newest = backTapEvents.peekLast() ?: return 0
        for (past in backTapEvents) {
            val gapNs = newest.timestampNs - past.timestampNs
            val gapMs = gapNs / 1_000_000L
            if (gapNs > MIN_TIME_GAP_NS) {
                val ratio = maxOf(newest.maxAbsZ, past.maxAbsZ) / minOf(newest.maxAbsZ, past.maxAbsZ).coerceAtLeast(1e-4f)
                if (ratio > MAX_TAP_AMPLITUDE_RATIO) {
                    onDiagLog?.invoke(
                        "Columbus DoubleTap rejected ampRatio=${"%.2f".format(ratio)} z1=${"%.3f".format(past.maxAbsZ)} z2=${"%.3f".format(newest.maxAbsZ)}"
                    )
                    continue
                }
                onDiagLog?.invoke("DoubleTap HIT gap=${gapMs}ms ampRatio=${"%.2f".format(ratio)}")
                backTapEvents.clear()
                return 2
            }
        }
        return 1
    }

    companion object {
        const val DEFAULT_SENSITIVITY_LEVEL = 5
        const val SIZE_WINDOW_NS = 160_000_000L
        const val SAMPLING_INTERVAL_NS = 2_500_000L
        const val SIZE_FEATURE_WINDOW = 50
        const val NUMBER_FEATURE = 300
        const val FRAME_ALIGN_PEAK = 12
        const val MIN_TIME_GAP_NS = 120_000_000L
        const val MAX_TIME_GAP_NS = 500_000_000L
        const val GYRO_SCALE = 10.0f
        const val TAP_CLASS_BACK = 1
        const val TAP_CLASS_OTHERS = 6

        private const val RING_CAPACITY = 96
        private const val PEAK_WINDOW_SIZE = 64
        private const val RESUME_GAP_RESET_NS = 500_000_000L
        private const val DRIFT_RESET_NS = 100_000_000L
        private const val FLAT_CHECK_INTERVAL_NS = 200_000_000L
        private const val FLAT_ANGLE_DEG = 18
        private const val FRONT_TAP_REBOUND_RATIO = 0.85f
        private const val MAX_TAP_AMPLITUDE_RATIO = 2.5f

        val SENSITIVITY_VALUES = floatArrayOf(
            0.85f, 0.65f, 0.50f, 0.38f, 0.28f, 0.20f, 0.14f, 0.10f, 0.06f, 0.03f, 0.01f
        )

        val CONFIDENCE_THRESHOLDS = floatArrayOf(
            0.95f, 0.92f, 0.88f, 0.84f, 0.80f, 0.75f, 0.68f, 0.60f, 0.52f, 0.45f, 0.38f
        )

        val Z_DOMINANCE_RATIOS = floatArrayOf(
            1.30f, 1.27f, 1.24f, 1.21f, 1.18f, 1.15f, 1.12f, 1.09f, 1.06f, 1.03f, 1.00f
        )

        val MIN_WINDOW_MAX_ABS_Z = floatArrayOf(
            0.55f, 0.48f, 0.42f, 0.36f, 0.30f, 0.25f, 0.20f, 0.16f, 0.12f, 0.09f, 0.06f
        )
    }
}
