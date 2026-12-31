package app.crewrower.rower

import kotlin.math.PI
import kotlin.math.cbrt
import kotlin.math.max

/**
 * Flywheel kinematics and stroke model for 120 Hz integer serial ergometer streams (`Di`/`Ds`).
 * Uses standard indoor-rowing ergometer physics (P = 2.8 * v^3, flywheel deceleration drag
 * estimation) to compute distance, watts, split, stroke rate, calories, live handle position
 * (0 = catch, 1 = finish), drive/recovery ratio, and the per-stroke power curve.
 */
class V1Model {
    companion object {
        const val PACKET_HZ = 120.0
        const val POWER_CONSTANT = 2.8
        const val MOI = 0.0988
        const val TWEAK = 1.175
        const val INITIAL_DRAG = 0.0007 * 0.34
        private const val SEQ_MOD = 65_536
        private const val MAX_SEQ_STEP = 240
        private const val CURVE_BUCKETS = 28

        fun omega(rpm10: Int): Double = 2.0 * PI * rpm10 / 600.0
        private fun seqDiff(current: Int, last: Int): Int =
            ((current - last) % SEQ_MOD + SEQ_MOD) % SEQ_MOD
    }

    var drag = INITIAL_DRAG
        private set
    var meters = 0.0
        private set
    var boatSpeedMps = 0.0
        private set
    var kcal = 0.0
        private set
    var strokes = 0
        private set
    var elapsedSeconds = 0.0
        private set
    var instantWatts = 0.0
        private set
    var strokeWatts = 0.0
        private set
    var strokeRate: Int? = null
        private set
    var strokeSplitSeconds: Double? = null
        private set
    var driveRecoveryRatio: Float? = null
        private set
    var handlePositionNorm: Float = 0f
        private set
    var strokePhase: StrokePhase = StrokePhase.Idle
        private set
    var latestPowerCurve: List<Float> = emptyList()
        private set

    private var totalPower = 0.0
    private var powerCount = 0
    private var strokePower = 0.0
    private var strokePowerCount = 0
    private var lastSequence: Int? = null
    private var lastStroke: BrakeProtocol.StrokeV1? = null
    private var lastRecoverySeconds = 0.0
    private var metersAtLastStroke = 0.0
    private var lastHandleMm: Int? = null
    private var observedMinHandleMm = 120
    private var observedMaxHandleMm = 1320
    private val currentDriveWatts = ArrayList<Float>(128)
    private val recent = HashMap<Int, Int>()

    val averageWatts: Double get() = if (powerCount > 0) totalPower / powerCount else 0.0
    val averageSplitSeconds: Double? get() = if (meters > 0.0) elapsedSeconds / meters * 500.0 else null

    fun reset() {
        drag = INITIAL_DRAG
        meters = 0.0
        boatSpeedMps = 0.0
        kcal = 0.0
        strokes = 0
        elapsedSeconds = 0.0
        instantWatts = 0.0
        strokeWatts = 0.0
        strokeRate = null
        strokeSplitSeconds = null
        driveRecoveryRatio = null
        handlePositionNorm = 0f
        strokePhase = StrokePhase.Idle
        latestPowerCurve = emptyList()
        totalPower = 0.0
        powerCount = 0
        strokePower = 0.0
        strokePowerCount = 0
        lastSequence = null
        lastStroke = null
        lastRecoverySeconds = 0.0
        metersAtLastStroke = 0.0
        lastHandleMm = null
        observedMinHandleMm = 120
        observedMaxHandleMm = 1320
        currentDriveWatts.clear()
        recent.clear()
    }

    fun breakContinuity() {
        lastSequence = null
    }

    fun onInstant(p: BrakeProtocol.InstantV1) {
        val last = lastSequence
        if (last != null) {
            val step = seqDiff(p.sequence, last)
            elapsedSeconds += (if (step in 1..MAX_SEQ_STEP) step else 1) / PACKET_HZ
        }
        lastSequence = p.sequence

        val u = max(0.0, omega(p.rpm10) * cbrt(drag * TWEAK / POWER_CONSTANT))
        val watts = POWER_CONSTANT * u * u * u
        boatSpeedMps = u
        meters += u / PACKET_HZ
        instantWatts = watts
        totalPower += watts
        powerCount++
        strokePower += watts
        strokePowerCount++
        if (watts > 0.0) kcal += (4.0 * (watts / PACKET_HZ / 1000.0) + 0.35 / PACKET_HZ) / 4.2
        recent[p.sequence] = p.rpm10

        updateHandleKinematics(p.handleMilliMeter, watts.toFloat())
    }

    private fun updateHandleKinematics(handleMm: Int, watts: Float) {
        if (handleMm in 0..2200) {
            if (handleMm < observedMinHandleMm) observedMinHandleMm = handleMm
            if (handleMm > observedMaxHandleMm) observedMaxHandleMm = handleMm
            val span = (observedMaxHandleMm - observedMinHandleMm).coerceAtLeast(300)
            handlePositionNorm = ((handleMm - observedMinHandleMm).toFloat() / span).coerceIn(0f, 1f)

            val prev = lastHandleMm
            if (prev != null) {
                val delta = handleMm - prev
                when {
                    delta > 4 -> {
                        if (strokePhase != StrokePhase.Drive) {
                            currentDriveWatts.clear()
                        }
                        strokePhase = StrokePhase.Drive
                        currentDriveWatts.add(watts)
                        if (currentDriveWatts.size >= 4) {
                            latestPowerCurve = resampleCurve(currentDriveWatts, CURVE_BUCKETS)
                        }
                    }
                    delta < -4 -> {
                        if (strokePhase == StrokePhase.Drive && currentDriveWatts.size >= 4) {
                            latestPowerCurve = resampleCurve(currentDriveWatts, CURVE_BUCKETS)
                        }
                        strokePhase = StrokePhase.Recovery
                    }
                }
            }
            lastHandleMm = handleMm
        }
    }

    fun onStroke(p: BrakeProtocol.StrokeV1) {
        strokes++
        val prev = lastStroke
        if (prev != null) {
            val driveSeconds = seqDiff(p.driveEndIndex, p.lastPacketRecoveryEndIndex + 1) / PACKET_HZ
            if (seqDiff(p.sequence, prev.sequence) == 1) {
                lastRecoverySeconds = seqDiff(p.lastPacketRecoveryEndIndex, prev.driveEndIndex + 1) / PACKET_HZ
            }
            val strokeSeconds = driveSeconds + lastRecoverySeconds
            if (strokeSeconds > 0.0) {
                strokeRate = Math.round(60.0 / strokeSeconds).toInt()
                val strokeMeters = meters - metersAtLastStroke
                if (strokeMeters > 0.0) strokeSplitSeconds = strokeSeconds / strokeMeters * 500.0
                if (driveSeconds > 0.15 && lastRecoverySeconds > 0.15) {
                    driveRecoveryRatio = (lastRecoverySeconds / driveSeconds).toFloat().coerceIn(0.5f, 4.5f)
                }
            }
            val start = nearest(prev.driveEndIndex)
            val end = nearest(p.lastPacketRecoveryEndIndex + 1)
            if (start != null && end != null && lastRecoverySeconds > 0.0) {
                val ws = omega(start)
                val we = omega(end)
                if (we > 0.0 && we < ws) drag = (MOI / lastRecoverySeconds) * (1.0 / we - 1.0 / ws)
            }
            recent.clear()
        }
        if (p.startPosition in 0..2200 && p.endPosition in 0..2200 && p.endPosition > p.startPosition + 200) {
            observedMinHandleMm = p.startPosition
            observedMaxHandleMm = p.endPosition
        }
        strokeWatts = if (strokePowerCount > 0) strokePower / strokePowerCount else 0.0
        strokePower = 0.0
        strokePowerCount = 0
        metersAtLastStroke = meters
        lastStroke = p
    }

    private fun nearest(sequence: Int): Int? {
        for (i in 0 until 400) {
            recent[(sequence + i) % SEQ_MOD]?.let { return it }
            recent[((sequence - i) % SEQ_MOD + SEQ_MOD) % SEQ_MOD]?.let { return it }
        }
        return null
    }

    private fun resampleCurve(samples: List<Float>, buckets: Int): List<Float> {
        if (samples.isEmpty()) return emptyList()
        if (samples.size <= buckets) return samples.toList()
        return List(buckets) { idx ->
            val pos = idx.toFloat() / (buckets - 1) * (samples.size - 1)
            val lo = pos.toInt().coerceIn(0, samples.lastIndex)
            val hi = (lo + 1).coerceIn(0, samples.lastIndex)
            val t = pos - lo
            samples[lo] * (1f - t) + samples[hi] * t
        }
    }
}
