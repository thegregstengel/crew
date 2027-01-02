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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Chunked low-poly alpine/canyon world builder generated directly from any [WaterwayPack]:
 * - Reflective faceted river water with shore-edge & rapids masks encoded in vertex attributes
 * - Dramatic ridged-noise angular mountain peaks, steep fjord cliffs, grassy shore terraces,
 *   slope-driven rock vs snow coloring, and subtle shoreline ambient occlusion
 * - Dense multi-tiered pine/birch forest clusters planted accurately on terrain elevation,
 *   crystalline shoreline boulders, lanterns, landmarks, and custom `.glb` models
 */
object RiverWorldBuilder {
    const val CHUNK_LENGTH_M = 240f

    private val BANK_RINGS = floatArrayOf(0.495f, 0.545f, 0.69f, 0.98f, 1.44f, 2.18f, 3.35f)

    data class WorldChunk(
        val startM: Float,
        val endM: Float,
        val terrainMesh: MeshData,
        val waterMesh: MeshData,
        val waterfallMesh: TexturedMeshData,
        val mistMesh: TexturedMeshData,
    )

    fun buildChunks(
        pack: WaterwayPack,
        spline: RiverSpline,
        repository: WaterwayRepository,
    ): List<WorldChunk> {
        val customGlbCache = HashMap<String, MeshData?>()
        val pineVariants = arrayOf(
            LowPolyMeshes.buildPineTree(1.0f, tintOffset = -0.02f, seed = 1.1f),
            LowPolyMeshes.buildPineTree(1.0f, tintOffset =  0.02f, seed = 3.7f),
            LowPolyMeshes.buildPineTree(1.0f, tintOffset =  0.05f, seed = 6.4f),
        )
        val birchGreen = LowPolyMeshes.buildBirchTree(1f, autumn = false)
        val birchAutumn = LowPolyMeshes.buildBirchTree(1f, autumn = true)
        val boulderCache = LowPolyMeshes.buildBoulderCluster(pack.terrain.bankMid)
        val lanternCache = LowPolyMeshes.buildLandmark(LandmarkType.Lantern, ColorRgb(1f, 0.78f, 0.35f))

        val chunks = ArrayList<WorldChunk>()
        val totalLen = pack.lengthMeters + 220f
        var start = -40f
        var chunkIdx = 0

        while (start < totalLen) {
            val end = (start + CHUNK_LENGTH_M).coerceAtMost(totalLen)
            val terrain = MeshBuilder(12288)
            val water = MeshBuilder(4096)
            val waterfalls = TexturedMeshBuilder(1024)
            val mist = TexturedMeshBuilder(512)

            buildRiverAndBanks(pack, spline, start, end, terrain, water)
            placeProceduralScenery(
                pack, spline, start, end, chunkIdx,
                terrain, pineVariants, birchGreen, birchAutumn, boulderCache, lanternCache,
            )
            placeLandmarks(pack, spline, start, end, terrain, waterfalls, mist, repository, customGlbCache)

            chunks.add(WorldChunk(start, end, terrain.build(), water.build(), waterfalls.build(), mist.build()))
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
        val stepM = 10f
        val samples = ArrayList<RiverSpline.Sample>()
        var d = startM
        while (d < endM) {
            samples.add(spline.sampleAt(d.coerceAtLeast(0f)).copy(z = -d, distanceM = d))
            d += stepM
        }
        samples.add(spline.sampleAt(endM.coerceAtLeast(0f)).copy(z = -endM, distanceM = endM))

        val lateralCols = 10
        for (i in 0 until samples.lastIndex) {
            val s0 = samples[i]
            val s1 = samples[i + 1]
            val zone = spline.zoneAt(s0.distanceM)
            val rapidsVal = if (zone?.type == ZoneType.Rapids) 1f else 0f

            // Reflective faceted water strip with shore proximity in normal.x & rapids in normal.y
            for (c in 0 until lateralCols) {
                val u0 = (c.toFloat() / lateralCols) * 2f - 1f
                val u1 = ((c + 1).toFloat() / lateralCols) * 2f - 1f
                val x00 = s0.x + u0 * (s0.width * 0.54f)
                val x01 = s0.x + u1 * (s0.width * 0.54f)
                val x10 = s1.x + u0 * (s1.width * 0.54f)
                val x11 = s1.x + u1 * (s1.width * 0.54f)

                val shore0 = abs(u0).coerceIn(0f, 1f)
                val shore1 = abs(u1).coerceIn(0f, 1f)
                val col0 = lerpColor(pack.water.deep, pack.water.shallow, shore0 * 0.85f)
                val col1 = lerpColor(pack.water.deep, pack.water.shallow, shore1 * 0.85f)

                // Upward-facing (+Y) triangles with alternating diagonals for crisp low-poly water facets
                if ((i + c) % 2 == 0) {
                    water.addCustomNormalTriangle(
                        x00, 0f, s0.z, shore0, rapidsVal, 0f, col0,
                        x01, 0f, s0.z, shore1, rapidsVal, 0f, col1,
                        x11, 0f, s1.z, shore1, rapidsVal, 0f, col1,
                    )
                    water.addCustomNormalTriangle(
                        x00, 0f, s0.z, shore0, rapidsVal, 0f, col0,
                        x11, 0f, s1.z, shore1, rapidsVal, 0f, col1,
                        x10, 0f, s1.z, shore0, rapidsVal, 0f, col0,
                    )
                } else {
                    water.addCustomNormalTriangle(
                        x00, 0f, s0.z, shore0, rapidsVal, 0f, col0,
                        x01, 0f, s0.z, shore1, rapidsVal, 0f, col1,
                        x10, 0f, s1.z, shore0, rapidsVal, 0f, col0,
                    )
                    water.addCustomNormalTriangle(
                        x01, 0f, s0.z, shore1, rapidsVal, 0f, col1,
                        x11, 0f, s1.z, shore1, rapidsVal, 0f, col1,
                        x10, 0f, s1.z, shore0, rapidsVal, 0f, col0,
                    )
                }
            }

            // Dramatic craggy low-poly fjord/canyon terrain on both banks
            for (side in listOf(-1f, 1f)) {
                for (r in 0 until BANK_RINGS.lastIndex) {
                    val rx0a = s0.x + side * (s0.width * BANK_RINGS[r])
                    val rx0b = s0.x + side * (s0.width * BANK_RINGS[r + 1])
                    val rx1a = s1.x + side * (s1.width * BANK_RINGS[r])
                    val rx1b = s1.x + side * (s1.width * BANK_RINGS[r + 1])

                    val h0a = bankElevation(r, s0.distanceM, s0.bankHeight, side, pack.terrain.roughness)
                    val h0b = bankElevation(r + 1, s0.distanceM, s0.bankHeight, side, pack.terrain.roughness)
                    val h1a = bankElevation(r, s1.distanceM, s1.bankHeight, side, pack.terrain.roughness)
                    val h1b = bankElevation(r + 1, s1.distanceM, s1.bankHeight, side, pack.terrain.roughness)

                    val avgH = (h0a + h0b + h1a + h1b) * 0.25f
                    val dxSpan = abs(rx0b - rx0a).coerceAtLeast(1f)
                    val slope = abs((h0b + h1b) * 0.5f - (h0a + h1a) * 0.5f) / dxSpan
                    val jitter = sin(s0.distanceM * 0.17f + r * 3.1f + side * 2.4f) * 0.055f

                    val colA = terrainColorForFacet(avgH, s0.bankHeight, slope, r, jitter, pack.terrain)
                    val colB = terrainColorForFacet(avgH, s0.bankHeight, slope, r, -jitter * 0.8f, pack.terrain)

                    // Alternate quad diagonals for angular crystalline alpine facets
                    val flip = ((i + r) and 1) == 0
                    if (side > 0f) {
                        if (flip) {
                            terrain.addTriangle(rx0a, h0a, s0.z, rx0b, h0b, s0.z, rx1b, h1b, s1.z, colA)
                            terrain.addTriangle(rx0a, h0a, s0.z, rx1b, h1b, s1.z, rx1a, h1a, s1.z, colB)
                        } else {
                            terrain.addTriangle(rx0a, h0a, s0.z, rx0b, h0b, s0.z, rx1a, h1a, s1.z, colA)
                            terrain.addTriangle(rx0b, h0b, s0.z, rx1b, h1b, s1.z, rx1a, h1a, s1.z, colB)
                        }
                    } else {
                        if (flip) {
                            terrain.addTriangle(rx0b, h0b, s0.z, rx0a, h0a, s0.z, rx1a, h1a, s1.z, colA)
                            terrain.addTriangle(rx0b, h0b, s0.z, rx1a, h1a, s1.z, rx1b, h1b, s1.z, colB)
                        } else {
                            terrain.addTriangle(rx0b, h0b, s0.z, rx0a, h0a, s0.z, rx1b, h1b, s1.z, colA)
                            terrain.addTriangle(rx0a, h0a, s0.z, rx1a, h1a, s1.z, rx1b, h1b, s1.z, colB)
                        }
                    }
                }
            }
        }
    }

    /** Ridged multi-octave pseudo-noise creating sharp alpine peaks and steep terraced fjord cliffs. */
    private fun ridgedNoise(distM: Float, side: Float, ring: Int): Float {
        val f1 = 1f - abs(sin(distM * 0.011f + side * 1.7f + ring * 0.9f))
        val f2 = 1f - abs(sin(distM * 0.027f - side * 2.9f + ring * 1.8f))
        val f3 = 1f - abs(cos(distM * 0.063f + side * 0.8f - ring * 2.4f))
        return (f1 * f1 * 0.56f + f2 * f2 * 0.30f + f3 * 0.14f)
    }

    private fun bankElevation(ring: Int, distM: Float, bankHeight: Float, side: Float, roughness: Float): Float {
        if (ring == 0) return -1.2f
        val rNoise = ridgedNoise(distM, side, ring)
        val modulation = (0.58f + 0.92f * rNoise * roughness).coerceIn(0.38f, 2.15f)
        // Gentle grassy/pine fjord terraces near waterline opening into towering snow-capped alpine peaks!
        return when (ring) {
            1 -> 1.1f + 1.6f * modulation
            2 -> 4.0f + bankHeight * 0.22f * modulation
            3 -> bankHeight * 0.62f * modulation
            4 -> bankHeight * 1.15f * modulation
            5 -> bankHeight * 1.72f * modulation
            else -> bankHeight * 2.40f * modulation
        }
    }

    private fun interpolateBankElevation(
        ringFactor: Float,
        distM: Float,
        bankHeight: Float,
        side: Float,
        roughness: Float,
    ): Float {
        for (r in 0 until BANK_RINGS.lastIndex) {
            val a = BANK_RINGS[r]
            val b = BANK_RINGS[r + 1]
            if (ringFactor <= b || r == BANK_RINGS.lastIndex - 1) {
                val t = ((ringFactor - a) / (b - a)).coerceIn(0f, 1f)
                val ha = bankElevation(r, distM, bankHeight, side, roughness)
                val hb = bankElevation(r + 1, distM, bankHeight, side, roughness)
                return ha + (hb - ha) * t
            }
        }
        return 1.5f
    }

    private fun terrainColorForFacet(
        h: Float,
        bankHeight: Float,
        slope: Float,
        ring: Int,
        jitter: Float,
        t: app.crewrower.waterway.TerrainPalette,
    ): ColorRgb {
        val normH = (h / bankHeight.coerceAtLeast(12f)).coerceIn(0f, 2.4f)
        val darkCliff = ColorRgb(t.bankMid.r * 0.72f, t.bankMid.g * 0.70f, t.bankMid.b * 0.72f)
        val base = when {
            // Rocky shoreline & sunlit mossy grass terraces meeting the emerald fjord water
            ring == 0 -> lerpColor(darkCliff, t.bankLow, if (slope > 0.65f) 0.35f else 0.72f)
            // Crisp faceted gleaming snowfields & snow-capped alpine peaks framing the sky!
            normH > 0.68f -> t.snowCap
            normH > 0.48f && slope < 0.95f -> lerpColor(t.bankHigh, t.snowCap, ((normH - 0.48f) / 0.20f).coerceIn(0f, 1f))
            // Steep dramatic faceted warm-taupe & slate fjord cliff faces!
            slope > 0.48f && normH > 0.14f -> lerpColor(t.bankMid, t.bankHigh, ((normH - 0.14f) / 0.55f).coerceIn(0f, 1f))
            // Rich sunlit alpine spruce-meadow benches between cliff faces
            normH < 0.34f -> lerpColor(t.bankLow, t.bankMid, 0.20f)
            normH < 0.60f -> lerpColor(t.bankMid, t.bankHigh, ((normH - 0.34f) / 0.26f).coerceIn(0f, 1f))
            else -> t.bankHigh
        }
        val ao = if (ring == 0) 0.84f else 1.0f
        val mult = (ao + jitter * 1.35f).coerceIn(0.68f, 1.18f)
        return ColorRgb(
            (base.r * mult).coerceIn(0f, 1f),
            (base.g * mult).coerceIn(0f, 1f),
            (base.b * mult).coerceIn(0f, 1f),
        )
    }

    private fun placeProceduralScenery(
        pack: WaterwayPack,
        spline: RiverSpline,
        startM: Float,
        endM: Float,
        chunkIdx: Int,
        terrain: MeshBuilder,
        pineVariants: Array<MeshData>,
        birchGreen: MeshData,
        birchAutumn: MeshData,
        boulder: MeshData,
        lantern: MeshData,
    ) {
        val rng = Random(pack.id.hashCode() * 31 + chunkIdx * 997)
        val treeCount = (70 * pack.scenery.treeDensity).toInt().coerceIn(0, 92)
        for (i in 0 until treeCount) {
            val d = startM + rng.nextFloat() * (endM - startM)
            if (d < -10f) continue
            val s = spline.sampleAt(d.coerceAtLeast(0f))
            val side = if (rng.nextBoolean()) 1f else -1f
            // Dense layered pine forests blanketing shoreline benches and cliff shelves!
            val ringFactor = 0.525f + rng.nextFloat() * 0.68f
            val x = s.x + side * (s.width * ringFactor)
            val y = interpolateBankElevation(ringFactor, d, s.bankHeight, side, pack.terrain.roughness) - 0.65f
            if (y > s.bankHeight * 0.78f) continue

            val scale = 0.68f + rng.nextFloat() * 1.15f
            val yaw = rng.nextFloat() * (2f * PI.toFloat())
            val mesh = when (pack.scenery.treeStyle) {
                TreeStyle.Pine -> pineVariants[rng.nextInt(pineVariants.size)]
                TreeStyle.Birch -> if (rng.nextFloat() < 0.42f) birchAutumn else birchGreen
                TreeStyle.Mixed -> when (rng.nextInt(4)) {
                    0, 1 -> pineVariants[rng.nextInt(pineVariants.size)]
                    2 -> birchGreen
                    else -> birchAutumn
                }
            }
            terrain.appendTransformed(mesh, x, max(y, 0.5f), -d, scale, yaw)
        }

        // Prominent angular dark granite shoreline boulders framing both river edges!
        val rockCount = (24 * pack.scenery.rockDensity).toInt().coerceIn(0, 38)
        for (i in 0 until rockCount) {
            val d = startM + rng.nextFloat() * (endM - startM)
            if (d < -5f) continue
            val s = spline.sampleAt(d.coerceAtLeast(0f))
            val side = if (rng.nextBoolean()) 1f else -1f
            val ringFactor = 0.485f + rng.nextFloat() * 0.12f
            val x = s.x + side * (s.width * ringFactor)
            val scale = 0.65f + rng.nextFloat() * 1.25f
            terrain.appendTransformed(boulder, x, -0.35f, -d, scale, rng.nextFloat() * 6.28f)
        }

        val lanternStep = pack.scenery.lanternSpacingM
        if (lanternStep >= 25f) {
            var d = ((startM / lanternStep).toInt() * lanternStep).coerceAtLeast(lanternStep)
            while (d < endM) {
                val s = spline.sampleAt(d)
                for (side in listOf(-1f, 1f)) {
                    val x = s.x + side * (s.width * 0.55f)
                    val yaw = if (side > 0f) PI.toFloat() else 0f
                    terrain.appendTransformed(lantern, x, 0.7f, -d, 1.0f, yaw)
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
        waterfalls: TexturedMeshBuilder,
        mist: TexturedMeshBuilder,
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
                LandmarkType.Waterfall -> 0.0f
                LandmarkType.CastleTower -> 4.5f
                LandmarkType.MountainPeak -> 2.5f
                else -> 0.8f
            }
            val yawRad = Math.toRadians(lm.yawDeg.toDouble()).toFloat()
            if (lm.type == LandmarkType.Waterfall && lm.modelPath == null) {
                terrain.appendTransformed(LowPolyMeshes.buildWaterfallCliff(), x, y, -lm.distanceM, lm.scale, yawRad)
                waterfalls.appendTransformed(LowPolyMeshes.buildTexturedWaterfallCascade(), x, y, -lm.distanceM, lm.scale, yawRad)
                mist.appendTransformed(LowPolyMeshes.buildWaterfallMistPlumes(), x, y, -lm.distanceM, lm.scale, yawRad)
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
