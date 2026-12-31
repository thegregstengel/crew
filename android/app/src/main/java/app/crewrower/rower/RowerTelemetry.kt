package app.crewrower.rower

import kotlinx.coroutines.flow.StateFlow

enum class SessionPhase {
    Idle,
    Running,
    Paused,
}

enum class StrokePhase {
    Idle,
    Drive,
    Recovery,
}

enum class TelemetrySource {
    Serial,
    Mock,
}

/**
 * Full live rowing telemetry snapshot, including 120 Hz kinematics for the
 * close 3rd-person rower/oar animation, power curve graph, and stroke gauge.
 */
data class RowerTelemetry(
    val elapsedSec: Int = 0,
    val distanceMeters: Float = 0f,
    val boatSpeedMps: Float = 0f,
    val splitSecPer500: Float? = null,
    val avgSplitSecPer500: Float? = null,
    val spm: Float? = null,
    val watts: Float? = null,
    val instantWatts: Float = 0f,
    val avgWatts: Float? = null,
    val calories: Float = 0f,
    val strokeCount: Int = 0,
    val handlePositionNorm: Float = 0f,
    val strokePhase: StrokePhase = StrokePhase.Idle,
    val driveRecoveryRatio: Float? = null,
    val powerCurveSamples: List<Float> = emptyList(),
    val resistance: Int = 104,
    val baseResistance: Int = 104,
    val autoDragDelta: Int = 0,
    val currentCondition: String = "CALM",
    val heartRateBpm: Int? = null,
    val source: TelemetrySource = TelemetrySource.Mock,
    val connected: Boolean = false,
    val portPath: String? = null,
    val sessionPhase: SessionPhase = SessionPhase.Idle,
    val protocol: BrakeProtocolVersion = BrakeProtocolVersion.Unknown,
    val resistanceRange: IntRange = BrakeProtocol.RESISTANCE_RANGE_V1,
) {
    val hrZone: Int?
        get() {
            val hr = heartRateBpm ?: return null
            return when {
                hr < 110 -> 1
                hr < 130 -> 2
                hr < 148 -> 3
                hr < 165 -> 4
                else -> 5
            }
        }
}

interface RowerHal {
    val telemetry: StateFlow<RowerTelemetry>
    suspend fun start()
    suspend fun stop()
    fun setBaseResistance(level: Int)
    fun setEnvironmentDrag(delta: Int, conditionLabel: String)
    fun setHeartRate(bpm: Int?)
    fun startSession()
    fun pauseSession()
    fun resetSession()
}
