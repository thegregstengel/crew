package app.crewrower.render

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class GlbLoaderTest {

    @Test
    fun parsesMinimalBinaryGltfTriangle() {
        val binBuf = ByteBuffer.allocate(36).order(ByteOrder.LITTLE_ENDIAN).apply {
            putFloat(0f); putFloat(0f); putFloat(0f)
            putFloat(1f); putFloat(0f); putFloat(0f)
            putFloat(0f); putFloat(1f); putFloat(0f)
        }.array()

        var jsonBytes = """
            {"asset":{"version":"2.0"},"buffers":[{"byteLength":36}],"bufferViews":[{"buffer":0,"byteOffset":0,"byteLength":36}],"accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3"}],"materials":[{"pbrMetallicRoughness":{"baseColorFactor":[0.2,0.8,0.9,1.0]}}],"meshes":[{"primitives":[{"attributes":{"POSITION":0},"material":0}]}]}
        """.trimIndent().toByteArray(Charsets.UTF_8)
        while (jsonBytes.size % 4 != 0) jsonBytes += 0x20.toByte()

        val totalLen = 12 + 8 + jsonBytes.size + 8 + binBuf.size
        val glb = ByteBuffer.allocate(totalLen).order(ByteOrder.LITTLE_ENDIAN).apply {
            putInt(0x46546C67) // glTF
            putInt(2)
            putInt(totalLen)
            putInt(jsonBytes.size)
            putInt(0x4E4F534A) // JSON
            put(jsonBytes)
            putInt(binBuf.size)
            putInt(0x004E4942) // BIN
            put(binBuf)
        }.array()

        val mesh = GlbLoader.parse(glb)
        assertNotNull(mesh)
        assertEquals(3, mesh!!.vertexCount)
        // Normal of CCW triangle in XY plane points along +Z
        assertEquals(1f, mesh.vertices[5], 0.01f)
    }
}
