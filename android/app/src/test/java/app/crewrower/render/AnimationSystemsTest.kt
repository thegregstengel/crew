package app.crewrower.render

import app.crewrower.waterway.ColorRgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationSystemsTest {

    @Test
    fun splashParticleSystemSpawnsBuildsGeometryAndExpires() {
        val particles = SplashParticleSystem(maxParticles = 32)
        particles.spawnBurst(0f, 0.2f, 0f, count = 8, spreadSpeed = 1.5f, upSpeed = 2.0f, color = ColorRgb(1f, 1f, 1f))
        particles.update(0.016f)
        assertEquals(8, particles.activeCount)
        assertEquals(8 * 12, particles.buildVertexArray())

        // Advance well past max lifetime so all droplets settle and expire
        repeat(40) { particles.update(0.05f) }
        assertEquals(0, particles.activeCount)
    }

    @Test
    fun animatedMeshGeneratorsProduceValidFlatShadedGeometry() {
        val cyan = ColorRgb(0.2f, 0.9f, 1f)
        assertTrue(LowPolyMeshes.buildCloudCluster().vertexCount > 0)
        assertTrue(LowPolyMeshes.buildBirdWing(1f).vertexCount >= 6)
        assertTrue(LowPolyMeshes.buildBirdWing(-1f).vertexCount >= 6)
        assertTrue(LowPolyMeshes.buildWaterfallCliff().vertexCount > 0)
        assertTrue(LowPolyMeshes.buildWaterfallCascade(ColorRgb(0.8f, 0.95f, 1f)).vertexCount > 0)
        assertTrue(LowPolyMeshes.buildGhostBoatBody(cyan).vertexCount > 0)
        assertTrue(LowPolyMeshes.buildBoatHull(ColorRgb(0.95f, 0.97f, 1f), cyan, ColorRgb(0.9f, 0.94f, 0.98f)).vertexCount > 0)
        assertTrue(LowPolyMeshes.buildRowerLegs(cyan).vertexCount > 0)
        assertTrue(LowPolyMeshes.buildRowerUpperBody(cyan, ColorRgb(0.1f, 0.12f, 0.18f)).vertexCount > 0)
        assertTrue(LowPolyMeshes.buildRowerHeadAndCap(ColorRgb(0.1f, 0.12f, 0.18f)).vertexCount > 0)
        assertTrue(LowPolyMeshes.buildRowerTorsoTextured().vertexCount > 0)
        assertTrue(LowPolyMeshes.buildTexturedWaterfallCascade().vertexCount > 0)
        assertTrue(LowPolyMeshes.buildWaterfallMistPlumes().vertexCount > 0)
        assertTrue(LowPolyMeshes.buildOar(cyan, 1f).vertexCount > 0)
        assertTrue(LowPolyMeshes.buildOar(cyan, -1f).vertexCount > 0)
        assertTrue(LowPolyMeshes.buildOarOutboard(cyan, 1f).vertexCount > 0)
        assertTrue(LowPolyMeshes.buildOarOutboard(cyan, -1f).vertexCount > 0)
        assertTrue(LowPolyMeshes.buildOarInboard().vertexCount > 0)
        assertTrue(LowPolyMeshes.buildArmSegment().vertexCount > 0)
        assertTrue(LowPolyMeshes.buildPineTree().vertexCount > 0)
        assertTrue(LowPolyMeshes.buildDistantAlpineVista(ColorRgb(0.5f, 0.55f, 0.6f), ColorRgb(0.95f, 0.98f, 1f)).vertexCount > 0)
        assertTrue(LowPolyMeshes.buildBoulderCluster(ColorRgb(0.5f, 0.55f, 0.6f)).vertexCount > 0)
    }
}
