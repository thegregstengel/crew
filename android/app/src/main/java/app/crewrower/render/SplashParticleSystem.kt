package app.crewrower.render

import android.opengl.GLES30
import app.crewrower.waterway.ColorRgb
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Zero-GC low-poly 3D splash/spray particle pool for oar-blade entry splashes,
 * drive spray, bow wave droplets, and rapids mist. Renders all active low-poly
 * diamond droplets in a single dynamic VBO draw call.
 */
class SplashParticleSystem(private val maxParticles: Int = 140) {
    private val active = BooleanArray(maxParticles)
    private val px = FloatArray(maxParticles)
    private val py = FloatArray(maxParticles)
    private val pz = FloatArray(maxParticles)
    private val vx = FloatArray(maxParticles)
    private val vy = FloatArray(maxParticles)
    private val vz = FloatArray(maxParticles)
    private val life = FloatArray(maxParticles)
    private val maxLife = FloatArray(maxParticles)
    private val baseSize = FloatArray(maxParticles)
    private val cr = FloatArray(maxParticles)
    private val cg = FloatArray(maxParticles)
    private val cb = FloatArray(maxParticles)

    private var cursor = 0
    private val rng = Random(42)

    // Each droplet is a crisp 4-triangle low-poly tetrahedron (12 vertices * 9 floats)
    private val maxVerts = maxParticles * 12
    private val cpuVerts = FloatArray(maxVerts * MeshData.FLOATS_PER_VERTEX)
    private var gpuBuf: FloatBuffer? = null
    private var vboId = 0
    var activeCount: Int = 0
        private set

    fun initGpu() {
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        vboId = ids[0]
        gpuBuf = ByteBuffer.allocateDirect(cpuVerts.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, cpuVerts.size * 4, null, GLES30.GL_DYNAMIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun spawnBurst(
        x: Float,
        y: Float,
        z: Float,
        count: Int,
        spreadSpeed: Float,
        upSpeed: Float,
        color: ColorRgb,
        size: Float = 0.14f,
    ) {
        for (i in 0 until count) {
            val idx = cursor
            cursor = (cursor + 1) % maxParticles
            val angle = rng.nextFloat() * (2f * Math.PI.toFloat())
            val spd = spreadSpeed * (0.4f + rng.nextFloat() * 0.8f)
            active[idx] = true
            px[idx] = x + (rng.nextFloat() - 0.5f) * 0.25f
            py[idx] = y + rng.nextFloat() * 0.12f
            pz[idx] = z + (rng.nextFloat() - 0.5f) * 0.25f
            vx[idx] = cos(angle) * spd
            vy[idx] = upSpeed * (0.55f + rng.nextFloat() * 0.75f)
            vz[idx] = sin(angle) * spd
            val ml = 0.42f + rng.nextFloat() * 0.45f
            maxLife[idx] = ml
            life[idx] = ml
            baseSize[idx] = size * (0.7f + rng.nextFloat() * 0.65f)
            cr[idx] = color.r
            cg[idx] = color.g
            cb[idx] = color.b
        }
    }

    fun update(dtSec: Float) {
        val dt = dtSec.coerceIn(0.001f, 0.05f)
        var count = 0
        for (i in 0 until maxParticles) {
            if (!active[i]) continue
            life[i] -= dt
            if (life[i] <= 0f || py[i] < -0.35f) {
                active[i] = false
                continue
            }
            vy[i] -= 9.8f * dt
            vx[i] *= (1f - 1.2f * dt)
            vz[i] *= (1f - 1.2f * dt)
            px[i] += vx[i] * dt
            py[i] += vy[i] * dt
            pz[i] += vz[i] * dt
            count++
        }
        activeCount = count
    }

    fun uploadAndDraw() {
        if (vboId == 0 || activeCount == 0) return
        val vertCount = buildVertexArray()
        if (vertCount == 0) return

        val buf = gpuBuf ?: return
        buf.clear()
        buf.put(cpuVerts, 0, vertCount * MeshData.FLOATS_PER_VERTEX)
        buf.flip()

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, vertCount * MeshData.STRIDE_BYTES, buf)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, MeshData.STRIDE_BYTES, 24)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertCount)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    internal fun buildVertexArray(): Int {
        var f = 0
        var verts = 0
        for (i in 0 until maxParticles) {
            if (!active[i]) continue
            val t = (life[i] / maxLife[i]).coerceIn(0f, 1f)
            val s = baseSize[i] * (0.35f + 0.65f * t)
            val x = px[i]; val y = py[i]; val z = pz[i]
            val r = cr[i]; val g = cg[i]; val b = cb[i]

            // 4-face tetrahedron droplet
            val ax = x; val ay = y + s; val az = z
            val bx = x - s; val by = y - s * 0.5f; val bz = z + s * 0.7f
            val cx = x + s; val cy = y - s * 0.5f; val cz = z + s * 0.7f
            val dx = x; val dy = y - s * 0.5f; val dz = z - s

            f = putTri(f, ax, ay, az, bx, by, bz, cx, cy, cz, 0f, 0.5f, 0.86f, r, g, b)
            f = putTri(f, ax, ay, az, cx, cy, cz, dx, dy, dz, 0.8f, 0.5f, -0.3f, r, g, b)
            f = putTri(f, ax, ay, az, dx, dy, dz, bx, by, bz, -0.8f, 0.5f, -0.3f, r, g, b)
            f = putTri(f, bx, by, bz, dx, dy, dz, cx, cy, cz, 0f, -1f, 0f, r, g, b)
            verts += 12
        }
        return verts
    }

    private fun putTri(
        start: Int,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float,
    ): Int {
        var o = start
        cpuVerts[o++] = x0; cpuVerts[o++] = y0; cpuVerts[o++] = z0
        cpuVerts[o++] = nx; cpuVerts[o++] = ny; cpuVerts[o++] = nz
        cpuVerts[o++] = r; cpuVerts[o++] = g; cpuVerts[o++] = b

        cpuVerts[o++] = x1; cpuVerts[o++] = y1; cpuVerts[o++] = z1
        cpuVerts[o++] = nx; cpuVerts[o++] = ny; cpuVerts[o++] = nz
        cpuVerts[o++] = r; cpuVerts[o++] = g; cpuVerts[o++] = b

        cpuVerts[o++] = x2; cpuVerts[o++] = y2; cpuVerts[o++] = z2
        cpuVerts[o++] = nx; cpuVerts[o++] = ny; cpuVerts[o++] = nz
        cpuVerts[o++] = r; cpuVerts[o++] = g; cpuVerts[o++] = b
        return o
    }
}
