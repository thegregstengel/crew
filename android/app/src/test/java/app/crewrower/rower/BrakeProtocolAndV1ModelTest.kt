package app.crewrower.rower

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrakeProtocolAndV1ModelTest {

    @Test
    fun parsesV1InstantAndStrokePackets() {
        val instant = BrakeProtocol.parseLine("Di 12450 320 0 650 1001")
        assertTrue(instant is BrakeProtocol.ParsedPacket.InstantV1Packet)
        val di = (instant as BrakeProtocol.ParsedPacket.InstantV1Packet).data
        assertEquals(12450, di.rpm10)
        assertEquals(650, di.handleMilliMeter)
        assertEquals(1001, di.sequence)

        val stroke = BrakeProtocol.parseLine("Ds 140 1280 42 85 0 900 940 1")
        assertTrue(stroke is BrakeProtocol.ParsedPacket.StrokeV1Packet)
        assertEquals(BrakeProtocolVersion.V1, BrakeProtocol.versionOf(stroke!!))
    }

    @Test
    fun parsesV2AndResistancePackets() {
        val di2 = BrakeProtocol.parseLine("di2 1100 10.5 185.4 0.72 44")
        assertTrue(di2 is BrakeProtocol.ParsedPacket.Instant)
        assertEquals(185.4f, (di2 as BrakeProtocol.ParsedPacket.Instant).data.watts, 0.01f)

        val rl = BrakeProtocol.parseLine("Rl 115")
        assertTrue(rl is BrakeProtocol.ParsedPacket.Resistance)
        assertEquals(115, (rl as BrakeProtocol.ParsedPacket.Resistance).level)
    }

    @Test
    fun v1ModelTracksMetersPowerCurveAndHandleKinematics() {
        val model = V1Model()
        for (i in 0 until 120) {
            val handleMm = if (i < 45) 140 + i * 24 else 1220 - (i - 45) * 14
            model.onInstant(
                BrakeProtocol.InstantV1(
                    rpm10 = 14000,
                    revolutions100 = i * 2,
                    watts10 = 0,
                    handleMilliMeter = handleMm,
                    sequence = i,
                ),
            )
        }
        assertTrue("Expected positive distance", model.meters > 1.0)
        assertTrue("Expected positive instant watts", model.instantWatts > 20.0)
        assertTrue("Expected power curve samples", model.latestPowerCurve.isNotEmpty())
        assertNotNull(model.strokePhase)
    }
}
