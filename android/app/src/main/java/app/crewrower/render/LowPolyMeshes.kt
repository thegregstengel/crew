package app.crewrower.render

import app.crewrower.waterway.ColorRgb
import app.crewrower.waterway.LandmarkType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Sculpted flat-shaded low-poly mesh generators matching the approved Regatta Cockpit
 * aesthetic: curved teardrop racing shell with tubular wing rigger, athletic sculpted
 * low-poly rower (head, cap, V-tapered jersey, deltoids, arms, seated legs), contoured
 * carbon sculling oars with spoon blades, multi-tiered alpine pines, organic faceted
 * clouds, jagged crystalline boulders, craggy waterfalls, and all Waterway landmarks.
 */
object LowPolyMeshes {

    /**
     * Sleek narrow low-poly racing shell matching the Regatta Cockpit concept art:
     * pointed white bow framing the rower's neck, crisp thick white gunwales, dark slate
     * cockpit, bold stern cyan V-chevron peeking cleanly below the bottom dock, and bold
     * silver open-triangle truss wing riggers with low-profile oarlock gates at (±0.88, 0.50, -0.22).
     */
    fun buildBoatHull(hullColor: ColorRgb, trimColor: ColorRgb, deckColor: ColorRgb): MeshData {
        val b = MeshBuilder(2560)
        // Stations from bow (-Z) to stern (+Z): [z, halfWidth, keelY, chineY, gunwaleY]
        val stations = arrayOf(
            floatArrayOf(-5.40f, 0.016f, 0.24f, 0.28f, 0.33f),
            floatArrayOf(-4.10f, 0.145f, 0.08f, 0.17f, 0.35f),
            floatArrayOf(-2.80f, 0.265f, -0.02f, 0.10f, 0.37f),
            floatArrayOf(-1.55f, 0.330f, -0.07f, 0.08f, 0.38f),
            floatArrayOf(-0.65f, 0.360f, -0.09f, 0.07f, 0.39f),
            floatArrayOf( 0.25f, 0.375f, -0.10f, 0.07f, 0.40f),
            floatArrayOf( 1.02f, 0.365f, -0.08f, 0.08f, 0.39f),
            floatArrayOf( 1.95f, 0.345f, -0.04f, 0.11f, 0.38f),
            floatArrayOf( 2.95f, 0.295f, 0.03f, 0.15f, 0.36f),
        )
        val hullShade = shade(hullColor, 0.86f)
        val gunwaleCol = ColorRgb(
            (hullColor.r * 1.03f).coerceAtMost(0.99f),
            (hullColor.g * 1.03f).coerceAtMost(0.99f),
            (hullColor.b * 1.02f).coerceAtMost(1.0f),
        )
        val cockpitFloor = ColorRgb(0.20f, 0.26f, 0.34f)
        val innerWall = shade(hullColor, 0.64f)
        val metalLight = ColorRgb(0.80f, 0.85f, 0.89f)
        val metalDark = ColorRgb(0.48f, 0.55f, 0.62f)
        val oarlockDark = ColorRgb(0.18f, 0.23f, 0.29f)
        val trackCol = ColorRgb(0.54f, 0.60f, 0.66f)
        val bowBall = ColorRgb(0.96f, 0.98f, 1.0f)

        for (i in 0 until stations.lastIndex) {
            val f = stations[i]     // forward (-Z)
            val a = stations[i + 1] // aft (+Z)
            val fz = f[0]; val fw = f[1]; val fk = f[2]; val fc = f[3]; val fg = f[4]
            val az = a[0]; val aw = a[1]; val ak = a[2]; val ac = a[3]; val ag = a[4]

            // Right lower & upper hull facets (outward +X)
            b.addQuad(
                0f, ak, az,
                aw * 0.78f, ac, az,
                fw * 0.78f, fc, fz,
                0f, fk, fz,
                hullShade,
            )
            b.addQuad(
                aw * 0.78f, ac, az,
                aw, ag, az,
                fw, fg, fz,
                fw * 0.78f, fc, fz,
                hullColor,
            )

            // Left lower & upper hull facets (outward -X)
            b.addQuad(
                -aw * 0.78f, ac, az,
                0f, ak, az,
                0f, fk, fz,
                -fw * 0.78f, fc, fz,
                hullShade,
            )
            b.addQuad(
                -aw, ag, az,
                -aw * 0.78f, ac, az,
                -fw * 0.78f, fc, fz,
                -fw, fg, fz,
                hullColor,
            )

            val isCockpit = i in 3..5 // open cockpit between z = -1.55 and z = +0.75
            if (!isCockpit) {
                val fCrown = fg + 0.030f * (fw / 0.375f)
                val aCrown = ag + 0.030f * (aw / 0.375f)
                b.addQuad(
                    -aw, ag, az,
                    0f, aCrown, az,
                    0f, fCrown, fz,
                    -fw, fg, fz,
                    deckColor,
                )
                b.addQuad(
                    0f, aCrown, az,
                    aw, ag, az,
                    fw, fg, fz,
                    0f, fCrown, fz,
                    deckColor,
                )
                // Crisp raised outer white gunwale rails along bow & stern decks
                b.addQuad(
                    -aw * 1.09f, ag - 0.01f, az,
                    -aw * 0.82f, ag + 0.022f, az,
                    -fw * 0.82f, fg + 0.022f, fz,
                    -fw * 1.09f, fg - 0.01f, fz,
                    gunwaleCol,
                )
                b.addQuad(
                    aw * 0.82f, ag + 0.022f, az,
                    aw * 1.09f, ag - 0.01f, az,
                    fw * 1.09f, fg - 0.01f, fz,
                    fw * 0.82f, fg + 0.022f, fz,
                    gunwaleCol,
                )
            } else {
                val iwF = fw * 0.72f
                val iwA = aw * 0.72f
                b.addQuad(
                    -iwA, 0.14f, az,
                    iwA, 0.14f, az,
                    iwF, 0.14f, fz,
                    -iwF, 0.14f, fz,
                    cockpitFloor,
                )
                b.addQuad(
                    iwA, 0.14f, az,
                    aw * 0.84f, ag, az,
                    fw * 0.84f, fg, fz,
                    iwF, 0.14f, fz,
                    innerWall,
                )
                b.addQuad(
                    -aw * 0.84f, ag, az,
                    -iwA, 0.14f, az,
                    -iwF, 0.14f, fz,
                    -fw * 0.84f, fg, fz,
                    innerWall,
                )
                // Prominent thick crisp white gunwales
                b.addQuad(
                    aw * 0.84f, ag, az,
                    aw * 1.09f, ag + 0.024f, az,
                    fw * 1.09f, fg + 0.024f, fz,
                    fw * 0.84f, fg, fz,
                    gunwaleCol,
                )
                b.addQuad(
                    -aw * 1.09f, ag + 0.024f, az,
                    -aw * 0.84f, ag, az,
                    -fw * 0.84f, fg, fz,
                    -fw * 1.09f, fg + 0.024f, fz,
                    gunwaleCol,
                )
            }
        }

        // Iconic bold cyan V-chevron on stern deck (CCW +Y upward normal, z = 1.08..1.72 -> right below real bottom dock!)
        b.addQuad(
            -0.27f, 0.415f, 1.08f,
            -0.11f, 0.408f, 1.72f,
             0.00f, 0.415f, 1.72f,
            -0.11f, 0.422f, 1.08f,
            trimColor,
        )
        b.addQuad(
            0.11f, 0.422f, 1.08f,
            0.00f, 0.415f, 1.72f,
            0.11f, 0.408f, 1.72f,
            0.27f, 0.415f, 1.08f,
            trimColor,
        )
        // Subtle bow tip cyan dart (CCW +Y upward normal)
        b.addTriangle(-0.09f, 0.375f, -4.15f, 0f, 0.352f, -5.15f, 0.09f, 0.375f, -4.15f, trimColor)

        // Aft cockpit bulkhead closing cleanly at z = 1.02 behind rower's seat
        b.addQuad(-0.30f, 0.14f, 1.02f, 0.30f, 0.14f, 1.02f, 0.32f, 0.39f, 1.02f, -0.32f, 0.39f, 1.02f, innerWall)

        // Bow visibility ball & cockpit tracks
        b.addFacetedEllipsoid(0f, 0.32f, -5.42f, 0.032f, 0.032f, 0.042f, 3, 5, bowBall, shade(bowBall, 0.85f))
        b.addTaperedTube(-0.12f, 0.15f, -0.55f, -0.12f, 0.15f, 0.68f, 0.013f, 0.013f, 5, trackCol)
        b.addTaperedTube( 0.12f, 0.15f, -0.55f,  0.12f, 0.15f, 0.68f, 0.013f, 0.013f, 5, trackCol)
        b.addBox(0f, 0.21f, -0.88f, 0.20f, 0.09f, 0.03f, oarlockDark)

        // Bold silver open-triangle truss wing riggers converging at oarlock pin (±0.88, 0.50, -0.22)
        for (side in listOf(-1f, 1f)) {
            val pinX = 0.88f * side
            val pinY = 0.50f
            val pinZ = -0.22f
            // Nearly-horizontal main swept upper wing bar cleanly below oar shaft
            b.addTaperedTube(0.35f * side, 0.42f, -0.34f, pinX, pinY - 0.036f, pinZ, 0.030f, 0.025f, 6, metalLight)
            // Bold swept aft brace from gunwale beside seated butt up to pin
            b.addTaperedTube(0.37f * side, 0.39f,  0.48f, pinX, pinY - 0.032f, pinZ, 0.029f, 0.024f, 6, metalLight)
            // Lower triangulation stay
            b.addTaperedTube(0.35f * side, 0.25f,  0.05f, pinX, pinY - 0.056f, pinZ, 0.020f, 0.017f, 6, metalDark)
            // Low-profile sculpted oarlock gate + cyan accent collar ring
            b.addTaperedTube(pinX, pinY - 0.055f, pinZ, pinX, pinY + 0.034f, pinZ, 0.030f, 0.028f, 6, oarlockDark)
            b.addTaperedTube(pinX - 0.018f * side, pinY + 0.004f, pinZ, pinX + 0.018f * side, pinY + 0.004f, pinZ, 0.037f, 0.037f, 6, trimColor)
        }
        return b.build()
    }

    /**
     * Compact seated dark-navy rowing shorts thighs, curved outer cyan racing stripes,
     * and tanned athletic knees & shins tucked cleanly inside the narrow white cockpit.
     */
    fun buildRowerLegs(jerseyColor: ColorRgb): MeshData {
        val b = MeshBuilder(1024)
        val shorts = ColorRgb(0.12f, 0.19f, 0.29f)
        val skin = ColorRgb(0.83f, 0.58f, 0.42f)
        val skinMid = ColorRgb(0.77f, 0.52f, 0.37f)
        val sideStripe = ColorRgb(
            (jerseyColor.r * 1.32f).coerceIn(0.12f, 0.95f),
            (jerseyColor.g * 1.32f).coerceIn(0.20f, 0.95f),
            (jerseyColor.b * 1.02f).coerceIn(0.20f, 0.98f),
        )
        val shortsCol = arrayOf(shorts)
        val stripeCol = arrayOf(sideStripe)
        val legCols = arrayOf(skin, skinMid)
        for (side in listOf(-1f, 1f)) {
            val thHip = floatArrayOf(0.126f * side, 0.042f, 0.02f)
            val thHem = floatArrayOf(0.166f * side, 0.144f, -0.21f)
            val thKnee = floatArrayOf(0.172f * side, 0.198f, -0.37f)
            val thShin = floatArrayOf(0.130f * side, 0.020f, -0.72f)
            b.addFacetedChain(arrayOf(thHip, thHem), floatArrayOf(0.090f, 0.074f), sides = 8, colors = shortsCol)
            b.addFacetedChain(
                arrayOf(
                    floatArrayOf(0.168f * side, 0.095f, 0.025f),
                    floatArrayOf(0.190f * side, 0.175f, -0.18f),
                ),
                floatArrayOf(0.023f, 0.019f),
                sides = 5,
                colors = stripeCol,
            )
            b.addFacetedChain(
                arrayOf(thHem, thKnee, thShin),
                floatArrayOf(0.070f, 0.059f, 0.042f),
                sides = 8,
                colors = legCols,
            )
        }
        return b.build()
    }

    /**
     * UV-mapped sculpted 16-sided faceted hero rower torso bound to `textures/rower_torso_uv.png`
     * (razor-sharp unstretched "CREW", compact dark-navy shoulder strap triangles, vivid turquoise
     * yoke & chevron wings, wide hexagonal ocean-teal center panel, cool slate-ice lower flank
     * wedges, and seamless tall athletic neck).
     */
    fun buildRowerTorsoTextured(): TexturedMeshData {
        val b = TexturedMeshBuilder(2560)
        val stations = arrayOf(
            floatArrayOf(0.000f, 0.194f, 0.145f,  0.024f),
            floatArrayOf(0.085f, 0.188f, 0.135f,  0.016f),
            floatArrayOf(0.155f, 0.150f, 0.110f,  0.008f),
            floatArrayOf(0.232f, 0.142f, 0.102f,  0.002f),
            floatArrayOf(0.340f, 0.176f, 0.114f, -0.003f),
            floatArrayOf(0.458f, 0.214f, 0.120f, -0.008f),
            floatArrayOf(0.556f, 0.218f, 0.112f, -0.010f),
            floatArrayOf(0.608f, 0.154f, 0.091f, -0.010f),
            floatArrayOf(0.642f, 0.086f, 0.071f, -0.011f),
            floatArrayOf(0.684f, 0.057f, 0.061f, -0.012f),
            floatArrayOf(0.745f, 0.057f, 0.061f, -0.013f),
        )
        val ringSides = 16
        val maxY = 0.745f
        // Map u in [0..1] such that u=0.5 is dead-center back (+Z, angle = PI/2), left flank is u=0.25, right flank is u=0.75!
        fun pt(lvl: Int, k: Int): FloatArray {
            val st = stations[lvl]
            val u = k.toFloat() / ringSides
            // angle = 3*PI/2 - u * 2*PI => at u=0.5, angle = PI/2 (+Z back); increasing u moves left (-X) -> right (+X)!
            val ang = (1.5 * PI - u * 2.0 * PI).toFloat()
            val ca = cos(ang); val sa = sin(ang)
            val spine = if (sa > 0.72f && st[0] in 0.18f..0.54f) 0.93f else 1.0f
            val px = ca * st[1]
            val py = st[0]
            val pz = st[3] + sa * st[2] * spine
            val v = 1f - (st[0] / maxY).coerceIn(0f, 1f)
            return floatArrayOf(px, py, pz, u, v)
        }
        for (lvl in 0 until stations.lastIndex) {
            for (k in 0 until ringSides) {
                val b0 = pt(lvl, k)
                val b1 = pt(lvl, k + 1)
                val t1 = pt(lvl + 1, k + 1)
                val t0 = pt(lvl + 1, k)
                // b0 -> b1 moves left (-X) -> right (+X) on +Z back; b0 -> t0 moves +Y => (+X)x(+Y) = +Z outward CCW!
                b.addFlatQuad(
                    b0[0], b0[1], b0[2], b0[3], b0[4],
                    b1[0], b1[1], b1[2], b1[3], b1[4],
                    t1[0], t1[1], t1[2], t1[3], t1[4],
                    t0[0], t0[1], t0[2], t0[3], t0[4],
                )
            }
        }
        // Close bottom of seated hips cleanly
        for (k in 0 until ringSides) {
            val p0 = pt(0, k)
            val p1 = pt(0, k + 1)
            b.addFlatTriangle(
                0f, 0f, 0.024f, 0.5f, 0.99f,
                p1[0], p1[1], p1[2], p1[3], p1[4],
                p0[0], p0[1], p0[2], p0[3], p0[4],
            )
        }
        return b.build()
    }

    /** Faceted athletic head, clean tapered nape hair, warm ears & sleek cap with slate crown, cyan temples & center arch cutout. */
    fun buildRowerHeadAndCap(capColor: ColorRgb): MeshData {
        val b = MeshBuilder(2048)
        val skin = ColorRgb(0.83f, 0.58f, 0.42f)
        val skinMid = ColorRgb(0.77f, 0.52f, 0.37f)
        val skinWarm = ColorRgb(0.71f, 0.47f, 0.33f)
        val hair = ColorRgb(0.19f, 0.12f, 0.08f)
        val capNavy = ColorRgb(
            (capColor.r + 0.05f).coerceAtMost(0.95f),
            (capColor.g + 0.09f).coerceAtMost(0.95f),
            (capColor.b + 0.115f).coerceAtMost(0.95f),
        )
        val capCrown = ColorRgb(
            (capColor.r + 0.15f).coerceAtMost(0.95f),
            (capColor.g + 0.18f).coerceAtMost(0.95f),
            (capColor.b + 0.185f).coerceAtMost(0.96f),
        )
        val capCyan = ColorRgb(0.14f, 0.57f, 0.69f)
        val capStrap = ColorRgb(
            (capColor.r + 0.07f).coerceAtMost(0.95f),
            (capColor.g + 0.13f).coerceAtMost(0.95f),
            (capColor.b + 0.175f).coerceAtMost(0.95f),
        )
        val hx = 0f; val hy = 0.768f; val hz = -0.013f
        // Full lower skull overlaps neck top cleanly (zero neck seam gap!)
        b.addFacetedEllipsoid(hx, hy, hz, 0.081f, 0.125f, 0.097f, 6, 12, skin, skinMid, phiMin = -0.68f)
        b.addFacetedEllipsoid(
            hx, hy + 0.002f, hz + 0.003f,
            0.082f, 0.120f, 0.098f,
            5, 12, hair, hair,
            phiMin = -0.38f, phiMax = 0.28f,
        )
        b.addFacetedEllipsoid(
            hx, hy + 0.020f, hz,
            0.088f, 0.122f, 0.104f,
            7, 12, capCrown, capNavy,
            phiMin = 0.04f, phiMax = (0.5 * PI).toFloat(),
            colorFn = { phi, theta ->
                val centerArch = sin(theta) > 0.80f && abs(cos(theta)) < 0.44f
                val onSide = abs(cos(theta)) > 0.72f && sin(theta) > -0.35f
                when {
                    centerArch && phi < 0.23f -> capStrap
                    centerArch && phi < 0.56f -> hair
                    onSide && phi < 0.36f -> capCyan
                    phi > 0.58f -> capCrown
                    else -> capNavy
                }
            },
        )
        b.addQuad(
            -0.076f, hy + 0.018f, hz - 0.094f,
             0.076f, hy + 0.018f, hz - 0.094f,
             0.054f, hy + 0.006f, hz - 0.178f,
            -0.054f, hy + 0.006f, hz - 0.178f,
            capNavy,
        )
        b.addQuad(
            -0.054f, hy + 0.006f, hz - 0.178f,
             0.054f, hy + 0.006f, hz - 0.178f,
             0.076f, hy + 0.018f, hz - 0.094f,
            -0.076f, hy + 0.018f, hz - 0.094f,
            capStrap,
        )
        for (side in listOf(-1f, 1f)) {
            b.addFacetedEllipsoid(0.080f * side, 0.746f, -0.007f, 0.014f, 0.025f, 0.016f, 4, 6, skinMid, skinWarm)
        }
        return b.build()
    }

    /**
     * Exact Regatta Cockpit hero faceted low-poly athletic rower:
     * - Crisp 12-sided faceted anatomical torso (seated dark-navy hips -> trim V-waist ->
     *   broad athletic shoulders -> sculpted trapezius -> sturdy athletic neck)
     * - Exact concept-art faceted racerback singlet (bright turquoise yoke & curved outer flanks,
     *   tall ocean-teal center-back arch, flush dark-navy shoulder strap corners, clean skin
     *   neckline scoop, and tight bold white "CREW" wordmark)
     * - Sculpted faceted deltoid shoulder caps seamlessly joining the 2-bone faceted IK arms
     * - Faceted taller athletic head, subtle ears, dark brown hair nape, and fuller two-tone
     *   baseball cap with iconic rear arch cutout, adjuster strap & curved front visor
     */
    fun buildRowerUpperBody(jerseyColor: ColorRgb, capColor: ColorRgb): MeshData {
        val b = MeshBuilder(4096)
        val skin = ColorRgb(0.87f, 0.65f, 0.49f)
        val skinWarm = ColorRgb(0.79f, 0.57f, 0.42f)
        val skinShadow = ColorRgb(0.69f, 0.48f, 0.34f)
        val shorts = ColorRgb(0.13f, 0.20f, 0.31f)
        val singletDark = ColorRgb(
            (jerseyColor.r * 0.65f + 0.04f).coerceAtMost(0.95f),
            (jerseyColor.g * 0.56f + 0.01f).coerceAtMost(0.95f),
            (jerseyColor.b * 0.56f + 0.01f).coerceAtMost(0.95f),
        )
        val singletTeal = ColorRgb(
            (jerseyColor.r * 0.88f + 0.02f).coerceAtMost(0.95f),
            (jerseyColor.g * 0.87f).coerceAtMost(0.95f),
            (jerseyColor.b * 0.82f).coerceAtMost(0.95f),
        )
        val singletCyan = ColorRgb(
            (jerseyColor.r * 1.45f + 0.08f).coerceAtMost(0.96f),
            (jerseyColor.g * 1.45f + 0.08f).coerceAtMost(0.97f),
            (jerseyColor.b * 1.18f + 0.06f).coerceAtMost(1.0f),
        )
        val white = ColorRgb(0.97f, 0.99f, 1.0f)
        val hair = ColorRgb(0.21f, 0.13f, 0.09f)
        val capNavy = ColorRgb(
            (capColor.r + 0.08f).coerceAtMost(0.95f),
            (capColor.g + 0.14f).coerceAtMost(0.95f),
            (capColor.b + 0.18f).coerceAtMost(0.95f),
        )
        val capCrown = ColorRgb(
            (capColor.r + 0.24f).coerceAtMost(0.96f),
            (capColor.g + 0.36f).coerceAtMost(0.97f),
            (capColor.b + 0.40f).coerceAtMost(1.0f),
        )
        val capStrap = shade(capColor, 0.85f)

        // [y, halfWidthX, halfDepthZ, centerZ]
        val stations = arrayOf(
            floatArrayOf(0.000f, 0.198f, 0.144f,  0.028f), // 0: seated glutes/hips
            floatArrayOf(0.115f, 0.175f, 0.124f,  0.014f), // 1: shorts waistband
            floatArrayOf(0.210f, 0.155f, 0.110f,  0.003f), // 2: trim athletic waist
            floatArrayOf(0.320f, 0.188f, 0.120f, -0.002f), // 3: sculpted lats
            floatArrayOf(0.430f, 0.228f, 0.126f, -0.008f), // 4: broad upper back
            floatArrayOf(0.510f, 0.242f, 0.120f, -0.010f), // 5: broad athletic shoulders
            floatArrayOf(0.570f, 0.172f, 0.095f, -0.010f), // 6: muscular trapezius slope
            floatArrayOf(0.610f, 0.100f, 0.078f, -0.012f), // 7: upper traps -> neck base
            floatArrayOf(0.648f, 0.072f, 0.068f, -0.013f), // 8: sturdy athletic neck
            floatArrayOf(0.688f, 0.066f, 0.065f, -0.014f), // 9: upper neck under skull
        )

        fun surfPt(lvlY: Float, rx: Float, rz: Float, cz: Float, angle: Float, pad: Float = 0f): FloatArray {
            val ca = cos(angle)
            val sa = sin(angle)
            val spine = if (sa > 0.72f && lvlY in 0.20f..0.52f) 0.93f else 1.0f
            return floatArrayOf(ca * (rx + pad), lvlY, cz + sa * (rz + pad) * spine)
        }

        fun evalBody(yVal: Float): FloatArray {
            for (i in 0 until stations.lastIndex) {
                val s0 = stations[i]
                val s1 = stations[i + 1]
                if (yVal <= s1[0] || i == stations.lastIndex - 1) {
                    val t = ((yVal - s0[0]) / (s1[0] - s0[0]).coerceAtLeast(1e-5f)).coerceIn(0f, 1f)
                    return floatArrayOf(
                        s0[1] + (s1[1] - s0[1]) * t,
                        s0[2] + (s1[2] - s0[2]) * t,
                        s0[3] + (s1[3] - s0[3]) * t,
                    )
                }
            }
            return floatArrayOf(0.16f, 0.10f, 0f)
        }

        // Crisp 12-sided faceted low-poly torso rings!
        val ringSides = 12
        val rings = Array(stations.size) { lvl ->
            val st = stations[lvl]
            Array(ringSides) { k ->
                val a = (2.0 * PI * k / ringSides).toFloat()
                surfPt(st[0], st[1], st[2], st[3], a)
            }
        }
        for (lvl in 0 until rings.lastIndex) {
            val col = when {
                lvl == 0 -> shorts
                lvl >= 7 -> skinWarm
                else -> skin
            }
            b.addLoftRings(rings[lvl + 1], rings[lvl], col)
        }
        // Close bottom of seated hips solidly
        for (k in 0 until ringSides) {
            val j = (k + 1) % ringSides
            b.addTriangle(
                0f, 0f, 0.028f,
                rings[0][k][0], rings[0][k][1], rings[0][k][2],
                rings[0][j][0], rings[0][j][1], rings[0][j][2],
                shorts,
            )
        }

        // Faceted low-poly curved racerback singlet panels (exact regatta-cockpit.jpg design!)
        fun addFacetedPatch(rows: Array<FloatArray>, pad: Float, col: ColorRgb, colsN: Int = 8) {
            val grid = Array(rows.size) { r ->
                val y = rows[r][0]
                val u0 = rows[r][1]
                val u1 = rows[r][2]
                val ev = evalBody(y)
                Array(colsN + 1) { j ->
                    val u = u0 + (u1 - u0) * (j.toFloat() / colsN)
                    val ang = (0.5 * PI).toFloat() - u * 1.44f
                    surfPt(y, ev[0], ev[1], ev[2], ang, pad)
                }
            }
            for (r in 0 until grid.lastIndex) {
                for (j in 0 until colsN) {
                    val b0 = grid[r][j]
                    val b1 = grid[r][j + 1]
                    val t1 = grid[r + 1][j + 1]
                    val t0 = grid[r + 1][j]
                    b.addQuad(
                        b0[0], b0[1], b0[2],
                        b1[0], b1[1], b1[2],
                        t1[0], t1[1], t1[2],
                        t0[0], t0[1], t0[2],
                        col,
                    )
                }
            }
        }

        // 1) Full bright turquoise racerback outer field (upper yoke + curved bright cyan side flanks!)
        addFacetedPatch(
            arrayOf(
                floatArrayOf(0.115f, -0.96f, 0.96f),
                floatArrayOf(0.210f, -0.94f, 0.94f),
                floatArrayOf(0.320f, -0.84f, 0.84f),
                floatArrayOf(0.430f, -0.70f, 0.70f),
                floatArrayOf(0.510f, -0.62f, 0.62f),
                floatArrayOf(0.570f, -0.48f, 0.48f),
            ),
            pad = 0.006f,
            col = singletCyan,
        )

        // 2) Tall ocean-teal center-back dome/arch rising cleanly underneath "CREW"
        addFacetedPatch(
            arrayOf(
                floatArrayOf(0.115f, -0.72f, 0.72f),
                floatArrayOf(0.210f, -0.68f, 0.68f),
                floatArrayOf(0.315f, -0.58f, 0.58f),
                floatArrayOf(0.395f, -0.40f, 0.40f),
                floatArrayOf(0.435f, -0.15f, 0.15f),
            ),
            pad = 0.009f,
            col = singletTeal,
        )

        // 3) Flush dark-navy shoulder strap wedges hugging outer upper corners
        for (side in listOf(-1f, 1f)) {
            val rows = if (side > 0f) {
                arrayOf(
                    floatArrayOf(0.490f, 0.54f, 0.64f),
                    floatArrayOf(0.530f, 0.36f, 0.58f),
                    floatArrayOf(0.570f, 0.24f, 0.48f),
                )
            } else {
                arrayOf(
                    floatArrayOf(0.490f, -0.64f, -0.54f),
                    floatArrayOf(0.530f, -0.58f, -0.36f),
                    floatArrayOf(0.570f, -0.48f, -0.24f),
                )
            }
            addFacetedPatch(rows, pad = 0.0105f, col = singletDark, colsN = 4)
        }

        // Clean curved skin scoop between shoulder straps at back of neck/traps
        addFacetedPatch(
            arrayOf(
                floatArrayOf(0.544f, -0.18f, 0.18f),
                floatArrayOf(0.574f, -0.26f, 0.26f),
            ),
            pad = 0.0115f,
            col = skin,
            colsN = 6,
        )

        // 4) Tight bold crisp white "CREW" wordmark centered right on the turquoise yoke
        addCrewBackWordmark(b, z = 0.138f, yCenter = 0.484f, color = white)

        // 5) Faceted taller adult athletic head, dark brown hair nape, subtle ears & fuller two-tone cap
        // (Seamless 6-station faceted shoulders/deltoids/arms are rendered dynamically via addFacetedChain!)
        val hx = 0f; val hy = 0.748f; val hz = -0.014f
        b.addFacetedEllipsoid(hx, hy, hz, 0.092f, 0.120f, 0.104f, 6, 10, skin, skinWarm)
        b.addFacetedEllipsoid(
            hx, hy + 0.002f, hz + 0.005f,
            0.094f, 0.116f, 0.105f,
            4, 10, hair, hair,
            phiMin = -0.38f, phiMax = 0.26f,
        )
        b.addFacetedEllipsoid(
            hx, hy + 0.016f, hz,
            0.101f, 0.118f, 0.112f,
            6, 10, capCrown, capNavy,
            phiMin = 0.06f, phiMax = (0.5 * PI).toFloat(),
            colorFn = { phi, theta ->
                val inBack = sin(theta) > 0.78f
                when {
                    inBack && phi < 0.24f -> capStrap
                    inBack && phi < 0.56f -> hair
                    phi > 0.48f -> capCrown
                    else -> capNavy
                }
            },
        )
        // Curved front visor peeking subtly ahead of cap
        b.addQuad(
            -0.084f, hy + 0.018f, hz - 0.098f,
             0.084f, hy + 0.018f, hz - 0.098f,
             0.060f, hy + 0.005f, hz - 0.186f,
            -0.060f, hy + 0.005f, hz - 0.186f,
            capNavy,
        )
        b.addQuad(
            -0.060f, hy + 0.005f, hz - 0.186f,
             0.060f, hy + 0.005f, hz - 0.186f,
             0.084f, hy + 0.018f, hz - 0.098f,
            -0.084f, hy + 0.018f, hz - 0.098f,
            capStrap,
        )
        for (side in listOf(-1f, 1f)) {
            b.addFacetedEllipsoid(0.091f * side, 0.732f, -0.010f, 0.015f, 0.026f, 0.018f, 3, 6, skinWarm, skinShadow)
        }
        return b.build()
    }

    /** Crisp tight bold vector block lettering "CREW" flush on the rower's upper back yoke (+Z outward). */
    private fun addCrewBackWordmark(b: MeshBuilder, z: Float, yCenter: Float, color: ColorRgb) {
        val h = 0.044f
        val y0 = yCenter - h * 0.5f
        val y1 = yCenter + h * 0.5f
        val ym = yCenter
        val t = 0.0084f
        fun bar(x0: Float, ya: Float, x1: Float, yb: Float) {
            b.addQuad(x0, ya, z, x1, ya, z, x1, yb, z, x0, yb, z, color)
        }
        fun diag(xb0: Float, xb1: Float, yb: Float, xt0: Float, xt1: Float, yt: Float) {
            b.addQuad(xb0, yb, z, xb1, yb, z, xt1, yt, z, xt0, yt, z, color)
        }
        // C (-0.094..-0.059)
        bar(-0.094f, y0, -0.094f + t, y1)
        bar(-0.094f, y1 - t, -0.059f, y1)
        bar(-0.094f, y0, -0.059f, y0 + t)
        // R (-0.046..-0.012)
        bar(-0.046f, y0, -0.046f + t, y1)
        bar(-0.046f, y1 - t, -0.013f, y1)
        bar(-0.046f, ym - t * 0.4f, -0.013f, ym + t * 0.5f)
        bar(-0.021f, ym, -0.012f, y1)
        diag(-0.020f, -0.010f, y0, -0.032f, -0.022f, ym)
        // E (0.003..0.038)
        bar(0.003f, y0, 0.003f + t, y1)
        bar(0.003f, y1 - t, 0.038f, y1)
        bar(0.003f, ym - t * 0.4f, 0.033f, ym + t * 0.4f)
        bar(0.003f, y0, 0.038f, y0 + t)
        // W (0.048..0.096)
        diag(0.056f, 0.065f, y0, 0.048f, 0.057f, y1)
        diag(0.057f, 0.066f, y0, 0.068f, 0.075f, ym + 0.004f)
        diag(0.078f, 0.087f, y0, 0.069f, 0.076f, ym + 0.004f)
        diag(0.079f, 0.088f, y0, 0.087f, 0.096f, y1)
    }

    /** Unit-length (+Z from 0..1) crisp 7-sided faceted low-poly muscular arm/forearm segment. */
    fun buildArmSegment(rStart: Float = 0.080f, rEnd: Float = 0.062f, withHandCap: Boolean = false): MeshData {
        val b = MeshBuilder(384)
        val skin = ColorRgb(0.87f, 0.65f, 0.49f)
        val skinWarm = ColorRgb(0.79f, 0.57f, 0.42f)
        val col = if (withHandCap) skinWarm else skin
        b.addTaperedTube(0f, 0f, 0f, 0f, 0f, 1f, rStart, rEnd, 7, col, capEnds = true)
        if (withHandCap) {
            b.addFacetedEllipsoid(0f, 0f, 1.0f, rEnd * 1.08f, rEnd * 1.02f, rEnd * 1.9f, 3, 7, skinWarm, skinWarm)
        } else {
            b.addFacetedEllipsoid(0f, 0f, 1.0f, rEnd * 1.02f, rEnd * 1.00f, rEnd * 1.7f, 3, 7, skin, skinWarm)
        }
        return b.build()
    }

    /** Unit-length (+Z from 0..1) inboard oar handle & loom (kept for backward API compatibility). */
    fun buildOarInboard(): MeshData {
        val b = MeshBuilder(192)
        val gripColor = ColorRgb(0.24f, 0.29f, 0.35f)
        val shaftColor = ColorRgb(0.16f, 0.20f, 0.25f)
        b.addTaperedTube(0f, 0f, 0.0f, 0f, 0f, 0.28f, 0.025f, 0.023f, 6, gripColor)
        b.addTaperedTube(0f, 0f, 0.28f, 0f, 0f, 1.0f, 0.022f, 0.025f, 6, shaftColor)
        return b.build()
    }

    /**
     * Complete 100% collinear sculling oar pivoted at the oarlock (0,0,0), running straight along
     * the downward-angled rowing axis `dir = normalize(sideSign, -0.25, 0)` from the inboard
     * rubber grip (`-0.52m`) through the bright lime-chartreuse racing sleeve (`-0.06..+0.17m`)
     * out to the gleaming sunlit white-teal-white faceted Big-Blade spoon (`+0.66..+1.11m`).
     */
    fun buildOarOutboard(bladeColor: ColorRgb, sideSign: Float): MeshData {
        val b = MeshBuilder(640)
        val gripColor = ColorRgb(0.24f, 0.29f, 0.35f)
        val shaftColor = ColorRgb(0.16f, 0.20f, 0.25f)
        val collarColor = ColorRgb(0.74f, 0.86f, 0.26f)
        val bladeWhite = ColorRgb(0.95f, 0.97f, 0.99f)

        val dLen = kotlin.math.sqrt(1f + 0.28f * 0.28f)
        val dx = sideSign / dLen
        val dy = -0.28f / dLen

        fun pt(t: Float): FloatArray = floatArrayOf(dx * t, dy * t, 0f)

        val pHand = pt(-0.52f)
        val pGripEnd = pt(-0.37f)
        val pCollarIn = pt(-0.06f)
        val pCollarOut = pt(0.17f)
        val pBlade0 = pt(0.72f)
        val pBlade1 = pt(0.90f)
        val pBlade2 = pt(1.03f)
        val pBladeTip = pt(1.19f)

        b.addTaperedTube(pHand[0], pHand[1], 0f, pGripEnd[0], pGripEnd[1], 0f, 0.025f, 0.023f, 6, gripColor)
        b.addTaperedTube(pGripEnd[0], pGripEnd[1], 0f, pCollarIn[0], pCollarIn[1], 0f, 0.022f, 0.025f, 6, shaftColor)
        b.addTaperedTube(pCollarIn[0], pCollarIn[1], 0f, pCollarOut[0], pCollarOut[1], 0f, 0.035f, 0.032f, 6, collarColor)
        b.addTaperedTube(pCollarOut[0], pCollarOut[1], 0f, pBlade0[0], pBlade0[1], 0f, 0.023f, 0.017f, 6, shaftColor)

        // Wide gleaming sunlit faceted Big-Blade spoon (white inner + vivid bladeColor band + white tip, two-sided)
        val uy = 0.46f
        val uz = -0.89f
        fun addPanel(a: FloatArray, ha: Float, c: FloatArray, hc: Float, col: ColorRgb) {
            val aTopX = a[0]; val aTopY = a[1] + uy * ha; val aTopZ = uz * ha
            val aBotX = a[0]; val aBotY = a[1] - uy * ha; val aBotZ = -uz * ha
            val cTopX = c[0]; val cTopY = c[1] + uy * hc; val cTopZ = uz * hc
            val cBotX = c[0]; val cBotY = c[1] - uy * hc; val cBotZ = -uz * hc
            val back = shade(col, 0.88f)
            if (sideSign > 0f) {
                b.addQuad(aBotX, aBotY, aBotZ, cBotX, cBotY, cBotZ, cTopX, cTopY, cTopZ, aTopX, aTopY, aTopZ, col)
                b.addQuad(cBotX, cBotY, cBotZ, aBotX, aBotY, aBotZ, aTopX, aTopY, aTopZ, cTopX, cTopY, cTopZ, back)
            } else {
                b.addQuad(cBotX, cBotY, cBotZ, aBotX, aBotY, aBotZ, aTopX, aTopY, aTopZ, cTopX, cTopY, cTopZ, col)
                b.addQuad(aBotX, aBotY, aBotZ, cBotX, cBotY, cBotZ, cTopX, cTopY, cTopZ, aTopX, aTopY, aTopZ, back)
            }
        }
        addPanel(pBlade0, 0.028f, pBlade1, 0.098f, bladeWhite)
        addPanel(pBlade1, 0.098f, pBlade2, 0.108f, bladeColor)
        addPanel(pBlade2, 0.108f, pBladeTip, 0.094f, bladeWhite)
        return b.build()
    }

    /**
     * Sculpted carbon sculling oar pivoted at the oarlock (0,0,0), extending along +X
     * (mirror with sideSign = -1 for port/left oar). Includes contoured rubber grip,
     * signature chartreuse/lime collar sleeve, tapered carbon shaft, and curved spoon blade!
     */
    fun buildOar(bladeColor: ColorRgb, sideSign: Float): MeshData {
        val b = MeshBuilder(512)
        val shaftColor = ColorRgb(0.14f, 0.17f, 0.22f)
        val gripColor = ColorRgb(0.26f, 0.30f, 0.36f)
        val collarColor = ColorRgb(0.76f, 0.88f, 0.28f) // crisp racing oar sleeve accent
        val bladeBase = ColorRgb(0.94f, 0.97f, 1.0f)

        // Inboard grip + loom reaching cleanly toward rower's hands
        b.addTaperedTube(-0.62f * sideSign, 0.04f, 0f, -0.44f * sideSign, 0.03f, 0f, 0.024f, 0.022f, 6, gripColor)
        b.addTaperedTube(-0.44f * sideSign, 0.03f, 0f,  0.00f,            0.00f, 0f, 0.021f, 0.024f, 6, shaftColor)
        // Bright oarlock sleeve/collar right outboard of the pin
        b.addTaperedTube( 0.00f,            0.00f, 0f,  0.22f * sideSign, -0.02f, 0f, 0.030f, 0.028f, 6, collarColor)
        // Long tapered carbon outboard shaft angled smoothly down to the water
        b.addTaperedTube( 0.22f * sideSign, -0.02f, 0f, 1.88f * sideSign, -0.26f, 0f, 0.023f, 0.016f, 6, shaftColor)

        // Wide contoured Big-Blade spoon (white inner + vivid teal/cyan tip band)
        val x0 = 1.84f * sideSign; val y0 = -0.255f
        val x1 = 2.18f * sideSign; val y1 = -0.305f
        val x2 = 2.50f * sideSign; val y2 = -0.345f
        val hMid = 0.115f
        val hTip = 0.125f
        val th = 0.012f

        // Two-sided faceted blade panels (white inner half, colored outer tip)
        if (sideSign > 0f) {
            b.addQuad(x0, y0 - 0.03f, th, x1, y1 - hMid, th, x1, y1 + hMid * 0.7f, th, x0, y0 + 0.03f, th, bladeBase)
            b.addQuad(x1, y1 - hMid, th, x2, y2 - hTip, th, x2, y2 + hTip * 0.6f, th, x1, y1 + hMid * 0.7f, th, bladeColor)
            b.addQuad(x1, y1 - hMid, -th, x0, y0 - 0.03f, -th, x0, y0 + 0.03f, -th, x1, y1 + hMid * 0.7f, -th, shade(bladeBase, 0.88f))
            b.addQuad(x2, y2 - hTip, -th, x1, y1 - hMid, -th, x1, y1 + hMid * 0.7f, -th, x2, y2 + hTip * 0.6f, -th, shade(bladeColor, 0.88f))
        } else {
            b.addQuad(x1, y1 - hMid, th, x0, y0 - 0.03f, th, x0, y0 + 0.03f, th, x1, y1 + hMid * 0.7f, th, bladeBase)
            b.addQuad(x2, y2 - hTip, th, x1, y1 - hMid, th, x1, y1 + hMid * 0.7f, th, x2, y2 + hTip * 0.6f, th, bladeColor)
            b.addQuad(x0, y0 - 0.03f, -th, x1, y1 - hMid, -th, x1, y1 + hMid * 0.7f, -th, x0, y0 + 0.03f, -th, shade(bladeBase, 0.88f))
            b.addQuad(x1, y1 - hMid, -th, x2, y2 - hTip, -th, x2, y2 + hTip * 0.6f, -th, x1, y1 + hMid * 0.7f, -th, shade(bladeColor, 0.88f))
        }
        return b.build()
    }

    /** Complete ghost shell hull + seated rower silhouette (oars animated separately!). */
    fun buildGhostBoatBody(tint: ColorRgb): MeshData {
        val b = MeshBuilder(1024)
        b.appendTransformed(buildBoatHull(tint, tint, tint), 0f, 0f, 0f)
        b.appendTransformed(buildRowerLegs(tint), 0f, 0.16f, 0.12f)
        b.appendTransformed(buildRowerUpperBody(tint, tint), 0f, 0.24f, 0.12f)
        return b.build()
    }

    /** Fluffy organic faceted low-poly cloud cluster (ellipsoid puffs, zero Minecraft slabs!). */
    fun buildCloudCluster(tint: ColorRgb = ColorRgb(0.97f, 0.99f, 1.0f)): MeshData {
        val b = MeshBuilder(1024)
        val under = ColorRgb(tint.r * 0.84f, tint.g * 0.88f, (tint.b * 0.94f).coerceAtMost(1f))
        b.addFacetedEllipsoid( 0.0f,  0.4f,  0.0f, 6.2f, 2.5f, 3.6f, 3, 7, tint, under, jitter = 0.08f, seed = 1.1f)
        b.addFacetedEllipsoid(-4.8f, -0.4f,  0.6f, 4.4f, 1.9f, 2.9f, 3, 6, tint, under, jitter = 0.08f, seed = 2.3f)
        b.addFacetedEllipsoid( 4.9f, -0.3f, -0.4f, 4.6f, 2.0f, 3.0f, 3, 6, tint, under, jitter = 0.08f, seed = 3.7f)
        b.addFacetedEllipsoid( 1.4f,  1.8f, -0.3f, 3.6f, 1.8f, 2.5f, 3, 6, tint, under, jitter = 0.06f, seed = 4.5f)
        b.addFacetedEllipsoid(-2.1f,  1.3f,  0.5f, 3.1f, 1.6f, 2.2f, 3, 6, tint, under, jitter = 0.06f, seed = 5.9f)
        return b.build()
    }

    /** Single stylized bird wing extending along +X (mirror with sideSign = -1 for left). */
    fun buildBirdWing(sideSign: Float, color: ColorRgb = ColorRgb(0.16f, 0.21f, 0.28f)): MeshData {
        val b = MeshBuilder(64)
        b.addTriangle(0f, 0f, -0.32f, 0f, 0f, 0.26f, 0.72f * sideSign, 0.12f, -0.02f, color)
        b.addTriangle(0.72f * sideSign, 0.12f, -0.02f, 0f, 0f, 0.26f, 1.35f * sideSign, 0.02f, 0.14f, color)
        b.addTriangle(0f, 0f, 0.26f, 0f, 0f, -0.32f, 0.72f * sideSign, 0.12f, -0.02f, color)
        b.addTriangle(0f, 0f, 0.26f, 0.72f * sideSign, 0.12f, -0.02f, 1.35f * sideSign, 0.02f, 0.14f, color)
        return b.build()
    }

    /**
     * Sweeping distant snow-capped alpine mountain range that closes off the fjord horizon
     * in misty glacial silhouettes (rendered far ahead of the player so the valley never
     * ends in an empty flat horizon).
     */
    fun buildDistantAlpineVista(rockColor: ColorRgb, snowColor: ColorRgb): MeshData {
        val b = MeshBuilder(1024)
        val rockDark = shade(rockColor, 0.78f)
        val iceShadow = ColorRgb(
            (snowColor.r * 0.84f).coerceIn(0f, 1f),
            (snowColor.g * 0.90f).coerceIn(0f, 1f),
            (snowColor.b * 0.98f).coerceIn(0f, 1f),
        )
        // [x, zOffset, baseRadius, height, snowStartFrac, seed]
        val peaks = arrayOf(
            floatArrayOf(-135f, -20f, 78f, 92f, 0.42f, 1.1f),
            floatArrayOf( -72f, -35f, 64f, 74f, 0.45f, 2.3f),
            floatArrayOf( -22f, -55f, 52f, 54f, 0.48f, 3.7f),
            floatArrayOf(  26f, -60f, 56f, 60f, 0.46f, 4.9f),
            floatArrayOf(  84f, -32f, 68f, 82f, 0.42f, 6.2f),
            floatArrayOf( 148f, -18f, 82f, 98f, 0.40f, 7.5f),
        )
        for (p in peaks) {
            val px = p[0]; val pz = p[1]; val r = p[2]; val h = p[3]; val sf = p[4]; val sd = p[5]
            b.addIrregularCone(px, -4f, pz, r, h, 7, sd, rockColor, rockDark)
            b.addIrregularCone(px, h * sf - 2f, pz, r * (1f - sf) * 1.06f, h * (1f - sf) + 3f, 7, sd + 1.4f, snowColor, iceShadow)
        }
        return b.build()
    }

    /** Stepped craggy dark-taupe & slate fjord cliff amphitheater with perched dark alpine pines. */
    fun buildWaterfallCliff(): MeshData {
        val b = MeshBuilder(1536)
        val cliffWarm = ColorRgb(0.48f, 0.40f, 0.34f)
        val cliffMid = ColorRgb(0.39f, 0.35f, 0.32f)
        val cliffDark = ColorRgb(0.25f, 0.24f, 0.26f)
        val moss = ColorRgb(0.28f, 0.40f, 0.22f)
        val pine = buildPineTree(0.78f, tintOffset = -0.02f, seed = 2.1f)

        // Dramatic stepped craggy granite cliff wall flanking BOTH twin falls cascades!
        b.addFacetedEllipsoid(-8.6f, 7.6f, -4.6f, 7.6f, 10.6f, 6.8f, 4, 6, cliffWarm, cliffDark, jitter = 0.20f, seed = 1.4f)
        b.addFacetedEllipsoid( 8.8f, 7.2f, -4.2f, 7.4f, 10.0f, 6.6f, 4, 6, cliffMid, cliffDark, jitter = 0.20f, seed = 2.8f)
        b.addFacetedEllipsoid( 0.2f, 9.8f, -6.2f, 11.4f, 11.8f, 6.8f, 4, 7, cliffWarm, cliffDark, jitter = 0.17f, seed = 4.1f)
        // Central rock pillar splitting Twin Falls into two distinct gleaming plunges!
        b.addFacetedEllipsoid(-0.1f, 6.2f, -0.8f, 2.3f, 8.2f, 3.2f, 4, 6, cliffMid, cliffDark, jitter = 0.20f, seed = 8.4f)
        // Mossy cliff crest ledges + perched dark alpine pines right above the falls
        b.addFacetedEllipsoid(-8.6f, 15.0f, -6.4f, 6.4f, 3.0f, 5.2f, 3, 6, moss, cliffMid, jitter = 0.14f, seed = 5.1f)
        b.addFacetedEllipsoid( 8.8f, 14.2f, -6.0f, 6.2f, 2.8f, 5.0f, 3, 6, moss, cliffMid, jitter = 0.14f, seed = 5.9f)
        b.appendTransformed(pine, -9.4f, 15.8f, -5.4f, 0.95f, 0.4f)
        b.appendTransformed(pine, -6.2f, 16.4f, -6.0f, 1.18f, 1.8f)
        b.appendTransformed(pine, -0.2f, 13.8f, -1.6f, 0.85f, 2.5f)
        b.appendTransformed(pine,  6.8f, 15.6f, -5.2f, 1.08f, 3.1f)
        b.appendTransformed(pine,  9.8f, 14.8f, -4.8f, 0.90f, 4.7f)
        // Dark craggy shoreline boulders framing the turquoise splash pool
        b.addFacetedEllipsoid(-6.8f, 1.1f, 1.6f, 3.6f, 2.2f, 2.8f, 3, 5, cliffMid, cliffDark, jitter = 0.24f, seed = 6.2f)
        b.addFacetedEllipsoid( 6.8f, 0.9f, 1.8f, 3.4f, 2.0f, 2.6f, 3, 5, cliffWarm, cliffDark, jitter = 0.24f, seed = 7.1f)
        return b.build()
    }

    /** Curved UV-mapped silky twin waterfall curtains bound to `textures/waterfall_cascade.png` (alpha-blended!). */
    fun buildTexturedWaterfallCascade(): TexturedMeshData {
        val b = TexturedMeshBuilder(1024)
        fun addCurvedCurtain(cx: Float, halfW: Float, topY: Float, zTop: Float, zBottom: Float) {
            val segs = 8
            for (s in 0 until segs) {
                val t0 = s.toFloat() / segs
                val t1 = (s + 1).toFloat() / segs
                val y0 = topY * (1f - t0)
                val y1 = topY * (1f - t1)
                // Graceful parabolic plunge curve over the rock lip
                val z0 = zTop + (zBottom - zTop) * (t0 * t0 * 0.45f + t0 * 0.55f)
                val z1 = zTop + (zBottom - zTop) * (t1 * t1 * 0.45f + t1 * 0.55f)
                val w0 = halfW * (0.72f + t0 * 0.65f)
                val w1 = halfW * (0.72f + t1 * 0.65f)
                val v0 = t0
                val v1 = t1
                // Outward (+Z) CCW quad
                b.addFlatQuad(
                    cx - w1, y1, z1, 0f, v1,
                    cx + w1, y1, z1, 1f, v1,
                    cx + w0, y0, z0, 1f, v0,
                    cx - w0, y0, z0, 0f, v0,
                )
            }
        }
        // Iconic wide silky twin plunges flanking the central dark granite rock pillar
        addCurvedCurtain(-3.8f, 2.35f, 17.6f, 0.2f, 3.0f)
        addCurvedCurtain( 3.8f, 2.75f, 19.2f, 0.4f, 3.4f)
        // Secondary thinner silky veil beside the main fall
        addCurvedCurtain( 1.5f, 1.15f, 15.0f, 0.5f, 2.8f)
        return b.build()
    }

    /** Soft layered billowing mist spray cards at the Twin Falls splash pool (`textures/waterfall_mist.png`). */
    fun buildWaterfallMistPlumes(): TexturedMeshData {
        val b = TexturedMeshBuilder(512)
        val puffs = arrayOf(
            // [cx, cy, cz, halfW, halfH]
            floatArrayOf(-4.2f, 2.0f, 3.3f, 4.8f, 2.8f),
            floatArrayOf(-1.6f, 1.4f, 3.7f, 4.2f, 2.2f),
            floatArrayOf( 2.2f, 1.8f, 3.8f, 5.0f, 2.6f),
            floatArrayOf( 4.6f, 2.3f, 3.6f, 5.2f, 3.1f),
            floatArrayOf( 0.4f, 2.7f, 3.2f, 4.5f, 2.5f),
        )
        for (p in puffs) {
            val cx = p[0]; val cy = p[1]; val cz = p[2]; val hw = p[3]; val hh = p[4]
            b.addFlatQuad(
                cx - hw, cy - hh * 0.45f, cz, 0f, 1f,
                cx + hw, cy - hh * 0.45f, cz, 1f, 1f,
                cx + hw, cy + hh,         cz, 1f, 0f,
                cx - hw, cy + hh,         cz, 0f, 0f,
            )
        }
        return b.build()
    }

    /** Wide gleaming twin cascading waterfalls pouring over the fjord cliff into billowing mist. */
    fun buildWaterfallCascade(color: ColorRgb): MeshData {
        val b = MeshBuilder(1024)
        val bright = ColorRgb(
            (color.r * 1.15f).coerceAtMost(1f),
            (color.g * 1.15f).coerceAtMost(1f),
            (color.b * 1.15f).coerceAtMost(1f),
        )
        val foam = ColorRgb(0.97f, 0.99f, 1.0f)

        fun addRibbon(cx: Float, halfW: Float, topY: Float, zTop: Float, zBottom: Float) {
            val segs = 7
            for (s in 0 until segs) {
                val t0 = s.toFloat() / segs
                val t1 = (s + 1).toFloat() / segs
                val y0 = topY * (1f - t0)
                val y1 = topY * (1f - t1)
                val z0 = zTop + (zBottom - zTop) * (t0 * t0 * 0.55f + t0 * 0.45f)
                val z1 = zTop + (zBottom - zTop) * (t1 * t1 * 0.55f + t1 * 0.45f)
                val w0 = halfW * (0.82f + t0 * 0.52f)
                val w1 = halfW * (0.82f + t1 * 0.52f)
                val col = if (s % 2 == 0) foam else bright
                b.addQuad(
                    cx - w1, y1, z1,
                    cx + w1, y1, z1,
                    cx + w0, y0, z0,
                    cx - w0, y0, z0,
                    col,
                )
            }
        }
        // Iconic unbroken twin cascades pouring cleanly down the front of the fjord cliff
        addRibbon(-3.2f, 2.45f, 16.8f, 0.2f, 2.6f)
        addRibbon( 3.1f, 2.65f, 18.0f, 0.4f, 2.8f)
        addRibbon( 0.2f, 1.05f, 14.2f, 0.5f, 2.4f)

        // Billowing white mist clouds at the base splash pool
        b.addFacetedEllipsoid(-3.0f, 1.5f, 3.0f, 4.4f, 2.0f, 2.8f, 3, 6, foam, bright, jitter = 0.14f, seed = 1.7f)
        b.addFacetedEllipsoid( 3.1f, 1.6f, 3.1f, 4.6f, 2.1f, 2.9f, 3, 6, foam, bright, jitter = 0.14f, seed = 3.2f)
        b.addFacetedEllipsoid( 0.1f, 1.0f, 3.7f, 5.6f, 1.4f, 2.6f, 3, 6, foam, color, jitter = 0.12f, seed = 4.9f)
        return b.build()
    }

    /** Tall, slender, rich deep-emerald 6-tiered Norwegian alpine spruce/pine tree. */
    fun buildPineTree(scale: Float = 1f, tintOffset: Float = 0f, seed: Float = 1f): MeshData {
        val b = MeshBuilder(896)
        val trunk = ColorRgb(0.24f, 0.16f, 0.10f)
        val leafDark = ColorRgb(
            (0.07f + tintOffset).coerceIn(0.04f, 0.26f),
            (0.19f + tintOffset).coerceIn(0.10f, 0.42f),
            0.12f,
        )
        val leafMid = ColorRgb(
            (0.12f + tintOffset).coerceIn(0.06f, 0.34f),
            (0.29f + tintOffset).coerceIn(0.15f, 0.52f),
            0.15f,
        )
        val leafLit = ColorRgb(
            (0.18f + tintOffset).coerceIn(0.08f, 0.42f),
            (0.38f + tintOffset).coerceIn(0.20f, 0.60f),
            0.19f,
        )
        b.addCylinder(0f, -0.4f * scale, 0f, 0.26f * scale, 0.12f * scale, 2.2f * scale, 5, trunk)
        b.addIrregularCone(0f, 1.15f * scale, 0f, 1.72f * scale, 2.55f * scale, 7, seed + 0.3f, leafMid, leafDark)
        b.addIrregularCone(0f, 2.45f * scale, 0f, 1.50f * scale, 2.40f * scale, 7, seed + 1.4f, leafLit, leafDark)
        b.addIrregularCone(0f, 3.70f * scale, 0f, 1.26f * scale, 2.25f * scale, 7, seed + 2.6f, leafMid, leafDark)
        b.addIrregularCone(0f, 4.90f * scale, 0f, 1.00f * scale, 2.05f * scale, 6, seed + 3.9f, leafLit, leafMid)
        b.addIrregularCone(0f, 6.00f * scale, 0f, 0.72f * scale, 1.85f * scale, 6, seed + 5.1f, leafMid, leafDark)
        b.addIrregularCone(0f, 7.05f * scale, 0f, 0.44f * scale, 1.65f * scale, 5, seed + 6.3f, leafLit, leafMid)
        return b.build()
    }

    /** Organic faceted deciduous birch/autumn tree with clustered crown ellipsoids. */
    fun buildBirchTree(scale: Float = 1f, autumn: Boolean = false): MeshData {
        val b = MeshBuilder(768)
        val trunk = ColorRgb(0.84f, 0.82f, 0.78f)
        val crownLit = if (autumn) ColorRgb(0.92f, 0.56f, 0.18f) else ColorRgb(0.38f, 0.62f, 0.26f)
        val crownDark = if (autumn) ColorRgb(0.74f, 0.34f, 0.14f) else ColorRgb(0.24f, 0.44f, 0.19f)
        b.addCylinder(0f, -0.3f * scale, 0f, 0.24f * scale, 0.14f * scale, 3.2f * scale, 6, trunk)
        b.addFacetedEllipsoid(0f, 3.9f * scale, 0f, 1.75f * scale, 1.55f * scale, 1.75f * scale, 3, 6, crownLit, crownDark, jitter = 0.15f, seed = 1.2f)
        b.addFacetedEllipsoid(0.85f * scale, 4.7f * scale, 0.45f * scale, 1.15f * scale, 1.05f * scale, 1.15f * scale, 3, 6, crownLit, crownDark, jitter = 0.14f, seed = 2.6f)
        b.addFacetedEllipsoid(-0.75f * scale, 4.4f * scale, -0.50f * scale, 1.10f * scale, 0.98f * scale, 1.10f * scale, 3, 6, crownLit, crownDark, jitter = 0.14f, seed = 3.9f)
        return b.build()
    }

    /** Angular crystalline granite shoreline boulder cluster. */
    fun buildBoulderCluster(color: ColorRgb): MeshData {
        val b = MeshBuilder(512)
        val dark = shade(color, 0.70f)
        val lit = ColorRgb((color.r * 1.14f).coerceAtMost(1f), (color.g * 1.14f).coerceAtMost(1f), (color.b * 1.14f).coerceAtMost(1f))
        b.addFacetedEllipsoid(0f, 0.65f, 0f, 2.3f, 1.55f, 1.9f, 3, 6, lit, dark, jitter = 0.26f, seed = 1.9f)
        b.addFacetedEllipsoid(1.7f, 0.35f, 1.1f, 1.45f, 1.05f, 1.35f, 3, 5, color, dark, jitter = 0.28f, seed = 4.3f)
        b.addFacetedEllipsoid(-1.3f, 0.25f, 0.8f, 1.15f, 0.85f, 1.10f, 3, 5, lit, dark, jitter = 0.25f, seed = 6.7f)
        return b.build()
    }

    fun buildLandmark(type: LandmarkType, color: ColorRgb): MeshData {
        val b = MeshBuilder(1024)
        val dark = shade(color, 0.72f)
        val highlight = ColorRgb(
            (color.r * 1.18f).coerceAtMost(1f),
            (color.g * 1.18f).coerceAtMost(1f),
            (color.b * 1.18f).coerceAtMost(1f),
        )
        when (type) {
            LandmarkType.Waterfall -> {
                b.appendTransformed(buildWaterfallCliff(), 0f, 0f, 0f)
                b.appendTransformed(buildWaterfallCascade(color), 0f, 0f, 0f)
            }
            LandmarkType.StoneMonument -> {
                // Towering guardian monolith statue on stepped stone plinth
                b.addBox(0f, 1.8f, 0f, 4.2f, 1.8f, 4.2f, dark)
                b.addBox(0f, 4.2f, 0f, 3.3f, 1.0f, 3.3f, color)
                b.addCylinder(0f, 5.0f, 0f, 2.7f, 2.2f, 11.5f, 7, color)
                b.addFacetedEllipsoid(0f, 17.5f, 0f, 3.2f, 2.6f, 2.1f, 3, 6, highlight, dark, jitter = 0.08f, seed = 1.2f)
                // Raised guardian arm & sculpted crowned head
                b.addTaperedTube(2.6f, 17.2f, 0.2f, 3.4f, 21.8f, 2.4f, 0.95f, 0.72f, 6, color)
                b.addFacetedEllipsoid(0f, 22.0f, 0f, 1.55f, 2.0f, 1.65f, 3, 6, highlight, dark, jitter = 0.06f, seed = 2.4f)
                b.addCone(0f, 23.6f, 0f, 1.65f, 2.8f, 6, dark)
            }
            LandmarkType.StoneArch -> {
                b.addCylinder(-4.4f, 0f, 0f, 2.0f, 1.5f, 12.2f, 6, color)
                b.addCylinder( 4.4f, 0f, 0f, 2.0f, 1.5f, 12.2f, 6, color)
                b.addBox(0f, 12.8f, 0f, 6.8f, 1.5f, 2.2f, highlight)
                b.addBox(0f, 14.6f, 0f, 4.8f, 0.8f, 1.8f, dark)
            }
            LandmarkType.CastleTower -> {
                b.addCylinder(0f, 0f, 0f, 4.0f, 3.5f, 14.2f, 8, color)
                b.addCylinder(0f, 14.0f, 0f, 4.3f, 4.3f, 1.3f, 8, dark)
                for (i in 0 until 8) {
                    val a = (2.0 * PI * i / 8).toFloat()
                    b.addBox(cos(a) * 3.8f, 16.0f, sin(a) * 3.8f, 0.72f, 0.85f, 0.72f, highlight)
                }
                b.addCone(0f, 15.3f, 0f, 3.1f, 5.4f, 8, ColorRgb(0.24f, 0.34f, 0.46f))
            }
            LandmarkType.MountainPeak -> {
                b.addIrregularCone(0f, 0f, 0f, 16f, 28f, 7, 2.3f, highlight, dark)
                b.addIrregularCone(0f, 17.5f, 0f, 6.5f, 11.2f, 7, 4.1f, ColorRgb(0.95f, 0.98f, 1f), ColorRgb(0.80f, 0.88f, 0.95f))
            }
            LandmarkType.Lantern -> {
                val post = ColorRgb(0.32f, 0.22f, 0.14f)
                val glow = ColorRgb(1.0f, 0.78f, 0.32f)
                b.addTaperedTube(0f, 0f, 0f, 0f, 3.8f, 0f, 0.20f, 0.14f, 5, post)
                b.addTaperedTube(0f, 3.7f, 0f, 0.95f, 3.7f, 0f, 0.11f, 0.09f, 5, post)
                b.addFacetedEllipsoid(0.90f, 3.15f, 0f, 0.34f, 0.44f, 0.34f, 3, 6, glow, ColorRgb(1f, 0.62f, 0.18f))
            }
            LandmarkType.Dock -> {
                val wood = ColorRgb(0.56f, 0.39f, 0.24f)
                val darkWood = ColorRgb(0.36f, 0.24f, 0.15f)
                val red = ColorRgb(0.76f, 0.22f, 0.18f)
                b.addBox(0f, 0.85f, 0f, 3.4f, 0.18f, 2.1f, wood, highlight)
                for (dx in listOf(-2.8f, 0f, 2.8f)) {
                    for (dz in listOf(-1.5f, 1.5f)) {
                        b.addCylinder(dx, -0.6f, dz, 0.22f, 0.20f, 2.3f, 6, darkWood)
                    }
                }
                // Nordic wooden boathouse cabin on the jetty
                b.addBox(-1.1f, 2.2f, -0.4f, 1.5f, 1.2f, 1.3f, red)
                b.addCone(-1.1f, 3.4f, -0.4f, 2.2f, 1.4f, 4, darkWood)
            }
            LandmarkType.Buoy -> {
                b.addCone(0f, 0.2f, 0f, 1.0f, 2.5f, 6, color)
                b.addFacetedEllipsoid(0f, 2.95f, 0f, 0.42f, 0.42f, 0.42f, 3, 6, ColorRgb(1f, 0.96f, 0.78f), color)
            }
            LandmarkType.Boulder, LandmarkType.CustomGlb -> {
                return buildBoulderCluster(color)
            }
        }
        return b.build()
    }

    private fun shade(c: ColorRgb, factor: Float): ColorRgb = ColorRgb(
        (c.r * factor).coerceIn(0f, 1f),
        (c.g * factor).coerceIn(0f, 1f),
        (c.b * factor).coerceIn(0f, 1f),
    )
}
