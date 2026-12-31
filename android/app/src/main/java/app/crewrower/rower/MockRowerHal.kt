package app.crewrower.rower

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * Realistic simulated indoor rower for desktop/tablet testing and demo mode.
 * Produces smooth 30 Hz handle motion, asymmetric drive/recovery strokes (~1:2),
 * realistic parabolic power curves, boat surge, and simulated HR.
 */
class MockRowerHal(
    private val scope: CoroutineScope,
) : RowerHal {
    private val _telemetry = MutableStateFlow(
        RowerTelemetry(
            source = TelemetrySource.Mock,
            connected = true,
            protocol = BrakeProtocolVersion.V1,
            resistanceRange = BrakeProtocol.RESISTANCE_RANGE_V1,
            resistance = 104,
            baseResistance = 104,
        ),
    )
    override val telemetry: StateFlow<RowerTelemetry> = _telemetry.asStateFlow()

    private var simJob: Job? = null
    private var phase = SessionPhase.Idle
    private var elapsedSecFloat = 0f
    private var distanceMeters = 0f
    private var calories = 0f
    private var strokeCount = 0
    private var strokeCyclePos = 0f
    private var baseResistance = 104
    private var autoDragDelta = 0
    private var currentCondition = "CALM"
    private var externalHr: Int? = null
    private var targetSpm = 24f
    private var targetWatts = 195f

    private var powerCurve = List(28) { i ->
        val x = i / 27f
        (sin(x * PI).pow(1.4) * 230.0).toFloat()
    }

    override suspend fun start() {
        _telemetry.value = _telemetry.value.copy(connected = true)
    }

    override suspend fun stop() {
        simJob?.cancel()
        simJob = null
    }

    override fun setBaseResistance(level: Int) {
        baseResistance = level.coerceIn(BrakeProtocol.RESISTANCE_RANGE_V1)
        val eff = (baseResistance + autoDragDelta).coerceIn(BrakeProtocol.RESISTANCE_RANGE_V1)
        _telemetry.value = _telemetry.value.copy(baseResistance = baseResistance, resistance = eff)
    }

    override fun setEnvironmentDrag(delta: Int, conditionLabel: String) {
        autoDragDelta = delta
        currentCondition = conditionLabel
        val eff = (baseResistance + autoDragDelta).coerceIn(BrakeProtocol.RESISTANCE_RANGE_V1)
        _telemetry.value = _telemetry.value.copy(
            autoDragDelta = delta,
            currentCondition = conditionLabel,
            resistance = eff,
        )
    }

    override fun setHeartRate(bpm: Int?) {
        externalHr = bpm
        _telemetry.value = _telemetry.value.copy(heartRateBpm = bpm)
    }

    fun setMockEffort(spm: Float, watts: Float) {
        targetSpm = spm.coerceIn(16f, 36f)
        targetWatts = watts.coerceIn(70f, 360f)
    }

    override fun startSession() {
        if (phase == SessionPhase.Running) return
        phase = SessionPhase.Running
        simJob?.cancel()
        simJob = scope.launch {
            val dt = 0.033f
            while (isActive && phase == SessionPhase.Running) {
                delay(33)
                stepSimulation(dt)
            }
        }
    }

    override fun pauseSession() {
        phase = SessionPhase.Paused
        simJob?.cancel()
        simJob = null
        _telemetry.value = _telemetry.value.copy(sessionPhase = SessionPhase.Paused, boatSpeedMps = 0f)
    }

    override fun resetSession() {
        phase = SessionPhase.Idle
        simJob?.cancel()
        simJob = null
        elapsedSecFloat = 0f
        distanceMeters = 0f
        calories = 0f
        strokeCount = 0
        strokeCyclePos = 0f
        _telemetry.value = RowerTelemetry(
            source = TelemetrySource.Mock,
            connected = true,
            protocol = BrakeProtocolVersion.V1,
            resistanceRange = BrakeProtocol.RESISTANCE_RANGE_V1,
            resistance = (baseResistance + autoDragDelta).coerceIn(BrakeProtocol.RESISTANCE_RANGE_V1),
            baseResistance = baseResistance,
            autoDragDelta = autoDragDelta,
            currentCondition = currentCondition,
            heartRateBpm = externalHr,
        )
    }

    private fun stepSimulation(dt: Float) {
        elapsedSecFloat += dt
        val strokeDuration = 60f / targetSpm
        val prevCycle = strokeCyclePos
        strokeCyclePos = (strokeCyclePos + dt / strokeDuration) % 1f
        if (strokeCyclePos < prevCycle) {
            strokeCount += 1
            val peak = targetWatts * (1.28f + 0.08f * sin(elapsedSecFloat * 0.4f))
            powerCurve = List(28) { i ->
                val x = i / 27f
                (sin(x * PI).pow(1.35) * peak).toFloat().coerceAtLeast(8f)
            }
        }

        // 32% drive, 68% recovery -> ~1:2.1 ratio
        val driveFrac = 0.32f
        val strokePhase: StrokePhase
        val handleNorm: Float
        val instantW: Float
        if (strokeCyclePos < driveFrac) {
            strokePhase = StrokePhase.Drive
            val t = strokeCyclePos / driveFrac
            handleNorm = (0.5f - 0.5f * kotlin.math.cos(t * PI)).toFloat()
            instantW = (sin(t * PI).pow(1.3) * targetWatts * 1.65).toFloat()
        } else {
            strokePhase = StrokePhase.Recovery
            val t = (strokeCyclePos - driveFrac) / (1f - driveFrac)
            handleNorm = (0.5f + 0.5f * kotlin.math.cos(t * PI)).toFloat()
            instantW = (targetWatts * 0.12f * (1f - t)).coerceAtLeast(0f)
        }

        val dragPenalty = 1f - (autoDragDelta / 600f).coerceIn(-0.15f, 0.2f)
        val baseSpeed = kotlin.math.cbrt((targetWatts / 2.8).toDouble()).toFloat() * dragPenalty
        val surge = if (strokePhase == StrokePhase.Drive) 1.12f else 0.94f
        val speed = (baseSpeed * surge).coerceAtLeast(0.5f)
        distanceMeters += speed * dt
        calories += (targetWatts * dt / 1000f * 4f + 0.35f * dt) / 4.2f
        val split = 500f / baseSpeed.coerceAtLeast(0.5f)
        val avgSplit = if (distanceMeters > 1f) elapsedSecFloat / distanceMeters * 500f else split
        val simHr = externalHr ?: (118 + (targetWatts / 6f).toInt() + (sin(elapsedSecFloat * 0.15) * 4).toInt())
            .coerceIn(95, 182)
        val effRes = (baseResistance + autoDragDelta).coerceIn(BrakeProtocol.RESISTANCE_RANGE_V1)

        _telemetry.value = RowerTelemetry(
            elapsedSec = elapsedSecFloat.toInt(),
            distanceMeters = distanceMeters,
            boatSpeedMps = speed,
            splitSecPer500 = split,
            avgSplitSecPer500 = avgSplit,
            spm = targetSpm,
            watts = targetWatts,
            instantWatts = instantW,
            avgWatts = targetWatts,
            calories = calories,
            strokeCount = strokeCount,
            handlePositionNorm = handleNorm,
            strokePhase = strokePhase,
            driveRecoveryRatio = 2.1f,
            powerCurveSamples = powerCurve,
            resistance = effRes,
            baseResistance = baseResistance,
            autoDragDelta = autoDragDelta,
            currentCondition = currentCondition,
            heartRateBpm = simHr,
            source = TelemetrySource.Mock,
            connected = true,
            sessionPhase = SessionPhase.Running,
            protocol = BrakeProtocolVersion.V1,
            resistanceRange = BrakeProtocol.RESISTANCE_RANGE_V1,
        )
    }
}

object RowerHalFactory {
    fun create(scope: CoroutineScope, forceMock: Boolean = false): RowerHal {
        if (!forceMock) {
            SerialRowerHal.tryOpen(scope)?.let { return it }
        }
        return MockRowerHal(scope)
    }
}
