package app.crewrower.render

import app.crewrower.waterway.ColorRgb
import app.crewrower.waterway.LandmarkType
import kotlin.math.PI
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
     * Sleek low-poly racing shell aligned along -Z (pointed bow at z = -4.8, stern at z = +2.8).
     * Camera sits behind the rower at z ~ +2.65 looking forward out to the bow and fjord.
     */
    fun buildBoatHull(hullColor: ColorRgb, trimColor: ColorRgb, deckColor: ColorRgb): MeshData {
        val b = MeshBuilder(2048)
        // Stations from bow (-Z) to stern (+Z): [z, halfWidth, keelY, chineY, gunwaleY]
        val stations = arrayOf(
            floatArrayOf(-4.85f, 0.015f, 0.22f, 0.24f, 0.27f),
            floatArrayOf(-4.10f, 0.13f,  0.07f, 0.15f, 0.29f),
            floatArrayOf(-3.10f, 0.27f, -0.02f, 0.10f, 0.32f),
            floatArrayOf(-2.00f, 0.39f, -0.07f, 0.08f, 0.35f),
            floatArrayOf(-1.10f, 0.45f, -0.09f, 0.07f, 0.37f),
            floatArrayOf( 0.00f, 0.48f, -0.10f, 0.07f, 0.38f),
            floatArrayOf( 1.05f, 0.43f, -0.08f, 0.08f, 0.36f),
            floatArrayOf( 1.95f, 0.32f, -0.03f, 0.11f, 0.33f),
            floatArrayOf( 2.85f, 0.16f,  0.05f, 0.16f, 0.29f),
        )
        val hullShade = shade(hullColor, 0.86f)
        val cockpitFloor = ColorRgb(0.14f, 0.18f, 0.24f)
        val innerWall = shade(hullColor, 0.72f)
        val metal = ColorRgb(0.70f, 0.76f, 0.82f)
        val darkMetal = ColorRgb(0.24f, 0.29f, 0.35f)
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

            val isCockpit = i in 3..5 // open cockpit between z = -2.0 and z = +1.05
            if (!isCockpit) {
                // Upward-facing (+Y) crowned foredeck & stern deck
                val fCrown = fg + 0.045f * (fw / 0.48f)
                val aCrown = ag + 0.045f * (aw / 0.48f)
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

                // Bold cyan/teal chevron stripe on foredeck and stern deck
                if (i == 1 || i == 2 || i == 6 || i == 7) {
                    val twF = fw * 0.36f
                    val twA = aw * 0.36f
                    b.addQuad(
                        -twA, aCrown + 0.008f, az,
                        twA, aCrown + 0.008f, az,
                        twF, fCrown + 0.008f, fz,
                        -twF, fCrown + 0.008f, fz,
                        trimColor,
                    )
                }
            } else {
                // Recessed cockpit floor (+Y, cleanly above waterline)
                val iwF = fw * 0.78f
                val iwA = aw * 0.78f
                b.addQuad(
                    -iwA, 0.13f, az,
                    iwA, 0.13f, az,
                    iwF, 0.13f, fz,
                    -iwF, 0.13f, fz,
                    cockpitFloor,
                )
                // Inner cockpit side walls (facing inward toward center)
                b.addQuad(
                    iwA, 0.13f, az,
                    aw * 0.88f, ag, az,
                    fw * 0.88f, fg, fz,
                    iwF, 0.13f, fz,
                    innerWall,
                )
                b.addQuad(
                    -aw * 0.88f, ag, az,
                    -iwA, 0.13f, az,
                    -iwF, 0.13f, fz,
                    -fw * 0.88f, fg, fz,
                    innerWall,
                )
                // Sleek gunwale top cap rails (+Y)
                b.addQuad(
                    aw * 0.88f, ag, az,
                    aw, ag, az,
                    fw, fg, fz,
                    fw * 0.88f, fg, fz,
                    deckColor,
                )
                b.addQuad(
                    -aw, ag, az,
                    -aw * 0.88f, ag, az,
                    -fw * 0.88f, fg, fz,
                    -fw, fg, fz,
                    deckColor,
                )
                // Subtle trim accent strip along outer gunwale
                b.addQuad(
                    aw + 0.005f, ag - 0.045f, az,
                    aw + 0.005f, ag, az,
                    fw + 0.005f, fg, fz,
                    fw + 0.005f, fg - 0.045f, fz,
                    trimColor,
                )
                b.addQuad(
                    -aw - 0.005f, ag, az,
                    -aw - 0.005f, ag - 0.045f, az,
                    -fw - 0.005f, fg - 0.045f, fz,
                    -fw - 0.005f, fg, fz,
                    trimColor,
                )
            }
        }

        // Bow visibility ball
        b.addFacetedEllipsoid(0f, 0.27f, -4.88f, 0.035f, 0.035f, 0.045f, 3, 5, bowBall, shade(bowBall, 0.85f))

        // Cockpit sliding seat rails & foot stretcher plate
        b.addTaperedTube(-0.14f, 0.15f, -0.55f, -0.14f, 0.15f, 0.82f, 0.014f, 0.014f, 5, trackCol)
        b.addTaperedTube( 0.14f, 0.15f, -0.55f,  0.14f, 0.15f, 0.82f, 0.014f, 0.014f, 5, trackCol)
        b.addBox(0f, 0.21f, -0.95f, 0.22f, 0.09f, 0.03f, darkMetal)

        // Sculpted tubular wing outriggers (forward & aft stays converging at oarlock pin x=±0.84, y=0.45, z=-0.30)
        for (side in listOf(-1f, 1f)) {
            val pinX = 0.84f * side
            val pinY = 0.45f
            val pinZ = -0.30f
            // Main forward swept stay
            b.addTaperedTube(0.45f * side, 0.37f, -0.78f, pinX, pinY, pinZ, 0.024f, 0.018f, 6, metal)
            // Main aft brace stay
            b.addTaperedTube(0.47f * side, 0.37f,  0.18f, pinX, pinY, pinZ, 0.022f, 0.017f, 6, metal)
            // Lower diagonal support strut
            b.addTaperedTube(0.43f * side, 0.24f, -0.32f, pinX, pinY - 0.02f, pinZ, 0.018f, 0.015f, 5, shade(metal, 0.84f))
            // Oarlock gate housing
            b.addCylinder(pinX, pinY - 0.04f, pinZ, 0.026f, 0.028f, 0.10f, 6, darkMetal)
            b.addBox(pinX, pinY + 0.055f, pinZ, 0.035f, 0.014f, 0.025f, trimColor)
        }
        return b.build()
    }

    /**
     * Sculpted smooth-shaded seated legs (dark rowing shorts, thighs & calves inside cockpit),
     * rendered at seat position so the rower's body looks grounded inside the shell.
     */
    fun buildRowerLegs(jerseyColor: ColorRgb): MeshData {
        val b = MeshBuilder(768)
        val trou = ColorRgb(0.13f, 0.18f, 0.26f)
        val skinWarm = ColorRgb(0.78f, 0.56f, 0.41f)
        val accent = shade(jerseyColor, 0.72f)
        // Seat cushion
        b.addSmoothEllipsoid(0f, 0.02f, 0.02f, 0.19f, 0.055f, 0.15f, 4, 10, trou, shade(trou, 0.72f))
        // Left & right sculpted hips/thighs reaching forward to bent knees, then shins to footplate
        for (side in listOf(-1f, 1f)) {
            val sx = 0.115f * side
            b.addSmoothTaperedTube(sx, 0.06f, 0.02f, 0.145f * side, 0.18f, -0.35f, 0.102f, 0.074f, 10, trou, trou)
            b.addSmoothTaperedTube(0.145f * side, 0.18f, -0.35f, 0.105f * side, -0.02f, -0.72f, 0.068f, 0.048f, 10, skinWarm, skinWarm)
            b.addSmoothEllipsoid(0.145f * side, 0.19f, -0.35f, 0.072f, 0.068f, 0.072f, 4, 8, accent, trou)
        }
        return b.build()
    }

    /**
     * Concept-art hero sculpted athletic rower:
     * - Unified smooth-shaded anatomical skin body (hips/shorts -> trim V-waist -> broad flat
     *   athletic shoulders -> muscular trapezius -> strong proportionate neck)
     * - Dedicated curved smooth-edged racerback rowing singlet patches (zero stair-stepping)
     *   with deep navy flanks, mid-blue outer V, bright turquoise upper-back V-shield, and crisp
     *   white "CREW" back lettering
     * - Rounded head, subtle ears, crisp dark close-cropped hair nape, and fitted two-tone cap
     *   with subtle dark rear strap and forward visor
     */
    fun buildRowerUpperBody(jerseyColor: ColorRgb, capColor: ColorRgb): MeshData {
        val b = MeshBuilder(6144)
        val skin = ColorRgb(0.87f, 0.65f, 0.49f)
        val skinWarm = ColorRgb(0.78f, 0.56f, 0.41f)
        val skinShadow = ColorRgb(0.68f, 0.47f, 0.34f)
        val shorts = ColorRgb(0.13f, 0.18f, 0.26f)
        val singletNavy = shade(jerseyColor, 0.52f)
        val singletBlue = jerseyColor
        val singletCyan = ColorRgb(
            (jerseyColor.r * 1.32f + 0.08f).coerceAtMost(0.95f),
            (jerseyColor.g * 1.32f + 0.14f).coerceAtMost(0.98f),
            (jerseyColor.b * 1.18f + 0.12f).coerceAtMost(1.0f),
        )
        val white = ColorRgb(0.96f, 0.99f, 1.0f)
        val hair = ColorRgb(0.20f, 0.14f, 0.10f)
        val capNavy = capColor
        val capCrown = ColorRgb(
            (capColor.r * 1.38f + 0.09f).coerceAtMost(0.95f),
            (capColor.g * 1.38f + 0.12f).coerceAtMost(0.98f),
            (capColor.b * 1.38f + 0.15f).coerceAtMost(1.0f),
        )
        val capStrap = shade(capColor, 0.60f)

        // [y, halfWidthX, halfDepthZ, centerZ]
        val stations = arrayOf(
            floatArrayOf(0.000f, 0.195f, 0.136f,  0.020f), // 0: seated hips/glutes (dark shorts)
            floatArrayOf(0.110f, 0.172f, 0.118f,  0.008f), // 1: shorts waistband
            floatArrayOf(0.200f, 0.156f, 0.106f,  0.000f), // 2: trim athletic waist
            floatArrayOf(0.300f, 0.192f, 0.118f, -0.004f), // 3: lower lats
            floatArrayOf(0.410f, 0.242f, 0.128f, -0.008f), // 4: broad lats
            floatArrayOf(0.500f, 0.268f, 0.126f, -0.010f), // 5: broad athletic shoulder line
            floatArrayOf(0.555f, 0.205f, 0.102f, -0.010f), // 6: flat athletic upper-shoulder slope
            floatArrayOf(0.595f, 0.118f, 0.078f, -0.011f), // 7: muscular trapezius base
            floatArrayOf(0.628f, 0.074f, 0.068f, -0.013f), // 8: strong athletic neck base
            floatArrayOf(0.690f, 0.064f, 0.062f, -0.014f), // 9: upper neck
        )

        fun surfPt(lvlY: Float, rx: Float, rz: Float, cz: Float, angle: Float, pad: Float = 0f): FloatArray {
            val ca = cos(angle)
            val sa = sin(angle)
            val spine = if (sa > 0.75f && lvlY in 0.18f..0.52f) 0.94f else 1.0f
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

        val ringSides = 22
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
            b.addSmoothLoftRings(
                ring0 = rings[lvl + 1], c0x = 0f, c0y = stations[lvl + 1][0], c0z = stations[lvl + 1][3],
                ring1 = rings[lvl],     c1x = 0f, c1y = stations[lvl][0],     c1z = stations[lvl][3],
                color0 = col,
                color1 = col,
            )
        }

        // Dedicated crisp smooth-edged curved racerback singlet patches (zero stair-stepping!)
        fun addCurvedPatch(rows: Array<FloatArray>, pad: Float, col: ColorRgb) {
            val colsN = 10
            val grid = Array(rows.size) { r ->
                val y = rows[r][0]
                val u0 = rows[r][1]
                val u1 = rows[r][2]
                val ev = evalBody(y)
                val rx = ev[0]; val rz = ev[1]; val cz = ev[2]
                Array(colsN + 1) { j ->
                    val u = u0 + (u1 - u0) * (j.toFloat() / colsN)
                    val ang = (0.5 * PI).toFloat() - u * 1.48f
                    val p = surfPt(y, rx, rz, cz, ang, pad)
                    var nx = p[0]
                    var ny = 0f
                    var nz = p[2] - cz
                    val l = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                    nx /= l; ny /= l; nz /= l
                    floatArrayOf(p[0], p[1], p[2], nx, ny, nz)
                }
            }
            for (r in 0 until grid.lastIndex) {
                for (j in 0 until colsN) {
                    val b0 = grid[r][j]
                    val b1 = grid[r][j + 1]
                    val t1 = grid[r + 1][j + 1]
                    val t0 = grid[r + 1][j]
                    b.addSmoothQuad(
                        b0[0], b0[1], b0[2], b0[3], b0[4], b0[5],
                        b1[0], b1[1], b1[2], b1[3], b1[4], b1[5],
                        t1[0], t1[1], t1[2], t1[3], t1[4], t1[5],
                        t0[0], t0[1], t0[2], t0[3], t0[4], t0[5],
                        col,
                    )
                }
            }
        }

        // 1) Full racerback singlet base in deep navy-slate
        addCurvedPatch(
            arrayOf(
                floatArrayOf(0.110f, -1.00f, 1.00f),
                floatArrayOf(0.210f, -1.00f, 1.00f),
                floatArrayOf(0.310f, -0.94f, 0.94f),
                floatArrayOf(0.400f, -0.78f, 0.78f),
                floatArrayOf(0.480f, -0.60f, 0.60f),
                floatArrayOf(0.555f, -0.44f, 0.44f),
            ),
            pad = 0.006f,
            col = singletNavy,
        )

        // 2) Clean mid-blue outer V-border tapering smoothly to lower back
        addCurvedPatch(
            arrayOf(
                floatArrayOf(0.170f, -0.10f, 0.10f),
                floatArrayOf(0.260f, -0.42f, 0.42f),
                floatArrayOf(0.380f, -0.72f, 0.72f),
                floatArrayOf(0.470f, -0.59f, 0.59f),
                floatArrayOf(0.550f, -0.43f, 0.43f),
            ),
            pad = 0.0085f,
            col = singletBlue,
        )

        // 3) Bright turquoise/cyan upper-back V-shield
        addCurvedPatch(
            arrayOf(
                floatArrayOf(0.240f, -0.06f, 0.06f),
                floatArrayOf(0.330f, -0.40f, 0.40f),
                floatArrayOf(0.420f, -0.64f, 0.64f),
                floatArrayOf(0.490f, -0.55f, 0.55f),
                floatArrayOf(0.550f, -0.40f, 0.40f),
            ),
            pad = 0.0105f,
            col = singletCyan,
        )

        // 4) Crisp white "CREW" wordmark prominently centered on the bright upper back
        addCrewBackWordmark(b, z = 0.135f, yCenter = 0.455f, color = white)

        // 5) Seamless muscular athletic deltoid caps blending cleanly into upper arms
        for (side in listOf(-1f, 1f)) {
            b.addSmoothEllipsoid(0.254f * side, 0.490f, -0.010f, 0.078f, 0.066f, 0.070f, 7, 12, skin, skinWarm)
        }

        // 6) Proportionate rounded head + subtle ears + crisp dark hair nape + fitted two-tone cap
        val hx = 0f; val hy = 0.765f; val hz = -0.014f
        b.addSmoothEllipsoid(hx, hy, hz, 0.092f, 0.116f, 0.100f, 8, 16, skin, skinWarm)
        b.addSmoothEllipsoid(
            hx, hy + 0.002f, hz + 0.004f,
            0.094f, 0.112f, 0.101f,
            5, 16, hair, hair,
            phiMin = -0.32f, phiMax = 0.22f,
        )
        b.addSmoothEllipsoid(
            hx, hy + 0.012f, hz,
            0.099f, 0.109f, 0.107f,
            7, 16, capCrown, capNavy,
            phiMin = 0.06f, phiMax = (0.5 * PI).toFloat(),
            colorFn = { phi, theta ->
                when {
                    phi < 0.24f && sin(theta) > 0.30f -> capStrap
                    phi > 0.56f -> capCrown
                    else -> capNavy
                }
            },
        )
        // Subtle front curved visor peeking ahead of cap
        b.addQuad(
            -0.084f, hy + 0.016f, hz - 0.096f,
             0.084f, hy + 0.016f, hz - 0.096f,
             0.060f, hy + 0.004f, hz - 0.184f,
            -0.060f, hy + 0.004f, hz - 0.184f,
            capNavy,
        )
        b.addQuad(
            -0.060f, hy + 0.004f, hz - 0.184f,
             0.060f, hy + 0.004f, hz - 0.184f,
             0.084f, hy + 0.016f, hz - 0.096f,
            -0.084f, hy + 0.016f, hz - 0.096f,
            capStrap,
        )
        for (side in listOf(-1f, 1f)) {
            b.addSmoothEllipsoid(0.090f * side, 0.748f, -0.010f, 0.015f, 0.026f, 0.018f, 4, 8, skinWarm, skinShadow)
        }
        return b.build()
    }

    /** Crisp clean vector block lettering "CREW" flush on the rower's upper back singlet (+Z outward). */
    private fun addCrewBackWordmark(b: MeshBuilder, z: Float, yCenter: Float, color: ColorRgb) {
        val h = 0.048f
        val y0 = yCenter - h * 0.5f
        val y1 = yCenter + h * 0.5f
        val ym = yCenter
        val t = 0.0086f
        fun bar(x0: Float, ya: Float, x1: Float, yb: Float) {
            b.addQuad(x0, ya, z, x1, ya, z, x1, yb, z, x0, yb, z, color)
        }
        /** Diagonal stroke with bottom edge (xb0..xb1, yb) and top edge (xt0..xt1, yt), yb < yt -> +Z normal. */
        fun diag(xb0: Float, xb1: Float, yb: Float, xt0: Float, xt1: Float, yt: Float) {
            b.addQuad(xb0, yb, z, xb1, yb, z, xt1, yt, z, xt0, yt, z, color)
        }
        // C (-0.112..-0.070)
        bar(-0.112f, y0, -0.112f + t, y1)
        bar(-0.112f, y1 - t, -0.070f, y1)
        bar(-0.112f, y0, -0.070f, y0 + t)
        // R (-0.054..-0.015)
        bar(-0.054f, y0, -0.054f + t, y1)
        bar(-0.054f, y1 - t, -0.016f, y1)
        bar(-0.054f, ym - t * 0.4f, -0.016f, ym + t * 0.5f)
        bar(-0.024f, ym, -0.015f, y1)
        diag(-0.022f, -0.012f, y0, -0.036f, -0.026f, ym)
        // E (0.004..0.044)
        bar(0.004f, y0, 0.004f + t, y1)
        bar(0.004f, y1 - t, 0.044f, y1)
        bar(0.004f, ym - t * 0.4f, 0.039f, ym + t * 0.4f)
        bar(0.004f, y0, 0.044f, y0 + t)
        // W (0.058..0.111)
        diag(0.067f, 0.076f, y0, 0.058f, 0.067f, y1)
        diag(0.068f, 0.077f, y0, 0.080f, 0.088f, ym + 0.005f)
        diag(0.092f, 0.101f, y0, 0.081f, 0.089f, ym + 0.005f)
        diag(0.093f, 0.102f, y0, 0.102f, 0.111f, y1)
    }

    /** Unit-length (+Z from 0..1) smooth-shaded muscular arm/forearm segment for live 2-bone IK arms. */
    fun buildArmSegment(rStart: Float = 0.062f, rEnd: Float = 0.048f, withHandCap: Boolean = false): MeshData {
        val b = MeshBuilder(384)
        val skin = ColorRgb(0.87f, 0.65f, 0.49f)
        val skinWarm = ColorRgb(0.78f, 0.56f, 0.41f)
        b.addSmoothTaperedTube(0f, 0f, 0f, 0f, 0f, 1f, rStart, rEnd, 10, skin, skinWarm)
        if (withHandCap) {
            b.addSmoothEllipsoid(0f, 0f, 1.0f, rEnd * 1.15f, rEnd * 1.08f, rEnd * 2.1f, 5, 8, skinWarm, skinWarm)
        } else {
            b.addSmoothEllipsoid(0f, 0f, 1.0f, rEnd * 1.04f, rEnd * 1.02f, rEnd * 1.7f, 5, 10, skin, skinWarm)
        }
        return b.build()
    }

    /** Unit-length (+Z from 0..1) inboard oar handle & loom connecting rower's hand to the oarlock. */
    fun buildOarInboard(): MeshData {
        val b = MeshBuilder(192)
        val gripColor = ColorRgb(0.24f, 0.28f, 0.34f)
        val shaftColor = ColorRgb(0.14f, 0.17f, 0.22f)
        b.addTaperedTube(0f, 0f, 0.0f, 0f, 0f, 0.28f, 0.024f, 0.022f, 6, gripColor)
        b.addTaperedTube(0f, 0f, 0.28f, 0f, 0f, 1.0f, 0.021f, 0.024f, 6, shaftColor)
        return b.build()
    }

    /**
     * Outboard sculling oar pivoted at the oarlock (0,0,0), extending along +X (mirror for left).
     * Paired with live [buildOarInboard] & 2-bone IK arms so hands stay 100% locked on the grips
     * while the blades sweep cleanly backward through the water on every Drive!
     */
    fun buildOarOutboard(bladeColor: ColorRgb, sideSign: Float): MeshData {
        val b = MeshBuilder(512)
        val shaftColor = ColorRgb(0.14f, 0.17f, 0.22f)
        val collarColor = ColorRgb(0.76f, 0.88f, 0.28f)
        val bladeBase = ColorRgb(0.94f, 0.97f, 1.0f)

        // Bright racing sleeve/collar right outboard of the oarlock
        b.addTaperedTube(0.00f, 0.00f, 0f, 0.24f * sideSign, -0.02f, 0f, 0.030f, 0.028f, 6, collarColor)
        // Tapered carbon outboard shaft angled down to the waterline
        b.addTaperedTube(0.24f * sideSign, -0.02f, 0f, 1.92f * sideSign, -0.25f, 0f, 0.023f, 0.016f, 6, shaftColor)

        val x0 = 1.88f * sideSign; val y0 = -0.245f
        val x1 = 2.22f * sideSign; val y1 = -0.295f
        val x2 = 2.54f * sideSign; val y2 = -0.335f
        val hMid = 0.115f
        val hTip = 0.125f
        val th = 0.012f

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

    /** Wide stepped warm-taupe fjord cliff amphitheater with perched alpine pines along the crest. */
    fun buildWaterfallCliff(): MeshData {
        val b = MeshBuilder(1536)
        val cliffWarm = ColorRgb(0.54f, 0.47f, 0.41f)
        val cliffMid = ColorRgb(0.45f, 0.42f, 0.40f)
        val cliffDark = ColorRgb(0.32f, 0.31f, 0.33f)
        val moss = ColorRgb(0.34f, 0.48f, 0.28f)
        val pine = buildPineTree(0.75f, tintOffset = -0.02f, seed = 2.1f)

        // Broad stepped granite cliff wall anchored deep back into the mountainside
        b.addFacetedEllipsoid(-8.2f, 6.8f, -4.8f, 7.4f, 9.2f, 6.8f, 4, 6, cliffWarm, cliffDark, jitter = 0.18f, seed = 1.4f)
        b.addFacetedEllipsoid( 8.6f, 6.4f, -4.4f, 7.2f, 8.6f, 6.4f, 4, 6, cliffMid, cliffDark, jitter = 0.18f, seed = 2.8f)
        b.addFacetedEllipsoid( 0.2f, 8.8f, -6.5f, 11.0f, 10.6f, 6.8f, 4, 7, cliffWarm, cliffDark, jitter = 0.15f, seed = 4.1f)
        // Lush mossy cliff crest ledges + perched spruce silhouettes right above the falls!
        b.addFacetedEllipsoid(-8.6f, 13.5f, -7.0f, 6.4f, 3.0f, 5.2f, 3, 6, moss, cliffMid, jitter = 0.14f, seed = 5.1f)
        b.addFacetedEllipsoid( 8.8f, 12.8f, -6.6f, 6.2f, 2.8f, 5.0f, 3, 6, moss, cliffMid, jitter = 0.14f, seed = 5.9f)
        b.appendTransformed(pine, -9.2f, 14.5f, -5.8f, 0.95f, 0.4f)
        b.appendTransformed(pine, -6.4f, 15.2f, -6.4f, 1.15f, 1.8f)
        b.appendTransformed(pine,  6.8f, 14.4f, -5.6f, 1.05f, 3.1f)
        b.appendTransformed(pine,  9.6f, 13.8f, -5.2f, 0.85f, 4.7f)
        // Dark granite shoreline boulders framing the turquoise splash pool
        b.addFacetedEllipsoid(-6.4f, 1.0f, 1.4f, 3.4f, 2.0f, 2.6f, 3, 5, cliffMid, cliffDark, jitter = 0.24f, seed = 6.2f)
        b.addFacetedEllipsoid( 6.6f, 0.8f, 1.6f, 3.2f, 1.8f, 2.4f, 3, 5, cliffWarm, cliffDark, jitter = 0.24f, seed = 7.1f)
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

    /** Tall, slender, dense 6-tiered Norwegian alpine spruce/pine tree. */
    fun buildPineTree(scale: Float = 1f, tintOffset: Float = 0f, seed: Float = 1f): MeshData {
        val b = MeshBuilder(896)
        val trunk = ColorRgb(0.30f, 0.20f, 0.13f)
        val leafDark = ColorRgb(
            (0.11f + tintOffset).coerceIn(0.05f, 0.34f),
            (0.26f + tintOffset).coerceIn(0.13f, 0.50f),
            0.15f,
        )
        val leafMid = ColorRgb(
            (0.16f + tintOffset).coerceIn(0.08f, 0.40f),
            (0.36f + tintOffset).coerceIn(0.18f, 0.60f),
            0.18f,
        )
        val leafLit = ColorRgb(
            (0.23f + tintOffset).coerceIn(0.10f, 0.48f),
            (0.45f + tintOffset).coerceIn(0.24f, 0.68f),
            0.22f,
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
