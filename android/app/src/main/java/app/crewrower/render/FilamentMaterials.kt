package app.crewrower.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import app.crewrower.waterway.WaterwayPack
import com.google.android.filament.Engine
import com.google.android.filament.IndirectLight
import com.google.android.filament.Material
import com.google.android.filament.Skybox
import com.google.android.filament.Texture
import com.google.android.filament.TextureSampler
import com.google.android.filament.android.TextureHelper
import java.nio.ByteBuffer
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Loads precompiled Google Filament `.filamat` PBR/FX materials (built via `matc` in CI for
 * instant <10ms startup and lean APK size), builds the procedural alpine Skybox + IBL cubemap,
 * and uploads 2D PNG textures to Filament GPU handles.
 */
object FilamentMaterials {
    private const val TAG = "FilamentMaterials"

    data class MaterialSet(
        val vertexLit: Material,
        val water: Material,
        val waterfall: Material,
        val mist: Material,
        val ghost: Material,
    ) {
        fun destroy(engine: Engine) {
            engine.destroyMaterial(vertexLit)
            engine.destroyMaterial(water)
            engine.destroyMaterial(waterfall)
            engine.destroyMaterial(mist)
            engine.destroyMaterial(ghost)
        }
    }

    data class AlpineEnvironment(
        val skyCubemap: Texture,
        val iblCubemap: Texture,
        val skybox: Skybox,
        val indirectLight: IndirectLight,
    ) {
        fun destroy(engine: Engine) {
            engine.destroyIndirectLight(indirectLight)
            engine.destroySkybox(skybox)
            engine.destroyTexture(iblCubemap)
            engine.destroyTexture(skyCubemap)
        }
    }

    fun loadAll(context: Context, engine: Engine): MaterialSet = MaterialSet(
        vertexLit = loadMaterial(context, engine, "materials/vertex_lit.filamat"),
        water = loadMaterial(context, engine, "materials/water.filamat"),
        waterfall = loadMaterial(context, engine, "materials/waterfall.filamat"),
        mist = loadMaterial(context, engine, "materials/mist.filamat"),
        ghost = loadMaterial(context, engine, "materials/ghost.filamat"),
    )

    private fun loadMaterial(context: Context, engine: Engine, assetPath: String): Material {
        val bytes = context.assets.open(assetPath).use { it.readBytes() }
        val buf = ByteBuffer.allocateDirect(bytes.size).apply {
            put(bytes)
            flip()
        }
        return Material.Builder()
            .payload(buf, buf.remaining())
            .build(engine)
    }

    /**
     * Generates BOTH:
     * 1. Crisp luminous alpine Skybox cubemap (glacial azure zenith -> sunlit misty horizon)
     * 2. Deep fjord-tuned IBL reflection cubemap (rich sky above + deep emerald-pine cliff reflection
     *    band near the horizon so grazing PBR water stays vivid emerald-turquoise, zero silver washout!)
     */
    fun createAlpineSkyAndIbl(engine: Engine, pack: WaterwayPack): AlpineEnvironment {
        val baseSize = 64
        val levels = 7 // 64 -> 32 -> 16 -> 8 -> 4 -> 2 -> 1 (GPU-generated via generateMipmaps!)

        fun buildCubemap(isIbl: Boolean): Texture {
            val tex = Texture.Builder()
                .width(baseSize)
                .height(baseSize)
                .levels(levels)
                .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
                .format(Texture.InternalFormat.RGBA8)
                .build(engine)

            val zR = pack.sky.zenith.r; val zG = pack.sky.zenith.g; val zB = pack.sky.zenith.b
            val hR = pack.sky.horizon.r; val hG = pack.sky.horizon.g; val hB = pack.sky.horizon.b
            val wR = pack.water.deep.r * 0.55f; val wG = pack.water.deep.g * 0.72f; val wB = pack.water.deep.b * 0.78f
            val sunX = -0.58f; val sunY = 0.64f; val sunZ = 0.45f

            val size = baseSize
            for (face in 0 until 6) {
                val buf = ByteBuffer.allocateDirect(size * size * 4)
                for (py in 0 until size) {
                    val v = 1f - 2f * ((py + 0.5f) / size)
                    for (px in 0 until size) {
                        val u = 2f * ((px + 0.5f) / size) - 1f
                        var dx: Float; var dy: Float; var dz: Float
                        when (face) {
                            0 -> { dx = 1f; dy = v; dz = -u }
                            1 -> { dx = -1f; dy = v; dz = u }
                            2 -> { dx = u; dy = 1f; dz = -v }
                            3 -> { dx = u; dy = -1f; dz = v }
                            4 -> { dx = u; dy = v; dz = 1f }
                            else -> { dx = -u; dy = v; dz = -1f }
                        }
                        val invL = 1f / sqrt(dx * dx + dy * dy + dz * dz)
                        dx *= invL; dy *= invL; dz *= invL

                        var r: Float; var g: Float; var b: Float
                        if (dy >= 0f) {
                            val t = dy.pow(0.68f)
                            r = hR + (zR - hR) * t
                            g = hG + (zG - hG) * t
                            b = hB + (zB - hB) * t
                            if (isIbl) {
                                // Silky deep emerald-alpine reflection map (scaled down so bright diffuse SH doesn't wash out water!)
                                val cliffBand = exp(-dy * 3.8f)
                                r = (r * (1f - cliffBand * 0.68f) + 0.06f * cliffBand) * 0.56f
                                g = (g * (1f - cliffBand * 0.48f) + 0.22f * cliffBand) * 0.64f
                                b = (b * (1f - cliffBand * 0.44f) + 0.25f * cliffBand) * 0.66f
                            } else {
                                val mist = exp(-dy * 5.8f) * 0.36f
                                r += (0.96f - r) * mist
                                g += (0.98f - g) * mist
                                b += (1.00f - b) * mist
                            }
                            val sDot = max(0f, dx * sunX + dy * sunY + dz * sunZ)
                            val sunGlow = sDot.pow(8f) * (if (isIbl) 0.16f else 0.38f)
                            r = (r + sunGlow * pack.sky.sun.r).coerceAtMost(1f)
                            g = (g + sunGlow * pack.sky.sun.g).coerceAtMost(1f)
                            b = (b + sunGlow * pack.sky.sun.b).coerceAtMost(1f)
                        } else {
                            val t = (-dy).pow(0.50f)
                            val baseH = if (isIbl) 0.28f else 1.0f
                            r = hR * baseH + (wR - hR * baseH) * t
                            g = hG * baseH + (wG - hG * baseH) * t
                            b = hB * baseH + (wB - hB * baseH) * t
                        }
                        buf.put((r.coerceIn(0f, 1f).pow(2.2f) * 255f).toInt().toByte())
                        buf.put((g.coerceIn(0f, 1f).pow(2.2f) * 255f).toInt().toByte())
                        buf.put((b.coerceIn(0f, 1f).pow(2.2f) * 255f).toInt().toByte())
                        buf.put(255.toByte())
                    }
                }
                buf.flip()
                tex.setImage(
                    engine,
                    0,
                    0, 0, face,
                    size, size, 1,
                    Texture.PixelBufferDescriptor(buf, Texture.Format.RGBA, Texture.Type.UBYTE),
                )
            }
            tex.generateMipmaps(engine)
            return tex
        }

        val skyTex = buildCubemap(isIbl = false)
        val iblTex = buildCubemap(isIbl = true)

        // Bright sunny Nordic alpine skylight spherical harmonics (luminous sunlit shadows, zero pitch-black banks!)
        val sh = floatArrayOf(
            0.78f, 0.86f, 0.96f,
            0.22f, 0.28f, 0.36f,
            -0.02f, -0.02f, -0.03f,
            -0.08f, -0.06f, -0.05f,
            0.00f, 0.00f, 0.00f,
            0.02f, 0.02f, 0.03f,
            0.03f, 0.04f, 0.05f,
            0.00f, 0.00f, 0.00f,
            0.02f, 0.02f, 0.02f,
        )

        val indirectLight = IndirectLight.Builder()
            .irradiance(3, sh)
            .reflections(iblTex)
            .intensity(32_000f)
            .build(engine)

        val skybox = Skybox.Builder()
            .environment(skyTex)
            .intensity(26_000f)
            .build(engine)

        return AlpineEnvironment(skyTex, iblTex, skybox, indirectLight)
    }

    fun load2dTexture(
        context: Context,
        engine: Engine,
        assetPath: String,
        srgb: Boolean,
    ): Texture? {
        val opts = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bmp = try {
            context.assets.open(assetPath).use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load Filament 2D texture: $assetPath", e)
            return null
        } ?: return null

        return try {
            val tex = Texture.Builder()
                .width(bmp.width)
                .height(bmp.height)
                .levels(0xff)
                .sampler(Texture.Sampler.SAMPLER_2D)
                .format(if (srgb) Texture.InternalFormat.SRGB8_A8 else Texture.InternalFormat.RGBA8)
                .build(engine)
            TextureHelper.setBitmap(engine, tex, 0, bmp)
            tex.generateMipmaps(engine)
            tex
        } finally {
            bmp.recycle()
        }
    }

    fun repeatSampler(): TextureSampler = TextureSampler(
        TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
        TextureSampler.MagFilter.LINEAR,
        TextureSampler.WrapMode.REPEAT,
    )

    fun clampSampler(): TextureSampler = TextureSampler(
        TextureSampler.MinFilter.LINEAR_MIPMAP_LINEAR,
        TextureSampler.MagFilter.LINEAR,
        TextureSampler.WrapMode.CLAMP_TO_EDGE,
    )
}
