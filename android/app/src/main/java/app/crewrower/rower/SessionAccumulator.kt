package app.crewrower.rower

import kotlin.math.cbrt

/**
 * Turns stroke / instantaneous brake packets into rolling [RowerTelemetry].
 */
class SessionAccumulator(
    private val source: TelemetrySource,
    private val portPath: String? = null,
) {
    private var phase: SessionPhase = SessionPhase.Idle
    private var accumulatedMs: Long = 0L
    private var runningSinceMs: Long = 0L
    private var distanceMeters: Float = 0f
    private var boatSpeedMps: Float = 0f
    private var strokeCount: Int = 0
    private var lastStrokeAtMs: Long = 0L
    private var wattSum: Double = 0.0
    private var wattSamples: Int = 0
    private var lastWatts: Float? = null
    private var lastInstantWatts: Float = 0f
    private var lastSplit: Float? = null
    private var lastSpm: Float? = null
    private var splitSum: Double = 0.0
    private var splitSamples: Int = 0
    private var baseResistance: Int = 104
    private var effectiveResistance: Int = 104
    private var autoDragDelta: Int = 0
    private var currentCondition: String = "CALM"
    private var heartRateBpm: Int? = null
    private var weightKg: Float = 75f

    // v2 handle kinematics & continuous hydrodynamic glide tracking
    private var v2HandleNorm: Float = 0f
    private var v2LastHandle: Float? = null
    private var v2HandleMin: Float? = null
    private var v2HandleMax: Float? = null
    private var v2StrokePhase: StrokePhase = StrokePhase.Idle
    private var v2LastInstantMs: Long = 0L
    private var v2AuthoritativeDistance: Float = 0f
    private val v2DriveWatts = ArrayList<Float>(64)
    private var v2PowerCurve: List<Float> = emptyList()

    var protocol: BrakeProtocolVersion = BrakeProtocolVersion.Unknown
    val currentPhase: SessionPhase get() = phase
    private val v1 = V1Model()

    fun reset(weightKg: Float? = null) {
        v1.reset()
        phase = SessionPhase.Idle
        accumulatedMs = 0L
        runningSinceMs = 0L
        distanceMeters = 0f
        boatSpeedMps = 0f
        strokeCount = 0
        lastStrokeAtMs = 0L
        wattSum = 0.0
        wattSamples = 0
        lastWatts = null
        lastInstantWatts = 0f
        lastSplit = null
        lastSpm = null
        splitSum = 0.0
        splitSamples = 0
        v2HandleNorm = 0f
        v2LastHandle = null
        v2HandleMin = null
        v2HandleMax = null
        v2StrokePhase = StrokePhase.Idle
        v2LastInstantMs = 0L
        v2AuthoritativeDistance = 0f
        v2DriveWatts.clear()
        v2PowerCurve = emptyList()
        if (weightKg != null) this.weightKg = weightKg
    }

    fun startOrResume() {
        if (phase == SessionPhase.Running) return
        runningSinceMs = System.currentTimeMillis()
        phase = SessionPhase.Running
        v1.breakContinuity()
    }

    fun pause() {
        if (phase != SessionPhase.Running) return
        accumulatedMs += System.currentTimeMillis() - runningSinceMs
        runningSinceMs = 0L
        phase = SessionPhase.Paused
    }

    fun setBaseResistance(level: Int): Int {
        val range = BrakeProtocol.resistanceRange(protocol)
        val normalized = if (protocol == BrakeProtocolVersion.V2 && level > range.last) {
            // Map default V1-scale drag (50..300) into V2 scale (1..20) instead of slamming to max 20.
            ((level - 50) / 14 + 4).coerceIn(range.first, range.last)
        } else {
            level.coerceIn(range.first, range.last)
        }
        baseResistance = normalized
        effectiveResistance = (baseResistance + autoDragDelta).coerceIn(range.first, range.last)
        return effectiveResistance
    }

    fun setEnvironmentDrag(delta: Int, conditionLabel: String): Int {
        val range = BrakeProtocol.resistanceRange(protocol)
        autoDragDelta = delta
        currentCondition = conditionLabel
        effectiveResistance = (baseResistance + autoDragDelta).coerceIn(range.first, range.last)
        return effectiveResistance
    }

    fun setResistanceFromBrake(level: Int) {
        effectiveResistance = level
        if (autoDragDelta == 0) baseResistance = level
    }

    fun onInstantV1(packet: BrakeProtocol.InstantV1) {
        if (phase != SessionPhase.Running) return
        v1.onInstant(packet)
    }

    fun onStrokeV1(packet: BrakeProtocol.StrokeV1) {
        if (phase != SessionPhase.Running) return
        v1.onStroke(packet)
    }

    fun setHeartRate(bpm: Int?) {
        heartRateBpm = bpm
    }

    fun onStroke(
        distance: Float,
        powerWatts: Float,
        distanceIsAbsolute: Boolean = false,
    ) {
        if (phase != SessionPhase.Running) return
        val now = System.currentTimeMillis()
        val priorAuth = v2AuthoritativeDistance
        v2AuthoritativeDistance = if (distanceIsAbsolute) {
            distance.coerceAtLeast(v2AuthoritativeDistance)
        } else {
            v2AuthoritativeDistance + distance.coerceAtLeast(0f)
        }
        // Keep authoritative distance accurate without jarring backward jumps
        distanceMeters = maxOf(distanceMeters, v2AuthoritativeDistance)
        val strokeDistance = (v2AuthoritativeDistance - priorAuth).coerceAtLeast(0f)
        strokeCount += 1
        lastWatts = powerWatts
        wattSum += powerWatts
        wattSamples += 1

        if (lastStrokeAtMs > 0L) {
            val dtSec = ((now - lastStrokeAtMs) / 1000.0).coerceAtLeast(0.4)
            lastSpm = (60.0 / dtSec).toFloat().coerceIn(10f, 50f)
            val distForSplit = if (strokeDistance > 0.1f) strokeDistance else distance
            if (distForSplit > 0.1f) {
                val speed = distForSplit / dtSec.toFloat()
                if (speed > 0.1f) {
                    boatSpeedMps = maxOf(boatSpeedMps, speed)
                    lastSplit = 500f / speed
                    splitSum += lastSplit!!
                    splitSamples += 1
                }
            }
        }
        lastStrokeAtMs = now
    }

    fun onInstantV2(watts: Float, handleMeters: Float?) {
        if (phase != SessionPhase.Running) return
        val now = System.currentTimeMillis()
        val dtSec = if (v2LastInstantMs > 0L) {
            ((now - v2LastInstantMs) / 1000f).coerceIn(0f, 0.25f)
        } else {
            0f
        }
        v2LastInstantMs = now

        lastInstantWatts = watts.coerceAtLeast(0f)
        if (strokeCount == 0 && lastInstantWatts > 0f) {
            lastWatts = lastInstantWatts
        }
        if (lastInstantWatts > 0f) {
            wattSum += lastInstantWatts
            wattSamples += 1
        }

        // Continuous hydrodynamic hull glide between discrete per-stroke ds2 packets
        if (dtSec > 0f) {
            val targetSpeed = if (lastInstantWatts > 4f) {
                cbrt(lastInstantWatts.toDouble() / 2.8).toFloat().coerceIn(0f, 7.5f)
            } else {
                0f
            }
            if (targetSpeed > boatSpeedMps) {
                boatSpeedMps += (targetSpeed - boatSpeedMps) * (dtSec * 8.0f).coerceIn(0f, 1f)
            } else {
                // Realistic shell coasting decay on Recovery / idle
                boatSpeedMps = (boatSpeedMps - (boatSpeedMps * boatSpeedMps * 0.045f + 0.14f) * dtSec)
                    .coerceAtLeast(0f)
            }
            // Gently cap drift ahead of authoritative stroke distance so total meters stay faithful
            val leadCap = v2AuthoritativeDistance + 12f
            if (distanceMeters < leadCap) {
                distanceMeters = (distanceMeters + boatSpeedMps * dtSec).coerceAtMost(leadCap)
            }
        }
        if (handleMeters != null) {
            // Auto-calibrate Catch (min) and Finish (max) from real V2 handle sensor range
            val minH = v2HandleMin?.let { cur ->
                if (handleMeters < cur) handleMeters else cur
            } ?: handleMeters
            v2HandleMin = minH
            val maxH = v2HandleMax?.let { cur ->
                if (handleMeters > cur) handleMeters else cur
            } ?: (minH + 1.15f)
            v2HandleMax = maxH
            val span = (maxH - minH).coerceAtLeast(0.85f)
            val clamped = ((handleMeters - minH) / span).coerceIn(0f, 1f)

            val prev = v2LastHandle
            if (prev != null) {
                val delta = handleMeters - prev
                if (delta > 0.008f) {
                    if (v2StrokePhase != StrokePhase.Drive) v2DriveWatts.clear()
                    v2StrokePhase = StrokePhase.Drive
                    v2DriveWatts.add(lastInstantWatts)
                    if (v2DriveWatts.size >= 4) v2PowerCurve = v2DriveWatts.takeLast(28)
                } else if (delta < -0.008f) {
                    v2StrokePhase = StrokePhase.Recovery
                } else if (clamped < 0.04f && lastInstantWatts < 5f) {
                    v2StrokePhase = StrokePhase.Idle
                }
            }
            v2HandleNorm = clamped
            v2LastHandle = handleMeters
        }
    }

    fun snapshot(connected: Boolean = true): RowerTelemetry {
        val elapsedSec = (elapsedMs() / 1000L).toInt().coerceAtLeast(0)
        if (protocol == BrakeProtocolVersion.V1) return snapshotV1(elapsedSec, connected)
        val avgWatts = if (wattSamples > 0) (wattSum / wattSamples).toFloat() else lastWatts
        val avgSplit = if (splitSamples > 0) (splitSum / splitSamples).toFloat() else lastSplit
        val calories = estimateCalories(elapsedSec, avgWatts)
        return RowerTelemetry(
            elapsedSec = elapsedSec,
            distanceMeters = distanceMeters,
            boatSpeedMps = boatSpeedMps,
            splitSecPer500 = lastSplit,
            avgSplitSecPer500 = avgSplit,
            spm = lastSpm,
            watts = lastWatts,
            instantWatts = lastInstantWatts,
            avgWatts = avgWatts,
            calories = calories,
            strokeCount = strokeCount,
            handlePositionNorm = v2HandleNorm,
            strokePhase = v2StrokePhase,
            driveRecoveryRatio = null,
            powerCurveSamples = v2PowerCurve,
            resistance = effectiveResistance,
            baseResistance = baseResistance,
            autoDragDelta = autoDragDelta,
            currentCondition = currentCondition,
            heartRateBpm = heartRateBpm,
            source = source,
            connected = connected,
            portPath = portPath,
            sessionPhase = phase,
            protocol = protocol,
            resistanceRange = BrakeProtocol.resistanceRange(protocol),
        )
    }

    private fun snapshotV1(elapsedSec: Int, connected: Boolean): RowerTelemetry = RowerTelemetry(
        elapsedSec = elapsedSec,
        distanceMeters = v1.meters.toFloat(),
        boatSpeedMps = v1.boatSpeedMps.toFloat(),
        splitSecPer500 = v1.strokeSplitSeconds?.toFloat(),
        avgSplitSecPer500 = v1.averageSplitSeconds?.toFloat(),
        spm = v1.strokeRate?.toFloat(),
        watts = if (v1.strokes > 0) v1.strokeWatts.toFloat() else null,
        instantWatts = v1.instantWatts.toFloat(),
        avgWatts = if (v1.elapsedSeconds > 0.0) v1.averageWatts.toFloat() else null,
        calories = v1.kcal.toFloat(),
        strokeCount = v1.strokes,
        handlePositionNorm = v1.handlePositionNorm,
        strokePhase = v1.strokePhase,
        driveRecoveryRatio = v1.driveRecoveryRatio,
        powerCurveSamples = v1.latestPowerCurve,
        resistance = effectiveResistance,
        baseResistance = baseResistance,
        autoDragDelta = autoDragDelta,
        currentCondition = currentCondition,
        heartRateBpm = heartRateBpm,
        source = source,
        connected = connected,
        portPath = portPath,
        sessionPhase = phase,
        protocol = protocol,
        resistanceRange = BrakeProtocol.resistanceRange(protocol),
    )

    private fun elapsedMs(): Long {
        val running = if (phase == SessionPhase.Running && runningSinceMs > 0L) {
            System.currentTimeMillis() - runningSinceMs
        } else {
            0L
        }
        return accumulatedMs + running
    }

    private fun estimateCalories(elapsedSec: Int, avgWatts: Float?): Float {
        val w = avgWatts ?: return 0f
        val kg = weightKg.coerceIn(40f, 160f)
        val hours = elapsedSec / 3600f
        val metish = (w / kg) * 0.12f
        return (metish * hours * kg).coerceAtLeast(0f) + (w * elapsedSec / 4184f)
    }
}
