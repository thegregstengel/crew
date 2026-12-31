package app.crewrower.render

import android.opengl.GLES30
import app.crewrower.waterway.ColorRgb
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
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

/** Convenient builder for assembling flat-shaded low-poly geometry. */
class MeshBuilder(initialCapacity: Int = 1024) {
    private var data = FloatArray(initialCapacity)
    private var size = 0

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
        // Front (+Z), Back (-Z), Left (-X), Right (+X), Top (+Y), Bottom (-Y)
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
        val step = (2.0 * Math.PI / sides).toFloat()
        for (i in 0 until sides) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val x0 = cx + kotlin.math.cos(a0) * radius
            val z0 = cz + kotlin.math.sin(a0) * radius
            val x1 = cx + kotlin.math.cos(a1) * radius
            val z1 = cz + kotlin.math.sin(a1) * radius
            addTriangle(x1, baseY, z1, x0, baseY, z0, cx, tipY, cz, color)
        }
    }

    fun addCylinder(
        cx: Float, y0: Float, cz: Float,
        rBottom: Float, rTop: Float, height: Float,
        sides: Int,
        color: ColorRgb,
    ) {
        val y1 = y0 + height
        val step = (2.0 * Math.PI / sides).toFloat()
        for (i in 0 until sides) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = kotlin.math.cos(a0); val s0 = kotlin.math.sin(a0)
            val c1 = kotlin.math.cos(a1); val s1 = kotlin.math.sin(a1)
            addQuad(
                cx + c1 * rBottom, y0, cz + s1 * rBottom,
                cx + c0 * rBottom, y0, cz + s0 * rBottom,
                cx + c0 * rTop, y1, cz + s0 * rTop,
                cx + c1 * rTop, y1, cz + s1 * rTop,
                color,
            )
        }
    }

    fun appendTransformed(
        source: MeshData,
        tx: Float, ty: Float, tz: Float,
        scale: Float = 1f,
        yawRad: Float = 0f,
    ) {
        val cosY = kotlin.math.cos(yawRad)
        val sinY = kotlin.math.sin(yawRad)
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
