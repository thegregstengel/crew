package app.crewrower.render

import com.google.android.filament.Box
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.IndexBuffer
import com.google.android.filament.MaterialInstance
import com.google.android.filament.RenderableManager
import com.google.android.filament.Scene
import com.google.android.filament.VertexBuffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Uploads Crew's existing `MeshData` & `TexturedMeshData` into Google Filament GPU buffers
 * with exact tangent-space quaternions (`TANGENTS`), sRGB->linear vertex colors, and AABB bounds
 * so terrain, waterfalls, racing shell, riggers, oars & ghosts render with full PBR shadows!
 */
object FilamentMeshBridge {

    class UploadedRenderable(
        val entity: Int,
        val vertexBuffer: VertexBuffer,
        val indexBuffer: IndexBuffer,
    ) {
        fun destroy(engine: Engine, scene: Scene) {
            scene.removeEntity(entity)
            engine.destroyEntity(entity)
            engine.destroyVertexBuffer(vertexBuffer)
            engine.destroyIndexBuffer(indexBuffer)
            EntityManager.get().destroy(entity)
        }
    }

    /**
     * Uploads a colored low-poly `MeshData` (pos3 + norm3 + srgb3) into Filament with
     * `POSITION` (FLOAT3), `TANGENTS` (FLOAT4 quaternion), and `COLOR` (FLOAT4 linear RGBA).
     */
    fun uploadVertexLit(
        engine: Engine,
        scene: Scene,
        mesh: MeshData,
        material: MaterialInstance,
        castShadows: Boolean = true,
        receiveShadows: Boolean = true,
        culling: Boolean = true,
        addToScene: Boolean = true,
    ): UploadedRenderable? {
        val vCount = mesh.vertexCount
        if (vCount <= 0) return null
        val src = mesh.vertices

        val posBuf = ByteBuffer.allocateDirect(vCount * 3 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val tanBuf = ByteBuffer.allocateDirect(vCount * 4 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val colBuf = ByteBuffer.allocateDirect(vCount * 4 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

        var minX = Float.POSITIVE_INFINITY; var minY = Float.POSITIVE_INFINITY; var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY
        val qOut = FloatArray(4)

        for (i in 0 until vCount) {
            val o = i * 9
            val px = src[o]; val py = src[o + 1]; val pz = src[o + 2]
            val nx = src[o + 3]; val ny = src[o + 4]; val nz = src[o + 5]
            val cr = src[o + 6]; val cg = src[o + 7]; val cb = src[o + 8]

            if (px < minX) minX = px; if (px > maxX) maxX = px
            if (py < minY) minY = py; if (py > maxY) maxY = py
            if (pz < minZ) minZ = pz; if (pz > maxZ) maxZ = pz

            posBuf.put(px); posBuf.put(py); posBuf.put(pz)
            normalToTangentQuat(nx, ny, nz, qOut)
            tanBuf.put(qOut[0]); tanBuf.put(qOut[1]); tanBuf.put(qOut[2]); tanBuf.put(qOut[3])
            // Convert sRGB vertex colors -> linear space for accurate Filament ACES PBR lighting
            colBuf.put(srgbToLinear(cr))
            colBuf.put(srgbToLinear(cg))
            colBuf.put(srgbToLinear(cb))
            colBuf.put(1f)
        }
        posBuf.flip(); tanBuf.flip(); colBuf.flip()

        val vb = VertexBuffer.Builder()
            .bufferCount(3)
            .vertexCount(vCount)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 1, VertexBuffer.AttributeType.FLOAT4, 0, 16)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 2, VertexBuffer.AttributeType.FLOAT4, 0, 16)
            .build(engine)
        vb.setBufferAt(engine, 0, posBuf)
        vb.setBufferAt(engine, 1, tanBuf)
        vb.setBufferAt(engine, 2, colBuf)

        val ib = buildSequentialIndices(engine, vCount)
        val entity = EntityManager.get().create()
        val box = makeBox(minX, minY, minZ, maxX, maxY, maxZ)

        RenderableManager.Builder(1)
            .boundingBox(box)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, vCount)
            .material(0, material)
            .castShadows(castShadows)
            .receiveShadows(receiveShadows)
            .culling(culling)
            .build(engine, entity)

        if (addToScene) scene.addEntity(entity)
        return UploadedRenderable(entity, vb, ib)
    }

    /**
     * Uploads a river water `MeshData` (where `aNormal.xy` holds `(shore, rapids)` masks!) into
     * Filament with horizontal upward tangent frame `(1,0,0) x (0,0,-1) = (0,1,0)` for normal-mapped
     * ripples and `UV0 = (shore, rapids)`.
     */
    fun uploadWaterMesh(
        engine: Engine,
        scene: Scene,
        mesh: MeshData,
        material: MaterialInstance,
        addToScene: Boolean = true,
    ): UploadedRenderable? {
        val vCount = mesh.vertexCount
        if (vCount <= 0) return null
        val src = mesh.vertices

        val posBuf = ByteBuffer.allocateDirect(vCount * 3 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val tanBuf = ByteBuffer.allocateDirect(vCount * 4 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val colBuf = ByteBuffer.allocateDirect(vCount * 4 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val uvBuf = ByteBuffer.allocateDirect(vCount * 2 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

        var minX = Float.POSITIVE_INFINITY; var minY = Float.POSITIVE_INFINITY; var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY

        // Exact TBN quaternion rotating +Z -> +Y (T=(1,0,0), B=(0,0,-1), N=(0,1,0)): q = (-0.7071, 0, 0, 0.7071)
        val qx = -0.70710677f; val qy = 0f; val qz = 0f; val qw = 0.70710677f

        for (i in 0 until vCount) {
            val o = i * 9
            val px = src[o]; val py = src[o + 1]; val pz = src[o + 2]
            val shore = src[o + 3]; val rapids = src[o + 4]
            val cr = src[o + 6]; val cg = src[o + 7]; val cb = src[o + 8]

            if (px < minX) minX = px; if (px > maxX) maxX = px
            if (py < minY) minY = py; if (py > maxY) maxY = py
            if (pz < minZ) minZ = pz; if (pz > maxZ) maxZ = pz

            posBuf.put(px); posBuf.put(py); posBuf.put(pz)
            tanBuf.put(qx); tanBuf.put(qy); tanBuf.put(qz); tanBuf.put(qw)
            colBuf.put(srgbToLinear(cr))
            colBuf.put(srgbToLinear(cg))
            colBuf.put(srgbToLinear(cb))
            colBuf.put(1f)
            uvBuf.put(shore); uvBuf.put(rapids)
        }
        posBuf.flip(); tanBuf.flip(); colBuf.flip(); uvBuf.flip()

        val vb = VertexBuffer.Builder()
            .bufferCount(4)
            .vertexCount(vCount)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
            .attribute(VertexBuffer.VertexAttribute.TANGENTS, 1, VertexBuffer.AttributeType.FLOAT4, 0, 16)
            .attribute(VertexBuffer.VertexAttribute.COLOR, 2, VertexBuffer.AttributeType.FLOAT4, 0, 16)
            .attribute(VertexBuffer.VertexAttribute.UV0, 3, VertexBuffer.AttributeType.FLOAT2, 0, 8)
            .build(engine)
        vb.setBufferAt(engine, 0, posBuf)
        vb.setBufferAt(engine, 1, tanBuf)
        vb.setBufferAt(engine, 2, colBuf)
        vb.setBufferAt(engine, 3, uvBuf)

        val ib = buildSequentialIndices(engine, vCount)
        val entity = EntityManager.get().create()
        val box = makeBox(minX, minY - 0.5f, minZ, maxX, maxY + 0.5f, maxZ)

        RenderableManager.Builder(1)
            .boundingBox(box)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, vCount)
            .material(0, material)
            .castShadows(false)
            .receiveShadows(false)
            .culling(true)
            .build(engine, entity)

        if (addToScene) scene.addEntity(entity)
        return UploadedRenderable(entity, vb, ib)
    }

    /** Uploads a `TexturedMeshData` (pos3 + norm3 + uv2) for waterfalls & billowing mist plumes. */
    fun uploadTexturedUnlit(
        engine: Engine,
        scene: Scene,
        mesh: TexturedMeshData,
        material: MaterialInstance,
        priority: Int = 5,
        addToScene: Boolean = true,
    ): UploadedRenderable? {
        val vCount = mesh.vertexCount
        if (vCount <= 0) return null
        val src = mesh.vertices

        val posBuf = ByteBuffer.allocateDirect(vCount * 3 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        val uvBuf = ByteBuffer.allocateDirect(vCount * 2 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

        var minX = Float.POSITIVE_INFINITY; var minY = Float.POSITIVE_INFINITY; var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY; var maxY = Float.NEGATIVE_INFINITY; var maxZ = Float.NEGATIVE_INFINITY

        for (i in 0 until vCount) {
            val o = i * 8
            val px = src[o]; val py = src[o + 1]; val pz = src[o + 2]
            val u = src[o + 6]; val v = src[o + 7]

            if (px < minX) minX = px; if (px > maxX) maxX = px
            if (py < minY) minY = py; if (py > maxY) maxY = py
            if (pz < minZ) minZ = pz; if (pz > maxZ) maxZ = pz

            posBuf.put(px); posBuf.put(py); posBuf.put(pz)
            uvBuf.put(u); uvBuf.put(v)
        }
        posBuf.flip(); uvBuf.flip()

        val vb = VertexBuffer.Builder()
            .bufferCount(2)
            .vertexCount(vCount)
            .attribute(VertexBuffer.VertexAttribute.POSITION, 0, VertexBuffer.AttributeType.FLOAT3, 0, 12)
            .attribute(VertexBuffer.VertexAttribute.UV0, 1, VertexBuffer.AttributeType.FLOAT2, 0, 8)
            .build(engine)
        vb.setBufferAt(engine, 0, posBuf)
        vb.setBufferAt(engine, 1, uvBuf)

        val ib = buildSequentialIndices(engine, vCount)
        val entity = EntityManager.get().create()
        val box = makeBox(minX, minY, minZ, maxX, maxY, maxZ)

        RenderableManager.Builder(1)
            .boundingBox(box)
            .geometry(0, RenderableManager.PrimitiveType.TRIANGLES, vb, ib, 0, vCount)
            .material(0, material)
            .castShadows(false)
            .receiveShadows(false)
            .priority(priority)
            .culling(true)
            .build(engine, entity)

        if (addToScene) scene.addEntity(entity)
        return UploadedRenderable(entity, vb, ib)
    }

    private fun buildSequentialIndices(engine: Engine, count: Int): IndexBuffer {
        val useUint = count > 65535
        val ib = IndexBuffer.Builder()
            .indexCount(count)
            .bufferType(if (useUint) IndexBuffer.Builder.IndexType.UINT else IndexBuffer.Builder.IndexType.USHORT)
            .build(engine)
        if (useUint) {
            val buf = ByteBuffer.allocateDirect(count * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
            for (i in 0 until count) buf.put(i)
            buf.flip()
            ib.setBuffer(engine, buf)
        } else {
            val buf = ByteBuffer.allocateDirect(count * 2).order(ByteOrder.nativeOrder()).asShortBuffer()
            for (i in 0 until count) buf.put(i.toShort())
            buf.flip()
            ib.setBuffer(engine, buf)
        }
        return ib
    }

    private fun makeBox(minX: Float, minY: Float, minZ: Float, maxX: Float, maxY: Float, maxZ: Float): Box {
        val cx = (minX + maxX) * 0.5f
        val cy = (minY + maxY) * 0.5f
        val cz = (minZ + maxZ) * 0.5f
        val hx = max(0.05f, (maxX - minX) * 0.5f)
        val hy = max(0.05f, (maxY - minY) * 0.5f)
        val hz = max(0.05f, (maxZ - minZ) * 0.5f)
        return Box(cx, cy, cz, hx, hy, hz)
    }

    private fun srgbToLinear(c: Float): Float = c.coerceIn(0f, 1f).pow(2.2f)

    /** Converts a unit surface normal N into an orthonormal TBN quaternion (qx, qy, qz, qw) for Filament. */
    private fun normalToTangentQuat(nxIn: Float, nyIn: Float, nzIn: Float, out: FloatArray) {
        val nLen = sqrt(nxIn * nxIn + nyIn * nyIn + nzIn * nzIn)
        val nx: Float; val ny: Float; val nz: Float
        if (nLen > 1e-6f) {
            nx = nxIn / nLen; ny = nyIn / nLen; nz = nzIn / nLen
        } else {
            nx = 0f; ny = 1f; nz = 0f
        }
        val rx = if (abs(ny) < 0.9f) 0f else 1f
        val ry = if (abs(ny) < 0.9f) 1f else 0f
        val rz = 0f
        // T = norm(cross(ref, N))
        var tx = ry * nz - rz * ny
        var ty = rz * nx - rx * nz
        var tz = rx * ny - ry * nx
        val tLen = sqrt(tx * tx + ty * ty + tz * tz).coerceAtLeast(1e-6f)
        tx /= tLen; ty /= tLen; tz /= tLen
        // B = cross(N, T)
        val bx = ny * tz - nz * ty
        val by = nz * tx - nx * tz
        val bz = nx * ty - ny * tx

        // Rotation matrix columns [T, B, N] -> quaternion
        val m00 = tx; val m01 = bx; val m02 = nx
        val m10 = ty; val m11 = by; val m12 = ny
        val m20 = tz; val m21 = bz; val m22 = nz
        val trace = m00 + m11 + m22
        var qx: Float; var qy: Float; var qz: Float; var qw: Float
        if (trace > 0f) {
            val s = sqrt(trace + 1f) * 2f
            qw = 0.25f * s
            qx = (m21 - m12) / s
            qy = (m02 - m20) / s
            qz = (m10 - m01) / s
        } else if (m00 > m11 && m00 > m22) {
            val s = sqrt(1f + m00 - m11 - m22) * 2f
            qw = (m21 - m12) / s
            qx = 0.25f * s
            qy = (m01 + m10) / s
            qz = (m02 + m20) / s
        } else if (m11 > m22) {
            val s = sqrt(1f + m11 - m00 - m22) * 2f
            qw = (m02 - m20) / s
            qx = (m01 + m10) / s
            qy = 0.25f * s
            qz = (m12 + m21) / s
        } else {
            val s = sqrt(1f + m22 - m00 - m11) * 2f
            qw = (m10 - m01) / s
            qx = (m02 + m20) / s
            qy = (m12 + m21) / s
            qz = 0.25f * s
        }
        val ql = sqrt(qx * qx + qy * qy + qz * qz + qw * qw).coerceAtLeast(1e-6f)
        out[0] = qx / ql; out[1] = qy / ql; out[2] = qz / ql; out[3] = qw / ql
    }
}
