package app.crewrower.waterway

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class WaterwayPacksTest {

    @Test
    fun allRepoWaterwayPacksParseAndValidateCleanly() {
        val waterwaysDir = File("../../waterways").takeIf { it.isDirectory }
            ?: File("../waterways")
        assertTrue("Expected repo waterways directory at ${waterwaysDir.absolutePath}", waterwaysDir.isDirectory)

        val packDirs = waterwaysDir.listFiles()?.filter { it.isDirectory && File(it, "waterway.json").isFile }.orEmpty()
        assertTrue("Expected at least 2 bundled starter waterways", packDirs.size >= 2)

        for (dir in packDirs) {
            val json = File(dir, "waterway.json").readText()
            val pack = WaterwayParser.parse(json, WaterwaySource.Bundled, dir.name)
            assertEquals(dir.name, pack.id)
            assertTrue(pack.lengthMeters >= 1000f)

            val spline = RiverSpline(pack)
            val mid = spline.sampleAt(pack.lengthMeters * 0.5f)
            assertTrue(mid.width >= 12f)
            val poly = spline.normalizedPolyline(32)
            assertEquals(32, poly.size)
            assertNotNull(spline.nextLandmarkAfter(0f))
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsTraversalModelPathsInCommunityPacks() {
        val badJson = """
            {
              "schemaVersion": 1,
              "id": "bad-pack",
              "name": "Bad Pack",
              "author": "Test",
              "category": "custom",
              "lengthMeters": 1000,
              "sky": { "zenith": "#112233", "horizon": "#445566" },
              "water": { "shallow": "#116677", "deep": "#002233" },
              "terrain": { "bankLow": "#334433", "bankMid": "#556655", "bankHigh": "#778877" },
              "waypoints": [
                { "distanceM": 0, "x": 0, "width": 30, "bankHeight": 20 },
                { "distanceM": 1000, "x": 10, "width": 30, "bankHeight": 20 }
              ],
              "landmarks": [
                { "name": "Evil", "distanceM": 200, "side": 1, "model": "../escape.glb" }
              ]
            }
        """.trimIndent()
        WaterwayParser.parse(badJson)
    }
}
