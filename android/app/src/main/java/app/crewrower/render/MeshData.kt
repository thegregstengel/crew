package app.crewrower.render

import android.opengl.GLES30
import app.crewrower.waterway.ColorRgb
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interleaved flat-shaded mesh: 9 floats per vertex (pos xyz, normal xyz, color rgb).
 */
class MeshData(val vertices: FloatArray) {
    val vertexCount: Int get() = vertices.size / FLOATS_PER_VERTEX

    fun toFloatBuffer(): FloatBuffer =
        ByteBuffer.allocateDirect(vertices.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(vertices)
                position(0)
            }

    companion object {
        const val FLOATS_PER_VERTEX = 9
        const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4
    }
}

/** GPU-uploaded VBO wrapper for a [MeshData]. */
class GpuMesh(val vboId: Int, val vertexCount: Int) {
    fun draw(mode: Int = GLES30.GL_TRIANGLES) {
        if (vertexCount <= 0 || vboId == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 24)
        GLES30.glDrawArrays(mode, 0, vertexCount)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun release() {
        if (vboId != 0) {
            GLES30.glDeleteBuffers(1, intArrayOf(vboId), 0)
        }
    }

    companion object {
        fun upload(mesh: MeshData): GpuMesh {
            if (mesh.vertexCount == 0) return GpuMesh(0, 0)
            val ids = IntArray(1)
            GLES30.glGenBuffers(1, ids, 0)
            val vbo = ids[0]
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
            val buf = mesh.toFloatBuffer()
            GLES30.glBufferData(
                GLES30.GL_ARRAY_BUFFER,
                mesh.vertices.size * 4,
                buf,
                GLES30.GL_STATIC_DRAW,
            )
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
            return GpuMesh(vbo, mesh.vertexCount)
        }
    }
}

/** Reusable zero-GC dynamic VBO for seamlessly animated low-poly meshes (e.g. continuous IK arms). */
class DynamicGpuMesh(maxFloats: Int) {
    private var vboId = 0
    private val buffer: FloatBuffer = ByteBuffer.allocateDirect(maxFloats * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()

    fun initGpu() {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vboId = ids[0]
    }

    fun updateAndDraw(builder: MeshBuilder) {
        val floatCount = builder.rawFloatCount()
        if (vboId == 0 || floatCount <= 0) return
        val vertCount = floatCount / MeshData.FLOATS_PER_VERTEX
        buffer.clear()
        buffer.put(builder.rawArray(), 0, floatCount)
        buffer.flip()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, floatCount * 4, buffer, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 24)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertCount)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }
}

/** Convenient builder for assembling sculpted flat-shaded low-poly geometry. */
class MeshBuilder(initialCapacity: Int = 1024) {
    private var data = FloatArray(initialCapacity)
    private var size = 0

    fun reset() {
        size = 0
    }

    fun rawArray(): FloatArray = data
    fun rawFloatCount(): Int = size

    fun addTriangle(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        color: ColorRgb,
    ) {
        val ux = x1 - x0
        val uy = y1 - y0
        val uz = z1 - z0
        val vx = x2 - x0
        val vy = y2 - y0
        val vz = z2 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 1e-6f) {
            nx /= len
            ny /= len
            nz /= len
        } else {
            nx = 0f
            ny = 1f
            nz = 0f
        }
        putVertex(x0, y0, z0, nx, ny, nz, color.r, color.g, color.b)
        putVertex(x1, y1, z1, nx, ny, nz, color.r, color.g, color.b)
        putVertex(x2, y2, z2, nx, ny, nz, color.r, color.g, color.b)
    }

    /** Triangle with custom attribute payload in the normal slot (used by water shore/rapids masks). */
    fun addCustomNormalTriangle(
        x0: Float, y0: Float, z0: Float, n0x: Float, n0y: Float, n0z: Float, c0: ColorRgb,
        x1: Float, y1: Float, z1: Float, n1x: Float, n1y: Float, n1z: Float, c1: ColorRgb,
        x2: Float, y2: Float, z2: Float, n2x: Float, n2y: Float, n2z: Float, c2: ColorRgb,
    ) {
        putVertex(x0, y0, z0, n0x, n0y, n0z, c0.r, c0.g, c0.b)
        putVertex(x1, y1, z1, n1x, n1y, n1z, c1.r, c1.g, c1.b)
        putVertex(x2, y2, z2, n2x, n2y, n2z, c2.r, c2.g, c2.b)
    }

    fun addQuad(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        color: ColorRgb,
    ) {
        addTriangle(x0, y0, z0, x1, y1, z1, x2, y2, z2, color)
        addTriangle(x0, y0, z0, x2, y2, z2, x3, y3, z3, color)
    }

    fun addBox(
        cx: Float, cy: Float, cz: Float,
        hx: Float, hy: Float, hz: Float,
        color: ColorRgb,
        topColor: ColorRgb = color,
    ) {
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz
        addQuad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, color)
        addQuad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, color)
        addQuad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, color)
        addQuad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, color)
        addQuad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, topColor)
        addQuad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, color)
    }

    fun addCone(
        cx: Float, baseY: Float, cz: Float,
        radius: Float, height: Float,
        sides: Int,
        color: ColorRgb,
    ) {
        val tipY = baseY + height
        val step = (2.0 * PI / sides).toFloat()
        for (i in 0 until sides) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val x0 = cx + cos(a0) * radius
            val z0 = cz + sin(a0) * radius
            val x1 = cx + cos(a1) * radius
            val z1 = cz + sin(a1) * radius
            addTriangle(x1, baseY, z1, x0, baseY, z0, cx, tipY, cz, color)
        }
    }

    /** Organic jagged low-poly bough skirt for lush faceted pine trees. */
    fun addIrregularCone(
        cx: Float, baseY: Float, cz: Float,
        radius: Float, height: Float,
        sides: Int,
        seed: Float,
        colorLit: ColorRgb,
        colorDark: ColorRgb,
    ) {
        val tipY = baseY + height
        val step = (2.0 * PI / sides).toFloat()
        val xs = FloatArray(sides)
        val ys = FloatArray(sides)
        val zs = FloatArray(sides)
        for (i in 0 until sides) {
            val a = i * step + seed * 0.4f
            val rJitter = radius * (0.86f + 0.26f * sin(i * 2.3f + seed))
            val yJitter = baseY + sin(i * 1.9f - seed) * (height * 0.08f)
            xs[i] = cx + cos(a) * rJitter
            ys[i] = yJitter
            zs[i] = cz + sin(a) * rJitter
        }
        val tipX = cx + sin(seed * 1.7f) * radius * 0.06f
        val tipZ = cz + cos(seed * 1.3f) * radius * 0.06f
        for (i in 0 until sides) {
            val j = (i + 1) % sides
            val shade = if (i % 2 == 0) colorLit else colorDark
            addTriangle(xs[j], ys[j], zs[j], xs[i], ys[i], zs[i], tipX, tipY, tipZ, shade)
            // Underside shadow cap so boughs look solid from below
            addTriangle(xs[i], ys[i], zs[i], xs[j], ys[j], zs[j], cx, baseY + height * 0.12f, cz, colorDark)
        }
    }

    fun addCylinder(
        cx: Float, y0: Float, cz: Float,
        rBottom: Float, rTop: Float, height: Float,
        sides: Int,
        color: ColorRgb,
    ) {
        val y1 = y0 + height
        val step = (2.0 * PI / sides).toFloat()
        for (i in 0 until sides) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            addQuad(
                cx + c1 * rBottom, y0, cz + s1 * rBottom,
                cx + c0 * rBottom, y0, cz + s0 * rBottom,
                cx + c0 * rTop, y1, cz + s0 * rTop,
                cx + c1 * rTop, y1, cz + s1 * rTop,
                color,
            )
        }
    }

    /**
     * Tapered 3D faceted tube connecting arbitrary endpoints (ideal for sculpted limbs,
     * wing rigger stays, oar shafts, and ergonomic grips).
     */
    fun addTaperedTube(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        r0: Float, r1: Float,
        sides: Int,
        color: ColorRgb,
        capEnds: Boolean = true,
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val dz = z1 - z0
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-5f) return
        val ax = dx / len; val ay = dy / len; val az = dz / len

        // Orthonormal basis (u, v) perpendicular to axis a
        val refX = if (abs(ay) < 0.9f) 0f else 1f
        val refY = if (abs(ay) < 0.9f) 1f else 0f
        val refZ = 0f
        var ux = ay * refZ - az * refY
        var uy = az * refX - ax * refZ
        var uz = ax * refY - ay * refX
        val uLen = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-5f)
        ux /= uLen; uy /= uLen; uz /= uLen
        val vx = ay * uz - az * uy
        val vy = az * ux - ax * uz
        val vz = ax * uy - ay * ux

        val step = (2.0 * PI / sides).toFloat()
        for (i in 0 until sides) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val d0x = ux * c0 + vx * s0; val d0y = uy * c0 + vy * s0; val d0z = uz * c0 + vz * s0
            val d1x = ux * c1 + vx * s1; val d1y = uy * c1 + vy * s1; val d1z = uz * c1 + vz * s1

            val p00x = x0 + d0x * r0; val p00y = y0 + d0y * r0; val p00z = z0 + d0z * r0
            val p01x = x0 + d1x * r0; val p01y = y0 + d1y * r0; val p01z = z0 + d1z * r0
            val p10x = x1 + d0x * r1; val p10y = y1 + d0y * r1; val p10z = z1 + d0z * r1
            val p11x = x1 + d1x * r1; val p11y = y1 + d1y * r1; val p11z = z1 + d1z * r1

            addQuad(p00x, p00y, p00z, p01x, p01y, p01z, p11x, p11y, p11z, p10x, p10y, p10z, color)
            if (capEnds) {
                addTriangle(x0, y0, z0, p01x, p01y, p01z, p00x, p00y, p00z, color)
                addTriangle(x1, y1, z1, p10x, p10y, p10z, p11x, p11y, p11z, color)
            }
        }
    }

    /**
     * Continuous parallel-transport multi-station faceted anatomical limb (zero joint seams
     * between shoulder -> deltoid -> bicep -> elbow -> forearm -> hand!).
     */
    fun addFacetedChain(
        pts: Array<FloatArray>,
        radii: FloatArray,
        sides: Int,
        colors: Array<ColorRgb>,
        capStart: Boolean = true,
        capEnd: Boolean = true,
        phase: Float = 0f,
    ) {
        val nPts = pts.size
        if (nPts < 2) return
        val rings = Array(nPts) { Array(sides) { FloatArray(3) } }
        var prevUx = 0f; var prevUy = 0f; var prevUz = 0f
        var hasPrev = false
        val step = (2.0 * PI / sides).toFloat()

        for (idx in 0 until nPts) {
            var ax: Float; var ay: Float; var az: Float
            when (idx) {
                0 -> {
                    ax = pts[1][0] - pts[0][0]; ay = pts[1][1] - pts[0][1]; az = pts[1][2] - pts[0][2]
                }
                nPts - 1 -> {
                    ax = pts[nPts - 1][0] - pts[nPts - 2][0]
                    ay = pts[nPts - 1][1] - pts[nPts - 2][1]
                    az = pts[nPts - 1][2] - pts[nPts - 2][2]
                }
                else -> {
                    var d0x = pts[idx][0] - pts[idx - 1][0]; var d0y = pts[idx][1] - pts[idx - 1][1]; var d0z = pts[idx][2] - pts[idx - 1][2]
                    val l0 = sqrt(d0x * d0x + d0y * d0y + d0z * d0z).coerceAtLeast(1e-5f)
                    d0x /= l0; d0y /= l0; d0z /= l0
                    var d1x = pts[idx + 1][0] - pts[idx][0]; var d1y = pts[idx + 1][1] - pts[idx][1]; var d1z = pts[idx + 1][2] - pts[idx][2]
                    val l1 = sqrt(d1x * d1x + d1y * d1y + d1z * d1z).coerceAtLeast(1e-5f)
                    d1x /= l1; d1y /= l1; d1z /= l1
                    ax = d0x + d1x; ay = d0y + d1y; az = d0z + d1z
                }
            }
            val aLen = sqrt(ax * ax + ay * ay + az * az).coerceAtLeast(1e-5f)
            ax /= aLen; ay /= aLen; az /= aLen

            var ux: Float; var uy: Float; var uz: Float
            if (!hasPrev) {
                val refX = if (abs(ay) < 0.9f) 0f else 1f
                val refY = if (abs(ay) < 0.9f) 1f else 0f
                ux = -az * refY
                uy = az * refX
                uz = ax * refY - ay * refX
                hasPrev = true
            } else {
                val dotP = prevUx * ax + prevUy * ay + prevUz * az
                ux = prevUx - ax * dotP
                uy = prevUy - ay * dotP
                uz = prevUz - az * dotP
            }
            val uLen = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-5f)
            ux /= uLen; uy /= uLen; uz /= uLen
            prevUx = ux; prevUy = uy; prevUz = uz

            val vx = ay * uz - az * uy
            val vy = az * ux - ax * uz
            val vz = ax * uy - ay * ux
            val r = radii[idx]
            val px = pts[idx][0]; val py = pts[idx][1]; val pz = pts[idx][2]
            for (k in 0 until sides) {
                val ang = (k + phase) * step
                val ca = cos(ang) * r
                val sa = sin(ang) * r
                rings[idx][k][0] = px + ux * ca + vx * sa
                rings[idx][k][1] = py + uy * ca + vy * sa
                rings[idx][k][2] = pz + uz * ca + vz * sa
            }
        }

        for (idx in 0 until nPts - 1) {
            val r0 = rings[idx]; val r1 = rings[idx + 1]
            val col = colors[idx.coerceAtMost(colors.lastIndex)]
            for (k in 0 until sides) {
                val j = (k + 1) % sides
                addQuad(
                    r0[k][0], r0[k][1], r0[k][2],
                    r0[j][0], r0[j][1], r0[j][2],
                    r1[j][0], r1[j][1], r1[j][2],
                    r1[k][0], r1[k][1], r1[k][2],
                    col,
                )
            }
        }
        if (capStart) {
            val col0 = colors[0]
            for (k in 0 until sides) {
                val j = (k + 1) % sides
                addTriangle(
                    pts[0][0], pts[0][1], pts[0][2],
                    rings[0][j][0], rings[0][j][1], rings[0][j][2],
                    rings[0][k][0], rings[0][k][1], rings[0][k][2],
                    col0,
                )
            }
        }
        if (capEnd) {
            val col1 = colors[colors.lastIndex]
            val last = nPts - 1
            for (k in 0 until sides) {
                val j = (k + 1) % sides
                addTriangle(
                    pts[last][0], pts[last][1], pts[last][2],
                    rings[last][k][0], rings[last][k][1], rings[last][k][2],
                    rings[last][j][0], rings[last][j][1], rings[last][j][2],
                    col1,
                )
            }
        }
    }

    /** Faceted low-poly ellipsoid (or latitude band) for organic clouds, rower head, cap, deltoids & mist. */
    fun addFacetedEllipsoid(
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        latSteps: Int,
        lonSteps: Int,
        topColor: ColorRgb,
        bottomColor: ColorRgb = topColor,
        jitter: Float = 0f,
        seed: Float = 0f,
        phiMin: Float = (-0.5 * PI).toFloat(),
        phiMax: Float = (0.5 * PI).toFloat(),
        colorFn: ((phi: Float, theta: Float) -> ColorRgb)? = null,
    ) {
        val southPole = phiMin <= (-0.495 * PI).toFloat()
        val northPole = phiMax >= (0.495 * PI).toFloat()
        fun pt(lat: Int, lon: Int): FloatArray {
            val phi = phiMin + (phiMax - phiMin) * (lat.toFloat() / latSteps)
            val theta = (2.0 * PI * (lon % lonSteps).toDouble() / lonSteps).toFloat()
            val cPhi = cos(phi)
            val sPhi = sin(phi)
            val cTh = cos(theta)
            val sTh = sin(theta)
            val j = if (jitter > 0f && lat > 0 && lat < latSteps) {
                1f + jitter * sin(lat * 3.1f + (lon % lonSteps) * 2.3f + seed)
            } else {
                1f
            }
            return floatArrayOf(
                cx + cPhi * cTh * rx * j,
                cy + sPhi * ry * j,
                cz + cPhi * sTh * rz * j,
            )
        }

        for (lat in 0 until latSteps) {
            val phiMid = phiMin + (phiMax - phiMin) * ((lat + 0.5f) / latSteps)
            val t = ((lat + 0.5f) / latSteps).coerceIn(0f, 1f)
            val defaultCol = ColorRgb(
                bottomColor.r + (topColor.r - bottomColor.r) * t,
                bottomColor.g + (topColor.g - bottomColor.g) * t,
                bottomColor.b + (topColor.b - bottomColor.b) * t,
            )
            for (lon in 0 until lonSteps) {
                val thetaMid = (2.0 * PI * ((lon + 0.5) / lonSteps)).toFloat()
                val col = colorFn?.invoke(phiMid, thetaMid) ?: defaultCol
                val p00 = pt(lat, lon)
                val p01 = pt(lat, lon + 1)
                val p10 = pt(lat + 1, lon)
                val p11 = pt(lat + 1, lon + 1)
                if (lat == 0 && southPole) {
                    addTriangle(p00[0], p00[1], p00[2], p10[0], p10[1], p10[2], p11[0], p11[1], p11[2], col)
                } else if (lat == latSteps - 1 && northPole) {
                    addTriangle(p00[0], p00[1], p00[2], p10[0], p10[1], p10[2], p01[0], p01[1], p01[2], col)
                } else {
                    addQuad(
                        p00[0], p00[1], p00[2],
                        p10[0], p10[1], p10[2],
                        p11[0], p11[1], p11[2],
                        p01[0], p01[1], p01[2],
                        col,
                    )
                }
            }
        }
    }

    /** Connects two equal-length closed 3D rings (used for sculpted racing shells & athletic torsos). */
    fun addLoftRings(ring0: Array<FloatArray>, ring1: Array<FloatArray>, color: ColorRgb) {
        val n = ring0.size
        for (i in 0 until n) {
            val j = (i + 1) % n
            val a0 = ring0[i]; val a1 = ring0[j]
            val b0 = ring1[i]; val b1 = ring1[j]
            addQuad(
                a0[0], a0[1], a0[2],
                a1[0], a1[1], a1[2],
                b1[0], b1[1], b1[2],
                b0[0], b0[1], b0[2],
                color,
            )
        }
    }

    /**
     * Smooth-shaded loft between two rings with radial outward vertex normals (gives sleek
     * stylized organic shading on the hero rower's torso, neck, and shoulders while keeping
     * mountains crisp flat-shaded!).
     */
    fun addSmoothLoftRings(
        ring0: Array<FloatArray>,
        c0x: Float, c0y: Float, c0z: Float,
        ring1: Array<FloatArray>,
        c1x: Float, c1y: Float, c1z: Float,
        color0: ColorRgb,
        color1: ColorRgb = color0,
    ) {
        val n = ring0.size
        fun norm(p: FloatArray, cx: Float, cy: Float, cz: Float): FloatArray {
            var nx = p[0] - cx
            var ny = (p[1] - cy) * 0.25f
            var nz = p[2] - cz
            val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            nx /= l; ny /= l; nz /= l
            return floatArrayOf(nx, ny, nz)
        }
        for (i in 0 until n) {
            val j = (i + 1) % n
            val a0 = ring0[i]; val a1 = ring0[j]
            val b0 = ring1[i]; val b1 = ring1[j]
            val na0 = norm(a0, c0x, c0y, c0z); val na1 = norm(a1, c0x, c0y, c0z)
            val nb0 = norm(b0, c1x, c1y, c1z); val nb1 = norm(b1, c1x, c1y, c1z)
            putVertex(a0[0], a0[1], a0[2], na0[0], na0[1], na0[2], color0.r, color0.g, color0.b)
            putVertex(a1[0], a1[1], a1[2], na1[0], na1[1], na1[2], color0.r, color0.g, color0.b)
            putVertex(b1[0], b1[1], b1[2], nb1[0], nb1[1], nb1[2], color1.r, color1.g, color1.b)

            putVertex(a0[0], a0[1], a0[2], na0[0], na0[1], na0[2], color0.r, color0.g, color0.b)
            putVertex(b1[0], b1[1], b1[2], nb1[0], nb1[1], nb1[2], color1.r, color1.g, color1.b)
            putVertex(b0[0], b0[1], b0[2], nb0[0], nb0[1], nb0[2], color1.r, color1.g, color1.b)
        }
    }

    /** Smooth-shaded ellipsoid (or latitude band) with analytic surface normals. */
    fun addSmoothEllipsoid(
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        latSteps: Int,
        lonSteps: Int,
        topColor: ColorRgb,
        bottomColor: ColorRgb = topColor,
        phiMin: Float = (-0.5 * PI).toFloat(),
        phiMax: Float = (0.5 * PI).toFloat(),
        colorFn: ((phi: Float, theta: Float) -> ColorRgb)? = null,
    ) {
        val southPole = phiMin <= (-0.495 * PI).toFloat()
        val northPole = phiMax >= (0.495 * PI).toFloat()
        fun vert(lat: Int, lon: Int): FloatArray {
            val phi = phiMin + (phiMax - phiMin) * (lat.toFloat() / latSteps)
            val theta = (2.0 * PI * (lon % lonSteps).toDouble() / lonSteps).toFloat()
            val cPhi = cos(phi); val sPhi = sin(phi)
            val cTh = cos(theta); val sTh = sin(theta)
            val px = cx + cPhi * cTh * rx
            val py = cy + sPhi * ry
            val pz = cz + cPhi * sTh * rz
            var nx = cPhi * cTh / rx.coerceAtLeast(1e-4f)
            var ny = sPhi / ry.coerceAtLeast(1e-4f)
            var nz = cPhi * sTh / rz.coerceAtLeast(1e-4f)
            val l = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
            nx /= l; ny /= l; nz /= l
            val col = colorFn?.invoke(phi, theta) ?: run {
                val t = (lat.toFloat() / latSteps).coerceIn(0f, 1f)
                ColorRgb(
                    bottomColor.r + (topColor.r - bottomColor.r) * t,
                    bottomColor.g + (topColor.g - bottomColor.g) * t,
                    bottomColor.b + (topColor.b - bottomColor.b) * t,
                )
            }
            return floatArrayOf(px, py, pz, nx, ny, nz, col.r, col.g, col.b)
        }
        fun emit(v: FloatArray) = putVertex(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8])

        for (lat in 0 until latSteps) {
            for (lon in 0 until lonSteps) {
                val p00 = vert(lat, lon)
                val p01 = vert(lat, lon + 1)
                val p10 = vert(lat + 1, lon)
                val p11 = vert(lat + 1, lon + 1)
                if (lat == 0 && southPole) {
                    emit(p00); emit(p10); emit(p11)
                } else if (lat == latSteps - 1 && northPole) {
                    emit(p00); emit(p10); emit(p01)
                } else {
                    emit(p00); emit(p10); emit(p11)
                    emit(p00); emit(p11); emit(p01)
                }
            }
        }
    }

    /** Smooth-shaded quad with per-vertex outward normals (ideal for curved singlet panels). */
    fun addSmoothQuad(
        x0: Float, y0: Float, z0: Float, nx0: Float, ny0: Float, nz0: Float,
        x1: Float, y1: Float, z1: Float, nx1: Float, ny1: Float, nz1: Float,
        x2: Float, y2: Float, z2: Float, nx2: Float, ny2: Float, nz2: Float,
        x3: Float, y3: Float, z3: Float, nx3: Float, ny3: Float, nz3: Float,
        color: ColorRgb,
    ) {
        putVertex(x0, y0, z0, nx0, ny0, nz0, color.r, color.g, color.b)
        putVertex(x1, y1, z1, nx1, ny1, nz1, color.r, color.g, color.b)
        putVertex(x2, y2, z2, nx2, ny2, nz2, color.r, color.g, color.b)

        putVertex(x0, y0, z0, nx0, ny0, nz0, color.r, color.g, color.b)
        putVertex(x2, y2, z2, nx2, ny2, nz2, color.r, color.g, color.b)
        putVertex(x3, y3, z3, nx3, ny3, nz3, color.r, color.g, color.b)
    }

    /** Smooth-shaded tapered 3D tube with radial normals (for sculpted muscular arms, neck & grips). */
    fun addSmoothTaperedTube(
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        r0: Float, r1: Float,
        sides: Int,
        color0: ColorRgb,
        color1: ColorRgb = color0,
    ) {
        val dx = x1 - x0; val dy = y1 - y0; val dz = z1 - z0
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-5f) return
        val ax = dx / len; val ay = dy / len; val az = dz / len
        val refX = if (abs(ay) < 0.9f) 0f else 1f
        val refY = if (abs(ay) < 0.9f) 1f else 0f
        var ux = -az * refY
        var uy = az * refX
        var uz = ax * refY - ay * refX
        val uLen = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-5f)
        ux /= uLen; uy /= uLen; uz /= uLen
        val vx = ay * uz - az * uy
        val vy = az * ux - ax * uz
        val vz = ax * uy - ay * ux

        val step = (2.0 * PI / sides).toFloat()
        for (i in 0 until sides) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val d0x = ux * c0 + vx * s0; val d0y = uy * c0 + vy * s0; val d0z = uz * c0 + vz * s0
            val d1x = ux * c1 + vx * s1; val d1y = uy * c1 + vy * s1; val d1z = uz * c1 + vz * s1

            val p00x = x0 + d0x * r0; val p00y = y0 + d0y * r0; val p00z = z0 + d0z * r0
            val p01x = x0 + d1x * r0; val p01y = y0 + d1y * r0; val p01z = z0 + d1z * r0
            val p10x = x1 + d0x * r1; val p10y = y1 + d0y * r1; val p10z = z1 + d0z * r1
            val p11x = x1 + d1x * r1; val p11y = y1 + d1y * r1; val p11z = z1 + d1z * r1

            putVertex(p00x, p00y, p00z, d0x, d0y, d0z, color0.r, color0.g, color0.b)
            putVertex(p01x, p01y, p01z, d1x, d1y, d1z, color0.r, color0.g, color0.b)
            putVertex(p11x, p11y, p11z, d1x, d1y, d1z, color1.r, color1.g, color1.b)

            putVertex(p00x, p00y, p00z, d0x, d0y, d0z, color0.r, color0.g, color0.b)
            putVertex(p11x, p11y, p11z, d1x, d1y, d1z, color1.r, color1.g, color1.b)
            putVertex(p10x, p10y, p10z, d0x, d0y, d0z, color1.r, color1.g, color1.b)
        }
    }

    fun appendTransformed(
        source: MeshData,
        tx: Float, ty: Float, tz: Float,
        scale: Float = 1f,
        yawRad: Float = 0f,
    ) {
        val cosY = cos(yawRad)
        val sinY = sin(yawRad)
        val src = source.vertices
        var i = 0
        while (i + 8 < src.size) {
            val px = src[i] * scale
            val py = src[i + 1] * scale
            val pz = src[i + 2] * scale
            val rx = px * cosY + pz * sinY + tx
            val ry = py + ty
            val rz = -px * sinY + pz * cosY + tz

            val nx = src[i + 3]
            val ny = src[i + 4]
            val nz = src[i + 5]
            val rnx = nx * cosY + nz * sinY
            val rnz = -nx * sinY + nz * cosY

            putVertex(rx, ry, rz, rnx, ny, rnz, src[i + 6], src[i + 7], src[i + 8])
            i += 9
        }
    }

    private fun putVertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float,
    ) {
        ensureCapacity(size + 9)
        data[size++] = x
        data[size++] = y
        data[size++] = z
        data[size++] = nx
        data[size++] = ny
        data[size++] = nz
        data[size++] = r
        data[size++] = g
        data[size++] = b
    }

    private fun ensureCapacity(needed: Int) {
        if (needed <= data.size) return
        var newCap = data.size * 2
        while (newCap < needed) newCap *= 2
        data = data.copyOf(newCap)
    }

    fun build(): MeshData = MeshData(data.copyOf(size))
}
