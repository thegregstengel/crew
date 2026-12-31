package app.crewrower.render

import app.crewrower.waterway.ColorRgb
import app.crewrower.waterway.LandmarkType

/**
 * Procedural flat-shaded low-poly mesh generators for the player shell (with custom
 * unlockable colors), animated rower torso, oars, ghost shells, trees, and all
 * built-in Waterway Pack landmark archetypes.
 */
object LowPolyMeshes {

    /**
     * Sleek low-poly racing shell aligned along -Z (bow at z = -4.2, stern at z = +2.6).
     * Camera sits right behind the rower at z ~ +2.05 looking forward to the pointed bow!
     */
    fun buildBoatHull(hullColor: ColorRgb, trimColor: ColorRgb, deckColor: ColorRgb): MeshData {
        val b = MeshBuilder(1024)
        val stations = listOf(
            // z, halfWidth, bottomY, gunwaleY
            floatArrayOf(-4.4f, 0.02f, 0.16f, 0.24f),
            floatArrayOf(-3.1f, 0.24f, 0.02f, 0.30f),
            floatArrayOf(-1.6f, 0.42f, -0.06f, 0.34f),
            floatArrayOf(0.0f, 0.48f, -0.08f, 0.36f),
            floatArrayOf(1.2f, 0.42f, -0.06f, 0.34f),
            floatArrayOf(2.4f, 0.18f, 0.04f, 0.28f),
        )
        val innerDark = ColorRgb(hullColor.r * 0.48f, hullColor.g * 0.48f, hullColor.b * 0.52f)

        for (i in 0 until stations.lastIndex) {
            val s0 = stations[i]
            val s1 = stations[i + 1]
            // Right hull side
            b.addQuad(
                s0[1], s0[3], s0[0],
                0f, s0[2], s0[0],
                0f, s1[2], s1[0],
                s1[1], s1[3], s1[0],
                hullColor,
            )
            // Left hull side
            b.addQuad(
                0f, s0[2], s0[0],
                -s0[1], s0[3], s0[0],
                -s1[1], s1[3], s1[0],
                0f, s1[2], s1[0],
                hullColor,
            )
            // Foredeck & stern deck (leave cockpit open between z = -1.6 and z = +1.2)
            if (i < 2 || i >= 4) {
                b.addQuad(
                    -s0[1], s0[3], s0[0],
                    s0[1], s0[3], s0[0],
                    s1[1], s1[3], s1[0],
                    -s1[1], s1[3], s1[0],
                    deckColor,
                )
                // Center accent trim stripe on foredeck
                if (i < 2) {
                    val tw0 = s0[1] * 0.26f
                    val tw1 = s1[1] * 0.26f
                    b.addQuad(
                        -tw0, s0[3] + 0.015f, s0[0],
                        tw0, s0[3] + 0.015f, s0[0],
                        tw1, s1[3] + 0.015f, s1[0],
                        -tw1, s1[3] + 0.015f, s1[0],
                        trimColor,
                    )
                }
            } else {
                // Cockpit recessed floor + gunwale rails
                b.addQuad(
                    -s0[1] * 0.8f, 0.06f, s0[0],
                    s0[1] * 0.8f, 0.06f, s0[0],
                    s1[1] * 0.8f, 0.06f, s1[0],
                    -s1[1] * 0.8f, 0.06f, s1[0],
                    innerDark,
                )
                // Gunwale lip right & left
                b.addBox((s0[1] + s1[1]) * 0.5f, 0.36f, (s0[0] + s1[0]) * 0.5f, 0.04f, 0.03f, (s1[0] - s0[0]) * 0.5f, trimColor)
                b.addBox(-(s0[1] + s1[1]) * 0.5f, 0.36f, (s0[0] + s1[0]) * 0.5f, 0.04f, 0.03f, (s1[0] - s0[0]) * 0.5f, trimColor)
            }
        }
        // Outrigger wing bars (left and right oarlocks at z = -0.35)
        b.addBox(-0.62f, 0.42f, -0.35f, 0.30f, 0.025f, 0.03f, trimColor)
        b.addBox(0.62f, 0.42f, -0.35f, 0.30f, 0.025f, 0.03f, trimColor)
        return b.build()
    }

    /** Seated rower torso + shoulders + head (pivoted at hip origin y = 0.25). */
    fun buildRowerUpperBody(jerseyColor: ColorRgb, capColor: ColorRgb): MeshData {
        val b = MeshBuilder(512)
        val skin = ColorRgb(0.84f, 0.65f, 0.50f)
        val darkShorts = ColorRgb(0.14f, 0.17f, 0.22f)
        val stripe = ColorRgb(0.95f, 0.98f, 1.0f)

        // Seat & lower waist
        b.addBox(0f, 0.05f, 0f, 0.18f, 0.08f, 0.14f, darkShorts)
        // Torso singlet
        b.addBox(0f, 0.32f, 0f, 0.20f, 0.24f, 0.12f, jerseyColor)
        // Bold chest/back jersey stripe accent
        b.addBox(0f, 0.37f, 0.122f, 0.13f, 0.05f, 0.008f, stripe)
        // Shoulders + upper arms reaching slightly forward
        b.addBox(-0.24f, 0.44f, -0.06f, 0.065f, 0.07f, 0.16f, skin)
        b.addBox(0.24f, 0.44f, -0.06f, 0.065f, 0.07f, 0.16f, skin)
        // Forearms extending toward oar handles
        b.addBox(-0.23f, 0.34f, -0.25f, 0.05f, 0.05f, 0.16f, skin)
        b.addBox(0.23f, 0.34f, -0.25f, 0.05f, 0.05f, 0.16f, skin)
        // Neck & head
        b.addBox(0f, 0.59f, 0f, 0.055f, 0.05f, 0.055f, skin)
        b.addBox(0f, 0.72f, 0f, 0.11f, 0.11f, 0.11f, skin)
        // Sport cap
        b.addBox(0f, 0.80f, 0.01f, 0.118f, 0.045f, 0.12f, capColor)
        b.addBox(0f, 0.77f, -0.14f, 0.095f, 0.015f, 0.06f, capColor)
        return b.build()
    }

    /** Single oar with pivot at oarlock (0,0,0), extending along +X (mirror for left). */
    fun buildOar(bladeColor: ColorRgb, sideSign: Float): MeshData {
        val b = MeshBuilder(256)
        val shaftColor = ColorRgb(0.16f, 0.19f, 0.23f)
        val gripColor = ColorRgb(0.32f, 0.36f, 0.42f)
        // Inboard handle
        b.addBox(-0.34f * sideSign, 0f, 0f, 0.34f, 0.022f, 0.022f, gripColor)
        // Outboard carbon shaft
        b.addBox(0.95f * sideSign, -0.12f, 0f, 0.95f, 0.02f, 0.02f, shaftColor)
        // Spoon oar blade
        b.addBox(2.08f * sideSign, -0.24f, 0f, 0.34f, 0.08f, 0.018f, bladeColor)
        return b.build()
    }

    /** Complete ghost shell hull + seated rower silhouette (oars animated separately!). */
    fun buildGhostBoatBody(tint: ColorRgb): MeshData {
        val b = MeshBuilder(512)
        b.appendTransformed(buildBoatHull(tint, tint, tint), 0f, 0f, 0f)
        b.appendTransformed(buildRowerUpperBody(tint, tint), 0f, 0.22f, 0.15f)
        return b.build()
    }

    /** Fluffy low-poly faceted cloud cluster for drifting sky ambiance. */
    fun buildCloudCluster(tint: ColorRgb = ColorRgb(0.96f, 0.98f, 1.0f)): MeshData {
        val b = MeshBuilder(512)
        val shade = ColorRgb(tint.r * 0.90f, tint.g * 0.92f, tint.b * 0.96f)
        b.addBox(0f, 0f, 0f, 7.5f, 2.2f, 4.2f, shade, tint)
        b.addBox(-5.2f, -0.6f, 0.8f, 4.8f, 1.6f, 3.2f, shade, tint)
        b.addBox(5.6f, -0.5f, -0.6f, 4.6f, 1.7f, 3.1f, shade, tint)
        b.addBox(0.8f, 1.8f, -0.4f, 4.2f, 1.5f, 2.8f, tint, tint)
        return b.build()
    }

    /** Single stylized bird wing extending along +X (mirror with sideSign = -1 for left). */
    fun buildBirdWing(sideSign: Float, color: ColorRgb = ColorRgb(0.16f, 0.20f, 0.26f)): MeshData {
        val b = MeshBuilder(64)
        b.addTriangle(
            0f, 0f, -0.35f,
            0f, 0f, 0.28f,
            1.25f * sideSign, 0.08f, 0.05f,
            color,
        )
        b.addTriangle(
            0f, 0f, 0.28f,
            0f, 0f, -0.35f,
            1.25f * sideSign, 0.08f, 0.05f,
            color,
        )
        return b.build()
    }

    /** Separated waterfall cliff backing (static terrain). */
    fun buildWaterfallCliff(): MeshData {
        val b = MeshBuilder(128)
        val cliff = ColorRgb(0.36f, 0.41f, 0.46f)
        b.addBox(0f, 12f, -2.5f, 6.5f, 12f, 2.2f, cliff)
        return b.build()
    }

    /** Separated falling water ribbons & splash pool foam (rendered with animated cascade shader). */
    fun buildWaterfallCascade(color: ColorRgb): MeshData {
        val b = MeshBuilder(256)
        val highlight = ColorRgb(
            (color.r * 1.15f).coerceAtMost(1f),
            (color.g * 1.15f).coerceAtMost(1f),
            (color.b * 1.15f).coerceAtMost(1f),
        )
        val foam = ColorRgb(0.94f, 0.99f, 1f)
        b.addBox(-1.6f, 11.5f, 0f, 1.7f, 11.5f, 0.45f, color, highlight)
        b.addBox(2.2f, 10.5f, 0.2f, 1.3f, 10.5f, 0.4f, color, highlight)
        b.addBox(0.2f, 0.8f, 1.1f, 4.8f, 0.9f, 1.8f, foam)
        return b.build()
    }

    fun buildPineTree(scale: Float = 1f, tintOffset: Float = 0f): MeshData {
        val b = MeshBuilder(256)
        val trunk = ColorRgb(0.36f, 0.24f, 0.15f)
        val leafDark = ColorRgb(
            (0.13f + tintOffset).coerceIn(0.05f, 0.45f),
            (0.34f + tintOffset).coerceIn(0.15f, 0.65f),
            0.18f,
        )
        val leafLight = ColorRgb(
            (0.18f + tintOffset).coerceIn(0.08f, 0.55f),
            (0.45f + tintOffset).coerceIn(0.2f, 0.75f),
            0.22f,
        )
        b.addCylinder(0f, 0f, 0f, 0.35f * scale, 0.22f * scale, 1.8f * scale, 5, trunk)
        b.addCone(0f, 1.4f * scale, 0f, 2.0f * scale, 3.2f * scale, 6, leafDark)
        b.addCone(0f, 3.1f * scale, 0f, 1.55f * scale, 2.8f * scale, 6, leafLight)
        b.addCone(0f, 4.7f * scale, 0f, 1.05f * scale, 2.2f * scale, 5, leafDark)
        return b.build()
    }

    fun buildBirchTree(scale: Float = 1f, autumn: Boolean = false): MeshData {
        val b = MeshBuilder(256)
        val trunk = ColorRgb(0.84f, 0.82f, 0.78f)
        val crown = if (autumn) ColorRgb(0.86f, 0.48f, 0.18f) else ColorRgb(0.34f, 0.56f, 0.24f)
        val crown2 = if (autumn) ColorRgb(0.92f, 0.66f, 0.22f) else ColorRgb(0.45f, 0.64f, 0.28f)
        b.addCylinder(0f, 0f, 0f, 0.24f * scale, 0.16f * scale, 2.8f * scale, 5, trunk)
        b.addBox(0f, 3.8f * scale, 0f, 1.3f * scale, 1.35f * scale, 1.3f * scale, crown, crown2)
        b.addBox(0.6f * scale, 4.6f * scale, 0.4f * scale, 0.85f * scale, 0.9f * scale, 0.85f * scale, crown2)
        return b.build()
    }

    fun buildLandmark(type: LandmarkType, color: ColorRgb): MeshData {
        val b = MeshBuilder(512)
        val shade = ColorRgb(color.r * 0.75f, color.g * 0.75f, color.b * 0.78f)
        val highlight = ColorRgb(
            (color.r * 1.18f).coerceAtMost(1f),
            (color.g * 1.18f).coerceAtMost(1f),
            (color.b * 1.18f).coerceAtMost(1f),
        )
        when (type) {
            LandmarkType.Waterfall -> {
                val cliff = ColorRgb(0.36f, 0.41f, 0.46f)
                val foam = ColorRgb(0.92f, 0.98f, 1f)
                b.addBox(0f, 12f, -2.5f, 6.5f, 12f, 2.2f, cliff)
                b.addBox(-1.6f, 11.5f, 0f, 1.7f, 11.5f, 0.45f, color, highlight)
                b.addBox(2.2f, 10.5f, 0.2f, 1.3f, 10.5f, 0.4f, color, highlight)
                b.addBox(0.2f, 0.8f, 1.1f, 4.8f, 0.9f, 1.8f, foam)
            }
            LandmarkType.StoneMonument -> {
                // Towering guardian monolith / statue on stepped plinth
                b.addBox(0f, 2.2f, 0f, 3.8f, 2.2f, 3.8f, shade)
                b.addBox(0f, 9.5f, 0f, 2.5f, 5.5f, 2.2f, color)
                b.addBox(0f, 17.5f, 0f, 3.1f, 3.2f, 2.0f, highlight)
                // Raised guardian arm & crown
                b.addBox(2.8f, 18.5f, 1.4f, 0.9f, 3.0f, 1.6f, color)
                b.addBox(0f, 22.8f, 0f, 1.5f, 2.2f, 1.5f, highlight)
                b.addCone(0f, 24.8f, 0f, 1.6f, 2.6f, 5, shade)
            }
            LandmarkType.StoneArch -> {
                b.addBox(-4.2f, 6f, 0f, 1.6f, 6f, 1.8f, color)
                b.addBox(4.2f, 6f, 0f, 1.6f, 6f, 1.8f, color)
                b.addBox(0f, 12.6f, 0f, 6.4f, 1.4f, 2.1f, highlight)
                b.addBox(0f, 14.3f, 0f, 4.5f, 0.7f, 1.7f, shade)
            }
            LandmarkType.CastleTower -> {
                b.addBox(0f, 7f, 0f, 3.5f, 7f, 3.5f, color)
                b.addBox(0f, 14.6f, 0f, 4.1f, 0.9f, 4.1f, shade)
                // Battlement merlons
                for (dx in listOf(-3.2f, 0f, 3.2f)) {
                    for (dz in listOf(-3.2f, 3.2f)) {
                        b.addBox(dx, 16.0f, dz, 0.75f, 0.8f, 0.75f, highlight)
                    }
                }
                b.addCone(0f, 15.5f, 0f, 2.6f, 4.5f, 6, ColorRgb(0.28f, 0.36f, 0.48f))
            }
            LandmarkType.MountainPeak -> {
                b.addCone(0f, 0f, 0f, 14f, 26f, 6, color)
                b.addCone(0f, 17f, 0f, 5.4f, 9.4f, 6, ColorRgb(0.94f, 0.97f, 1f))
            }
            LandmarkType.Lantern -> {
                val post = ColorRgb(0.32f, 0.22f, 0.14f)
                val glow = ColorRgb(1.0f, 0.76f, 0.30f)
                b.addBox(0f, 2.0f, 0f, 0.18f, 2.0f, 0.18f, post)
                b.addBox(0.45f, 3.7f, 0f, 0.55f, 0.12f, 0.14f, post)
                b.addBox(0.85f, 3.15f, 0f, 0.32f, 0.42f, 0.32f, glow, glow)
            }
            LandmarkType.Dock -> {
                val wood = ColorRgb(0.55f, 0.38f, 0.24f)
                val darkWood = ColorRgb(0.38f, 0.26f, 0.16f)
                b.addBox(0f, 0.9f, 0f, 3.2f, 0.18f, 1.8f, wood)
                for (dx in listOf(-2.6f, 0f, 2.6f)) {
                    for (dz in listOf(-1.3f, 1.3f)) {
                        b.addCylinder(dx, -0.5f, dz, 0.22f, 0.20f, 2.2f, 5, darkWood)
                    }
                }
            }
            LandmarkType.Buoy -> {
                b.addCone(0f, 0.2f, 0f, 0.95f, 2.4f, 5, color)
                b.addBox(0f, 2.8f, 0f, 0.38f, 0.38f, 0.38f, ColorRgb(1f, 0.96f, 0.75f))
            }
            LandmarkType.Boulder, LandmarkType.CustomGlb -> {
                b.addCone(0f, 0f, 0f, 2.8f, 3.4f, 5, color)
                b.addCone(1.8f, 0f, 1.1f, 1.9f, 2.3f, 5, shade)
            }
        }
        return b.build()
    }
}
