package app.crewrower.render

import app.crewrower.waterway.ColorRgb
import app.crewrower.waterway.LandmarkType
import app.crewrower.waterway.RiverSpline
import app.crewrower.waterway.TreeStyle
import app.crewrower.waterway.WaterwayPack
import app.crewrower.waterway.WaterwayRepository
import app.crewrower.waterway.ZoneType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * Chunked low-poly world geometry generated directly from any [WaterwayPack]:
 * - Winding faceted river water mesh with zone-colored rapids foam
 * - Stepped low-poly canyon/fjord banks & mountain ridges with snow caps
 * - Deterministic trees, boulders, lanterns, built-in landmarks, and custom `.glb` models
 */
object RiverWorldBuilder {
    const val CHUNK_LENGTH_M = 250f

    data class WorldChunk(
        val startM: Float,
        val endM: Float,
        val terrainMesh: MeshData,
        val waterMesh: MeshData,
        val waterfallMesh: MeshData,
    )

    fun buildChunks(
        pack: WaterwayPack,
        spline: RiverSpline,
        repository: WaterwayRepository,
    ): List<WorldChunk> {
        val customGlbCache = HashMap<String, MeshData?>()
        val pineCache = LowPolyMeshes.buildPineTree(1f)
        val birchGreen = LowPolyMeshes.buildBirchTree(1f, autumn = false)
        val birchAutumn = LowPolyMeshes.buildBirchTree(1f, autumn = true)
        val boulderCache = LowPolyMeshes.buildLandmark(LandmarkType.Boulder, pack.terrain.bankMid)
        val lanternCache = LowPolyMeshes.buildLandmark(LandmarkType.Lantern, ColorRgb(1f, 0.78f, 0.35f))

        val chunks = ArrayList<WorldChunk>()
        val totalLen = pack.lengthMeters + 180f // Extra horizon past finish line
        var start = -40f
        var chunkIdx = 0

        while (start < totalLen) {
            val end = (start + CHUNK_LENGTH_M).coerceAtMost(totalLen)
            val terrain = MeshBuilder(4096)
            val water = MeshBuilder(2048)
            val waterfalls = MeshBuilder(512)

            buildRiverAndBanks(pack, spline, start, end, terrain, water)
            placeProceduralScenery(
                pack, spline, start, end, chunkIdx,
                terrain, pineCache, birchGreen, birchAutumn, boulderCache, lanternCache,
            )
            placeLandmarks(pack, spline, start, end, terrain, waterfalls, repository, customGlbCache)

            chunks.add(WorldChunk(start, end, terrain.build(), water.build(), waterfalls.build()))
            start = end
            chunkIdx++
        }
        return chunks
    }

    private fun buildRiverAndBanks(
        pack: WaterwayPack,
        spline: RiverSpline,
        startM: Float,
        endM: Float,
        terrain: MeshBuilder,
        water: MeshBuilder,
    ) {
        val stepM = 12f
        val samples = ArrayList<RiverSpline.Sample>()
        var d = startM
        while (d < endM) {
            samples.add(spline.sampleAt(d.coerceAtLeast(0f)).copy(z = -d, distanceM = d))
            d += stepM
        }
        samples.add(spline.sampleAt(endM.coerceAtLeast(0f)).copy(z = -endM, distanceM = endM))

        val lateralCols = 6
        for (i in 0 until samples.lastIndex) {
            val s0 = samples[i]
            val s1 = samples[i + 1]
            val zone = spline.zoneAt(s0.distanceM)
            val isRapids = zone?.type == ZoneType.Rapids

            // Faceted river water strip across width
            for (c in 0 until lateralCols) {
                val u0 = (c.toFloat() / lateralCols) * 2f - 1f
                val u1 = ((c + 1).toFloat() / lateralCols) * 2f - 1f
                val x00 = s0.x + u0 * (s0.width * 0.54f)
                val x01 = s0.x + u1 * (s0.width * 0.54f)
                val x10 = s1.x + u0 * (s1.width * 0.54f)
                val x11 = s1.x + u1 * (s1.width * 0.54f)

                val edgeFactor = (abs(u0 + u1) * 0.5f).coerceIn(0f, 1f)
                val baseColor = lerpColor(pack.water.deep, pack.water.shallow, edgeFactor)
                val waterColor = if (isRapids && ((i + c) % 2 == 0)) {
                    lerpColor(baseColor, pack.water.foam, 0.42f)
                } else {
                    baseColor
                }
                water.addQuad(
                    x00, 0f, s0.z,
                    x01, 0f, s0.z,
                    x11, 0f, s1.z,
                    x10, 0f, s1.z,
                    waterColor,
                )
            }

            // Left & right terraced low-poly canyon/mountain banks
            for (side in listOf(-1f, 1f)) {
                val rings = floatArrayOf(0.50f, 0.68f, 1.15f, 1.95f, 3.30f)
                for (r in 0 until rings.lastIndex) {
                    val rx0a = s0.x + side * (s0.width * rings[r])
                    val rx0b = s0.x + side * (s0.width * rings[r + 1])
                    val rx1a = s1.x + side * (s1.width * rings[r])
                    val rx1b = s1.x + side * (s1.width * rings[r + 1])

                    val h0a = bankElevation(r, s0.distanceM, s0.bankHeight, side, pack.terrain.roughness)
                    val h0b = bankElevation(r + 1, s0.distanceM, s0.bankHeight, side, pack.terrain.roughness)
                    val h1a = bankElevation(r, s1.distanceM, s1.bankHeight, side, pack.terrain.roughness)
                    val h1b = bankElevation(r + 1, s1.distanceM, s1.bankHeight, side, pack.terrain.roughness)

                    val avgH = (h0a + h0b + h1a + h1b) * 0.25f
                    val col = terrainColorForHeight(avgH, s0.bankHeight, pack.terrain)

                    if (side > 0f) {
                        terrain.addQuad(rx0a, h0a, s0.z, rx0b, h0b, s0.z, rx1b, h1b, s1.z, rx1a, h1a, s1.z, col)
                    } else {
                        terrain.addQuad(rx0b, h0b, s0.z, rx0a, h0a, s0.z, rx1a, h1a, s1.z, rx1b, h1b, s1.z, col)
                    }
                }
            }
        }
    }

    private fun bankElevation(ring: Int, distM: Float, bankHeight: Float, side: Float, roughness: Float): Float {
        if (ring == 0) return -0.8f
        val wave1 = sin(distM * 0.018f + side * 1.9f + ring * 1.1f)
        val wave2 = sin(distM * 0.047f - side * 2.7f + ring * 2.3f)
        val noise = (0.65f + 0.35f * wave1 + 0.22f * wave2 * roughness).coerceAtLeast(0.25f)
        return when (ring) {
            1 -> 1.8f + 1.4f * noise
            2 -> bankHeight * 0.36f * noise
            3 -> bankHeight * 0.85f * noise
            else -> bankHeight * 1.35f * noise
        }
    }

    private fun terrainColorForHeight(h: Float, bankHeight: Float, t: app.crewrower.waterway.TerrainPalette): ColorRgb {
        val norm = (h / bankHeight.coerceAtLeast(10f)).coerceIn(0f, 1.5f)
        return when {
            norm < 0.26f -> t.bankLow
            norm < 0.62f -> t.bankMid
            norm < 0.96f -> t.bankHigh
            else -> t.snowCap
        }
    }

    private fun placeProceduralScenery(
        pack: WaterwayPack,
        spline: RiverSpline,
        startM: Float,
        endM: Float,
        chunkIdx: Int,
        terrain: MeshBuilder,
        pine: MeshData,
        birchGreen: MeshData,
        birchAutumn: MeshData,
        boulder: MeshData,
        lantern: MeshData,
    ) {
        val rng = Random(pack.id.hashCode() * 31 + chunkIdx * 997)
        val treeCount = (28 * pack.scenery.treeDensity).toInt().coerceIn(0, 60)
        for (i in 0 until treeCount) {
            val d = startM + rng.nextFloat() * (endM - startM)
            if (d < 0f) continue
            val s = spline.sampleAt(d)
            val side = if (rng.nextBoolean()) 1f else -1f
            val distOut = s.width * (0.62f + rng.nextFloat() * 0.55f)
            val x = s.x + side * distOut
            val y = 1.6f + ((distOut / s.width) - 0.62f) * s.bankHeight * 0.45f
            val scale = 0.85f + rng.nextFloat() * 0.95f
            val yaw = rng.nextFloat() * (2f * PI.toFloat())
            val mesh = when (pack.scenery.treeStyle) {
                TreeStyle.Pine -> pine
                TreeStyle.Birch -> if (rng.nextFloat() < 0.4f) birchAutumn else birchGreen
                TreeStyle.Mixed -> when (rng.nextInt(3)) {
                    0 -> pine
                    1 -> birchGreen
                    else -> birchAutumn
                }
            }
            terrain.appendTransformed(mesh, x, y, -d, scale, yaw)
        }

        val rockCount = (10 * pack.scenery.rockDensity).toInt().coerceIn(0, 24)
        for (i in 0 until rockCount) {
            val d = startM + rng.nextFloat() * (endM - startM)
            if (d < 0f) continue
            val s = spline.sampleAt(d)
            val side = if (rng.nextBoolean()) 1f else -1f
            val x = s.x + side * (s.width * (0.52f + rng.nextFloat() * 0.14f))
            val scale = 0.5f + rng.nextFloat() * 0.9f
            terrain.appendTransformed(boulder, x, -0.2f, -d, scale, rng.nextFloat() * 6.28f)
        }

        val lanternStep = pack.scenery.lanternSpacingM
        if (lanternStep >= 25f) {
            var d = ((startM / lanternStep).toInt() * lanternStep).coerceAtLeast(lanternStep)
            while (d < endM) {
                val s = spline.sampleAt(d)
                for (side in listOf(-1f, 1f)) {
                    val x = s.x + side * (s.width * 0.56f)
                    val yaw = if (side > 0f) PI.toFloat() else 0f
                    terrain.appendTransformed(lantern, x, 0.8f, -d, 1.0f, yaw)
                }
                d += lanternStep
            }
        }
    }

    private fun placeLandmarks(
        pack: WaterwayPack,
        spline: RiverSpline,
        startM: Float,
        endM: Float,
        terrain: MeshBuilder,
        waterfalls: MeshBuilder,
        repository: WaterwayRepository,
        glbCache: MutableMap<String, MeshData?>,
    ) {
        for (lm in pack.landmarks) {
            if (lm.distanceM < startM || lm.distanceM >= endM) continue
            val s = spline.sampleAt(lm.distanceM)
            val x = if (lm.side == 0) {
                s.x + lm.lateralOffset
            } else {
                s.x + lm.side * (s.width * 0.56f + lm.lateralOffset)
            }
            val y = when (lm.type) {
                LandmarkType.Buoy, LandmarkType.Dock -> 0f
                LandmarkType.Waterfall -> 0.2f
                LandmarkType.CastleTower -> 4.5f
                LandmarkType.MountainPeak -> 2.5f
                else -> 0.8f
            }
            val yawRad = Math.toRadians(lm.yawDeg.toDouble()).toFloat()
            if (lm.type == LandmarkType.Waterfall && lm.modelPath == null) {
                terrain.appendTransformed(LowPolyMeshes.buildWaterfallCliff(), x, y, -lm.distanceM, lm.scale, yawRad)
                waterfalls.appendTransformed(LowPolyMeshes.buildWaterfallCascade(lm.color), x, y, -lm.distanceM, lm.scale, yawRad)
                continue
            }
            val mesh = if (lm.modelPath != null) {
                glbCache.getOrPut(lm.modelPath) {
                    repository.openPackResource(pack, lm.modelPath)?.use {
                        GlbLoader.load(it, lm.color)
                    }
                } ?: LowPolyMeshes.buildLandmark(lm.type, lm.color)
            } else {
                LowPolyMeshes.buildLandmark(lm.type, lm.color)
            }
            terrain.appendTransformed(mesh, x, y, -lm.distanceM, lm.scale, yawRad)
        }
    }

    private fun lerpColor(a: ColorRgb, b: ColorRgb, t: Float): ColorRgb {
        val k = t.coerceIn(0f, 1f)
        return ColorRgb(
            a.r + (b.r - a.r) * k,
            a.g + (b.g - a.g) * k,
            a.b + (b.b - a.b) * k,
        )
    }
}
