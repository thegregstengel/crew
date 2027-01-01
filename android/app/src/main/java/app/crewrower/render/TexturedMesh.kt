package app.crewrower.render

import android.opengl.GLES30
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interleaved UV-mapped textured mesh: 8 floats per vertex (pos xyz, normal xyz, uv st).
 * Used for the baked-AO UV-mapped hero rower torso, silky alpha-blended waterfall curtains,
 * billowing mist plumes, and imported Wavefront `.obj` models.
 */
class TexturedMeshData(val vertices: FloatArray) {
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
        const val FLOATS_PER_VERTEX = 8
        const val STRIDE_BYTES = FLOATS_PER_VERTEX * 4
    }
}

class TexturedGpuMesh(val vboId: Int, val vertexCount: Int) {
    fun draw() {
        if (vertexCount <= 0 || vboId == 0) return
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vboId)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, TexturedMeshData.STRIDE_BYTES, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, TexturedMeshData.STRIDE_BYTES, 12)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 2, GLES30.GL_FLOAT, false, TexturedMeshData.STRIDE_BYTES, 24)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, vertexCount)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
    }

    fun release() {
        if (vboId != 0) GLES30.glDeleteBuffers(1, intArrayOf(vboId), 0)
    }

    companion object {
        fun upload(mesh: TexturedMeshData): TexturedGpuMesh {
            if (mesh.vertexCount == 0) return TexturedGpuMesh(0, 0)
            val ids = IntArray(1)
            GLES30.glGenBuffers(1, ids, 0)
            val vbo = ids[0]
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
            val buf = mesh.toFloatBuffer()
            GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.vertices.size * 4, buf, GLES30.GL_STATIC_DRAW)
            GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
            return TexturedGpuMesh(vbo, mesh.vertexCount)
        }
    }
}

class TexturedMeshBuilder(initialCapacity: Int = 1024) {
    private var data = FloatArray(initialCapacity)
    private var size = 0

    fun addFlatTriangle(
        x0: Float, y0: Float, z0: Float, u0: Float, v0: Float,
        x1: Float, y1: Float, z1: Float, u1: Float, v1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, v2: Float,
    ) {
        val ux = x1 - x0; val uy = y1 - y0; val uz = z1 - z0
        val vx = x2 - x0; val vy = y2 - y0; val vz = z2 - z0
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
        nx /= len; ny /= len; nz /= len
        put(x0, y0, z0, nx, ny, nz, u0, v0)
        put(x1, y1, z1, nx, ny, nz, u1, v1)
        put(x2, y2, z2, nx, ny, nz, u2, v2)
    }

    fun addFlatQuad(
        x0: Float, y0: Float, z0: Float, u0: Float, v0: Float,
        x1: Float, y1: Float, z1: Float, u1: Float, v1: Float,
        x2: Float, y2: Float, z2: Float, u2: Float, v2: Float,
        x3: Float, y3: Float, z3: Float, u3: Float, v3: Float,
    ) {
        addFlatTriangle(x0, y0, z0, u0, v0, x1, y1, z1, u1, v1, x2, y2, z2, u2, v2)
        addFlatTriangle(x0, y0, z0, u0, v0, x2, y2, z2, u2, v2, x3, y3, z3, u3, v3)
    }

    fun putVertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        u: Float, v: Float,
    ) = put(x, y, z, nx, ny, nz, u, v)

    fun appendTransformed(
        source: TexturedMeshData,
        tx: Float, ty: Float, tz: Float,
        scale: Float = 1f,
        yawRad: Float = 0f,
    ) {
        val cosY = cos(yawRad)
        val sinY = sin(yawRad)
        val src = source.vertices
        var i = 0
        while (i + 7 < src.size) {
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

            put(rx, ry, rz, rnx, ny, rnz, src[i + 6], src[i + 7])
            i += 8
        }
    }

    private fun put(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float, u: Float, v: Float) {
        if (size + 8 > data.size) {
            var newCap = data.size * 2
            while (newCap < size + 8) newCap *= 2
            data = data.copyOf(newCap)
        }
        data[size++] = x; data[size++] = y; data[size++] = z
        data[size++] = nx; data[size++] = ny; data[size++] = nz
        data[size++] = u; data[size++] = v
    }

    fun build(): TexturedMeshData = TexturedMeshData(data.copyOf(size))
}

/** Lightweight Wavefront `.obj` loader for UV-mapped external 3D models (Blender / studio assets). */
object ObjLoader {
    fun loadTextured(stream: InputStream): TexturedMeshData {
        val positions = ArrayList<FloatArray>()
        val uvs = ArrayList<FloatArray>()
        val normals = ArrayList<FloatArray>()
        val builder = TexturedMeshBuilder(4096)
        BufferedReader(InputStreamReader(stream)).useLines { lines ->
            for (raw in lines) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                val parts = line.split(Regex("\\s+"))
                when (parts[0]) {
                    "v" -> if (parts.size >= 4) positions.add(floatArrayOf(parts[1].toFloat(), parts[2].toFloat(), parts[3].toFloat()))
                    "vt" -> if (parts.size >= 3) uvs.add(floatArrayOf(parts[1].toFloat(), 1f - parts[2].toFloat()))
                    "vn" -> if (parts.size >= 4) normals.add(floatArrayOf(parts[1].toFloat(), parts[2].toFloat(), parts[3].toFloat()))
                    "f" -> if (parts.size >= 4) {
                        fun parseIdx(token: String): IntArray {
                            val segs = token.split("/")
                            val vi = segs[0].toInt() - 1
                            val ti = segs.getOrNull(1)?.takeIf { it.isNotEmpty() }?.toInt()?.minus(1) ?: -1
                            val ni = segs.getOrNull(2)?.takeIf { it.isNotEmpty() }?.toInt()?.minus(1) ?: -1
                            return intArrayOf(vi, ti, ni)
                        }
                        val v0 = parseIdx(parts[1])
                        for (i in 2 until parts.size - 1) {
                            val v1 = parseIdx(parts[i])
                            val v2 = parseIdx(parts[i + 1])
                            val p0 = positions[v0[0]]; val p1 = positions[v1[0]]; val p2 = positions[v2[0]]
                            val t0 = if (v0[1] in uvs.indices) uvs[v0[1]] else floatArrayOf(0f, 0f)
                            val t1 = if (v1[1] in uvs.indices) uvs[v1[1]] else floatArrayOf(0f, 0f)
                            val t2 = if (v2[1] in uvs.indices) uvs[v2[1]] else floatArrayOf(0f, 0f)
                            if (v0[2] in normals.indices && v1[2] in normals.indices && v2[2] in normals.indices) {
                                val n0 = normals[v0[2]]; val n1 = normals[v1[2]]; val n2 = normals[v2[2]]
                                builder.putVertex(p0[0], p0[1], p0[2], n0[0], n0[1], n0[2], t0[0], t0[1])
                                builder.putVertex(p1[0], p1[1], p1[2], n1[0], n1[1], n1[2], t1[0], t1[1])
                                builder.putVertex(p2[0], p2[1], p2[2], n2[0], n2[1], n2[2], t2[0], t2[1])
                            } else {
                                builder.addFlatTriangle(
                                    p0[0], p0[1], p0[2], t0[0], t0[1],
                                    p1[0], p1[1], p1[2], t1[0], t1[1],
                                    p2[0], p2[1], p2[2], t2[0], t2[1],
                                )
                            }
                        }
                    }
                }
            }
        }
        return builder.build()
    }
}
