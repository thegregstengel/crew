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

    @Test
    fun v2SessionRetainsStrokeWattsAndNormalizesDefaultDrag() {
        val acc = SessionAccumulator(TelemetrySource.Serial, "/dev/ttyMT1")
        acc.protocol = BrakeProtocolVersion.V2
        acc.startOrResume()
        // Default V1 preference (104) maps into mid-range V2 drag instead of max 20
        val mappedDrag = acc.setBaseResistance(104)
        assertTrue("Expected mid-range V2 drag, got $mappedDrag", mappedDrag in 5..12)

        acc.onStroke(distance = 9.5f, powerWatts = 195f, distanceIsAbsolute = false)
        // Auto-calibrate idle handle baseline (e.g. 0.466m resting) -> 0.0 at Catch, ~1.0 at Finish
        acc.onInstantV2(watts = 0f, handleMeters = 0.466f)
        val idleSnap = acc.snapshot(connected = true)
        assertEquals(9.5f, idleSnap.distanceMeters, 0.01f)
        assertEquals(195f, idleSnap.watts ?: 0f, 0.01f)
        assertEquals(0f, idleSnap.handlePositionNorm, 0.01f)

        acc.onInstantV2(watts = 220f, handleMeters = 1.62f)
        val finishSnap = acc.snapshot(connected = true)
        assertEquals(StrokePhase.Drive, finishSnap.strokePhase)
        assertTrue("Expected handle near Finish, got ${finishSnap.handlePositionNorm}", finishSnap.handlePositionNorm > 0.95f)

        // Continuous V2 glide integrates boatSpeedMps & smooth distance between discrete stroke packets
        Thread.sleep(60)
        acc.onInstantV2(watts = 220f, handleMeters = 1.60f)
        val glideSnap = acc.snapshot(connected = true)
        assertTrue("Expected positive continuous glide speed, got ${glideSnap.boatSpeedMps}", glideSnap.boatSpeedMps > 0.5f)
        assertTrue("Expected smooth forward distance progression beyond 9.5m, got ${glideSnap.distanceMeters}", glideSnap.distanceMeters > 9.52f)
    }
}
