package app.crewrower.render

import app.crewrower.waterway.ColorRgb
import org.json.JSONObject
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Lightweight, zero-dependency binary glTF 2.0 (`.glb`) loader for custom low-poly
 * landmarks shipped inside community `.waterway` packs.
 *
 * Reads triangle primitives (`POSITION`, optional `COLOR_0`, material `baseColorFactor`),
 * flattens into crisp faceted triangles, and honors triangle indices (UNSIGNED_SHORT /
 * UNSIGNED_INT / UNSIGNED_BYTE).
 */
object GlbLoader {
    private const val MAGIC_GLTF = 0x46546C67 // "glTF"
    private const val CHUNK_JSON = 0x4E4F534A // "JSON"
    private const val CHUNK_BIN = 0x004E4942  // "BIN\0"

    fun load(stream: InputStream, fallbackColor: ColorRgb = ColorRgb(0.75f, 0.75f, 0.75f)): MeshData? {
        val bytes = stream.readBytes()
        return parse(bytes, fallbackColor)
    }

    fun parse(bytes: ByteArray, fallbackColor: ColorRgb = ColorRgb(0.75f, 0.75f, 0.75f)): MeshData? {
        if (bytes.size < 20) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.int
        val version = buf.int
        val totalLength = buf.int
        if (magic != MAGIC_GLTF || version != 2 || totalLength > bytes.size) return null

        var jsonText: String? = null
        var binOffset = -1
        var binLength = 0

        while (buf.remaining() >= 8) {
            val chunkLen = buf.int
            val chunkType = buf.int
            if (chunkLen < 0 || chunkLen > buf.remaining()) break
            val startPos = buf.position()
            when (chunkType) {
                CHUNK_JSON -> jsonText = String(bytes, startPos, chunkLen, Charsets.UTF_8)
                CHUNK_BIN -> {
                    binOffset = startPos
                    binLength = chunkLen
                }
            }
            buf.position(startPos + chunkLen)
        }

        val jsonStr = jsonText ?: return null
        if (binOffset < 0 || binLength <= 0) return null

        val root = JSONObject(jsonStr)
        val meshes = root.optJSONArray("meshes") ?: return null
        val accessors = root.optJSONArray("accessors") ?: return null
        val bufferViews = root.optJSONArray("bufferViews") ?: return null
        val materials = root.optJSONArray("materials")

        val builder = MeshBuilder(2048)

        for (m in 0 until meshes.length()) {
            val primitives = meshes.getJSONObject(m).optJSONArray("primitives") ?: continue
            for (p in 0 until primitives.length()) {
                val prim = primitives.getJSONObject(p)
                val mode = prim.optInt("mode", 4) // 4 = TRIANGLES
                if (mode != 4) continue
                val attrs = prim.optJSONObject("attributes") ?: continue
                val posAccIdx = attrs.optInt("POSITION", -1)
                if (posAccIdx < 0) continue

                val positions = readFloatVec3(bytes, binOffset, accessors.getJSONObject(posAccIdx), bufferViews)
                    ?: continue

                val matColor = prim.optInt("material", -1).takeIf { it >= 0 && materials != null && it < materials.length() }
                    ?.let { idx ->
                        val pbr = materials!!.getJSONObject(idx).optJSONObject("pbrMetallicRoughness")
                        val factor = pbr?.optJSONArray("baseColorFactor")
                        if (factor != null && factor.length() >= 3) {
                            ColorRgb(
                                factor.getDouble(0).toFloat().coerceIn(0f, 1f),
                                factor.getDouble(1).toFloat().coerceIn(0f, 1f),
                                factor.getDouble(2).toFloat().coerceIn(0f, 1f),
                            )
                        } else {
                            null
                        }
                    } ?: fallbackColor

                val indices = prim.optInt("indices", -1).takeIf { it >= 0 }?.let { idx ->
                    readIndices(bytes, binOffset, accessors.getJSONObject(idx), bufferViews)
                }

                if (indices != null) {
                    var i = 0
                    while (i + 2 < indices.size) {
                        val i0 = indices[i] * 3
                        val i1 = indices[i + 1] * 3
                        val i2 = indices[i + 2] * 3
                        if (i0 + 2 < positions.size && i1 + 2 < positions.size && i2 + 2 < positions.size) {
                            builder.addTriangle(
                                positions[i0], positions[i0 + 1], positions[i0 + 2],
                                positions[i1], positions[i1 + 1], positions[i1 + 2],
                                positions[i2], positions[i2 + 1], positions[i2 + 2],
                                matColor,
                            )
                        }
                        i += 3
                    }
                } else {
                    var i = 0
                    while (i + 8 < positions.size) {
                        builder.addTriangle(
                            positions[i], positions[i + 1], positions[i + 2],
                            positions[i + 3], positions[i + 4], positions[i + 5],
                            positions[i + 6], positions[i + 7], positions[i + 8],
                            matColor,
                        )
                        i += 9
                    }
                }
            }
        }
        val mesh = builder.build()
        return mesh.takeIf { it.vertexCount > 0 }
    }

    private fun readFloatVec3(
        bytes: ByteArray,
        binOffset: Int,
        accessor: JSONObject,
        bufferViews: org.json.JSONArray,
    ): FloatArray? {
        if (accessor.optInt("componentType") != 5126) return null // FLOAT
        val viewIdx = accessor.optInt("bufferView", -1)
        if (viewIdx < 0) return null
        val view = bufferViews.getJSONObject(viewIdx)
        val count = accessor.optInt("count", 0)
        val stride = view.optInt("byteStride", 12).coerceAtLeast(12)
        val base = binOffset + view.optInt("byteOffset", 0) + accessor.optInt("byteOffset", 0)
        if (base < 0 || base + (count - 1).coerceAtLeast(0) * stride + 12 > bytes.size) return null

        val out = FloatArray(count * 3)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) {
            val pos = base + i * stride
            out[i * 3] = bb.getFloat(pos)
            out[i * 3 + 1] = bb.getFloat(pos + 4)
            out[i * 3 + 2] = bb.getFloat(pos + 8)
        }
        return out
    }

    private fun readIndices(
        bytes: ByteArray,
        binOffset: Int,
        accessor: JSONObject,
        bufferViews: org.json.JSONArray,
    ): IntArray? {
        val compType = accessor.optInt("componentType")
        val elemBytes = when (compType) {
            5121 -> 1 // UNSIGNED_BYTE
            5123 -> 2 // UNSIGNED_SHORT
            5125 -> 4 // UNSIGNED_INT
            else -> return null
        }
        val viewIdx = accessor.optInt("bufferView", -1)
        if (viewIdx < 0) return null
        val view = bufferViews.getJSONObject(viewIdx)
        val count = accessor.optInt("count", 0)
        val base = binOffset + view.optInt("byteOffset", 0) + accessor.optInt("byteOffset", 0)
        if (base < 0 || base + count * elemBytes > bytes.size) return null

        val out = IntArray(count)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) {
            val pos = base + i * elemBytes
            out[i] = when (compType) {
                5121 -> bytes[pos].toInt() and 0xFF
                5123 -> bb.getShort(pos).toInt() and 0xFFFF
                else -> bb.getInt(pos)
            }
        }
        return out
    }
}
