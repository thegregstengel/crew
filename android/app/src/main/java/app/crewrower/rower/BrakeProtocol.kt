package app.crewrower.rower

/**
 * ASCII serial ergometer telemetry protocol (921,600 baud, space-separated fields).
 *
 * Supports two common packet dialects:
 * - **V1 (`Di`/`Ds`)**: Integer flywheel & handle kinematics at 120 Hz.
 *   Power and distance are derived via standard rowing ergometer physics in [V1Model].
 * - **V2 (`di2`/`ds2`)**: Float fields with pre-computed power and distance.
 */
object BrakeProtocol {
    const val BAUD = 921_600

    val UART_CANDIDATES = listOf(
        "/dev/ttyMT1",
        "/dev/ttyS1",
        "/dev/ttyACM0",
        "/dev/ttyUSB0",
    )

    const val CMD_CONTINUOUS = "Cm"
    const val CMD_SET_RESISTANCE = "Cl"
    const val CMD_QUERY_RESISTANCE = "Ql"
    const val CMD_HEALTH = "Ch"

    const val HDR_DS2 = "ds2"
    const val HDR_DS = "ds"
    const val HDR_DI2 = "di2"
    const val HDR_DI = "di"
    const val HDR_RESISTANCE = "rl"

    val RESISTANCE_RANGE_V2 = 1..20
    val RESISTANCE_RANGE_V1 = 50..300

    const val HEALTH_POLL_MS = 30_000L

    fun terminate(command: String): String = "$command\n\r"
    fun continuousModeOn(): String = terminate("$CMD_CONTINUOUS 1")
    fun queryResistance(): String = terminate(CMD_QUERY_RESISTANCE)
    fun health(): String = terminate(CMD_HEALTH)

    fun resistanceRange(version: BrakeProtocolVersion): IntRange = when (version) {
        BrakeProtocolVersion.V1 -> RESISTANCE_RANGE_V1
        else -> RESISTANCE_RANGE_V2
    }

    fun setResistance(level: Int, version: BrakeProtocolVersion = BrakeProtocolVersion.V2): String {
        val range = resistanceRange(version)
        return terminate("$CMD_SET_RESISTANCE ${level.coerceIn(range.first, range.last)}")
    }

    data class ParsedStroke(
        val distanceMeters: Float,
        val averagePowerWatts: Float,
        val sequence: Int,
        val distanceIsAbsolute: Boolean,
        val startHandleMeters: Float? = null,
        val endHandleMeters: Float? = null,
    )

    data class ParsedInstant(
        val watts: Float,
        val sequence: Int,
        val handleMeters: Float? = null,
        val rpm: Float? = null,
    )

    /** v1 120 Hz instantaneous packet: `Di rpm10 revolutions100 watts10 handleMilliMeter sequence`. */
    data class InstantV1(
        val rpm10: Int,
        val revolutions100: Int,
        val watts10: Int,
        val handleMilliMeter: Int,
        val sequence: Int,
    )

    /** v1 stroke packet: `Ds startPos endPos driveRev10 recRev10 avgWatts10 recEndIdx driveEndIdx seq`. */
    data class StrokeV1(
        val startPosition: Int,
        val endPosition: Int,
        val driveStrokeRevolution10: Int,
        val recoveryStrokeRevolution10: Int,
        val averageWatts10: Int,
        val lastPacketRecoveryEndIndex: Int,
        val driveEndIndex: Int,
        val sequence: Int,
    )

    fun parseLine(raw: String): ParsedPacket? {
        val parts = splitWhitespace(raw)
        if (parts.isEmpty()) return null
        return when (parts[0].lowercase()) {
            HDR_DS2 -> parseDs2(parts)
            HDR_DS -> parseDsV1(parts)
            HDR_DI2 -> parseDi(parts)
            HDR_DI -> parseDiV1(parts) ?: parseDi(parts)
            HDR_RESISTANCE -> {
                val level = parts.getOrNull(1)?.toFloatOrNull()?.toInt() ?: return null
                ParsedPacket.Resistance(level)
            }
            else -> null
        }
    }

    /** Zero-regex ASCII whitespace tokenizer to avoid 120 Hz GC churn on serial streams. */
    private fun splitWhitespace(raw: String): List<String> {
        val len = raw.length
        if (len == 0) return emptyList()
        val out = ArrayList<String>(9)
        var i = 0
        while (i < len) {
            while (i < len && raw[i] <= ' ') i++
            val start = i
            while (i < len && raw[i] > ' ') i++
            if (i > start) out.add(raw.substring(start, i))
        }
        return out
    }

    fun versionOf(packet: ParsedPacket): BrakeProtocolVersion? = when (packet) {
        is ParsedPacket.InstantV1Packet, is ParsedPacket.StrokeV1Packet -> BrakeProtocolVersion.V1
        is ParsedPacket.Instant, is ParsedPacket.Stroke -> BrakeProtocolVersion.V2
        is ParsedPacket.Resistance -> null
    }

    private fun parseDs2(parts: List<String>): ParsedPacket? {
        if (parts.size < 8) return null
        val startHandle = parts[1].toFloatOrNull()
        val endHandle = parts[2].toFloatOrNull()
        val distance = parts[3].toFloatOrNull() ?: return null
        val power = parts[4].toFloatOrNull() ?: return null
        val seq = parts[7].toFloatOrNull()?.toInt() ?: return null
        val absolute = distance >= 20f
        return ParsedPacket.Stroke(
            ParsedStroke(distance, power, seq, absolute, startHandle, endHandle),
        )
    }

    private fun parseDsV1(parts: List<String>): ParsedPacket? {
        if (parts.size != 9) return null
        val f = IntArray(8) { parts[it + 1].toIntOrNull() ?: return null }
        return ParsedPacket.StrokeV1Packet(StrokeV1(f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7]))
    }

    private fun parseDiV1(parts: List<String>): ParsedPacket? {
        if (parts.size != 6) return null
        val f = IntArray(5) { parts[it + 1].toIntOrNull() ?: return null }
        return ParsedPacket.InstantV1Packet(InstantV1(f[0], f[1], f[2], f[3], f[4]))
    }

    private fun parseDi(parts: List<String>): ParsedPacket? {
        if (parts.size < 6) return null
        val rpm = parts[1].toFloatOrNull()
        val wattsField = parts[3].toFloatOrNull() ?: return null
        val handle = parts[4].toFloatOrNull()
        val seq = parts[5].toFloatOrNull()?.toInt() ?: return null
        val looksLegacyInt = parts[3].toIntOrNull() != null && !parts[3].contains('.')
        val watts = if (looksLegacyInt) wattsField / 10f else wattsField
        return ParsedPacket.Instant(ParsedInstant(watts, seq, handle, rpm))
    }

    sealed class ParsedPacket {
        data class Stroke(val data: ParsedStroke) : ParsedPacket()
        data class Instant(val data: ParsedInstant) : ParsedPacket()
        data class StrokeV1Packet(val data: StrokeV1) : ParsedPacket()
        data class InstantV1Packet(val data: InstantV1) : ParsedPacket()
        data class Resistance(val level: Int) : ParsedPacket()
    }
}

enum class BrakeProtocolVersion { Unknown, V1, V2 }
