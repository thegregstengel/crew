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
import com.google.android.filament.filamat.MaterialBuilder
import java.nio.ByteBuffer
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Runtime-compiled Google Filament PBR materials, procedural alpine Skybox + IBL cubemap,
 * and PNG texture upload helpers for Crew's Regatta Cockpit 3D engine.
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
        val skybox: Skybox,
        val indirectLight: IndirectLight,
    ) {
        fun destroy(engine: Engine) {
            engine.destroyIndirectLight(indirectLight)
            engine.destroySkybox(skybox)
            engine.destroyTexture(skyCubemap)
        }
    }

    fun compileAll(engine: Engine): MaterialSet {
        MaterialBuilder.init()
        return try {
            val vertexLit = buildMat(
                engine,
                MaterialBuilder()
                    .platform(MaterialBuilder.Platform.MOBILE)
                    .name("CrewVertexLitPbr")
                    .shading(MaterialBuilder.Shading.LIT)
                    .require(MaterialBuilder.VertexAttribute.COLOR)
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT, "roughnessVal")
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT, "metallicVal")
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT, "reflectanceVal")
                    .material(
                        """
                        void material(inout MaterialInputs material) {
                            prepareMaterial(material);
                            vec4 c = getColor();
                            material.baseColor = vec4(c.rgb, 1.0);
                            material.roughness = materialParams.roughnessVal;
                            material.metallic = materialParams.metallicVal;
                            material.reflectance = materialParams.reflectanceVal;
                        }
                        """.trimIndent(),
                    ),
            )

            // Physically-based reflective emerald-turquoise fjord water with dual-layer scrolling
            // normal-mapped micro-ripples, exact teardrop hull cutout, V-wake & oar-blade foam!
            val water = buildMat(
                engine,
                MaterialBuilder()
                    .platform(MaterialBuilder.Platform.MOBILE)
                    .name("CrewFjordWaterPbr")
                    .shading(MaterialBuilder.Shading.LIT)
                    .blending(MaterialBuilder.BlendingMode.OPAQUE)
                    .require(MaterialBuilder.VertexAttribute.COLOR)
                    .require(MaterialBuilder.VertexAttribute.UV0)
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT, "uTime")
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT, "uFlowSpeed")
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "uBoatPos")
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT2, "uBoatDir")
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT, "uWakeStrength")
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT3, "uFoamColor")
                    .samplerParameter(
                        MaterialBuilder.SamplerType.SAMPLER_2D,
                        MaterialBuilder.SamplerFormat.FLOAT,
                        MaterialBuilder.ParameterPrecision.DEFAULT,
                        "normalTex",
                    )
                    .samplerParameter(
                        MaterialBuilder.SamplerType.SAMPLER_2D,
                        MaterialBuilder.SamplerFormat.FLOAT,
                        MaterialBuilder.ParameterPrecision.DEFAULT,
                        "foamTex",
                    )
                    .material(
                        """
                        void material(inout MaterialInputs material) {
                            vec3 wp = getWorldPosition();
                            vec2 uv1 = wp.xz * 0.14 + vec2(materialParams.uTime * 0.025, materialParams.uTime * materialParams.uFlowSpeed * 0.095);
                            vec2 uv2 = wp.xz * 0.27 + vec2(-materialParams.uTime * 0.032, materialParams.uTime * materialParams.uFlowSpeed * 0.145);
                            vec3 n1 = texture(materialParams_normalTex, uv1).xyz * 2.0 - 1.0;
                            vec3 n2 = texture(materialParams_normalTex, uv2).xyz * 2.0 - 1.0;
                            vec3 rippleN = normalize(vec3((n1.xy + n2.xy * 0.65) * 0.55, 1.0));
                            material.normal = rippleN;

                            prepareMaterial(material);

                            // Exact teardrop hull cutout so zero water ever clips into the cockpit!
                            vec2 rel = wp.xz - materialParams.uBoatPos.xz;
                            vec2 fwd = normalize(materialParams.uBoatDir);
                            vec2 rgt = vec2(-fwd.y, fwd.x);
                            float along = dot(rel, fwd);
                            float across = dot(rel, rgt);
                            float hullBeam = 0.0;
                            if (along > -2.35 && along < 5.55) {
                                float bowT = clamp((5.55 - along) / 5.4, 0.0, 1.0);
                                float sternT = clamp((along + 2.35) / 2.6, 0.0, 1.0);
                                hullBeam = 0.43 * sqrt(min(bowT, sternT));
                            }
                            if (abs(across) < hullBeam) {
                                discard;
                            }

                            vec4 vc = getColor();
                            vec2 shoreRapids = getUV0();
                            float shore = clamp(shoreRapids.x, 0.0, 1.0);
                            float rapids = clamp(shoreRapids.y, 0.0, 1.0);

                            // Deep alpine cliff/pine shadow reflection near fjord banks
                            vec3 bankDark = vec3(0.03, 0.11, 0.14);
                            vec3 baseCol = mix(vc.rgb, bankDark, smoothstep(0.42, 0.96, shore) * 0.52);

                            // Lacy heading-aligned V-wake, oar-blade splash rings & shoreline surf foam
                            float foamA = texture(materialParams_foamTex, wp.xz * 0.20 + vec2(0.0, materialParams.uTime * 0.11)).r;
                            float foamB = texture(materialParams_foamTex, wp.xz * 0.42 - vec2(materialParams.uTime * 0.05, 0.0)).r;
                            float lace = clamp(foamA * 0.65 + foamB * 0.50, 0.0, 1.0);

                            float behind = -along;
                            float vWake = 0.0;
                            if (behind > -0.35 && behind < 12.0) {
                                float spread = 0.36 + max(behind, 0.0) * 0.26;
                                float edge = exp(-pow((abs(across) - spread) / (0.28 + max(behind, 0.0) * 0.09), 2.0));
                                float fade = exp(-max(behind, 0.0) * 0.24) * smoothstep(-0.35, 0.25, behind);
                                vWake = edge * fade * materialParams.uWakeStrength * smoothstep(0.16, 0.68, lace);
                            }
                            float bowWash = exp(-pow((along - 3.6) / 1.5, 2.0)) * exp(-pow((abs(across) - 0.38) / 0.26, 2.0)) * materialParams.uWakeStrength * 0.45 * lace;
                            float oarL = length(vec2(across + 1.56, along - 0.18));
                            float oarR = length(vec2(across - 1.56, along - 0.18));
                            float oarSplash = (exp(-oarL * oarL * 2.2) + exp(-oarR * oarR * 2.2)) * (0.35 + 0.65 * materialParams.uWakeStrength) * smoothstep(0.10, 0.58, lace);
                            float shoreFoam = smoothstep(0.84, 0.99, shore) * smoothstep(0.24, 0.68, lace) * 0.55;
                            float rapidsFoam = rapids * smoothstep(0.22, 0.66, lace) * 0.72;

                            float foam = clamp(vWake * 0.90 + bowWash + oarSplash * 0.78 + shoreFoam + rapidsFoam, 0.0, 0.94);

                            material.baseColor = vec4(mix(baseCol, materialParams.uFoamColor, foam), 1.0);
                            // Low roughness on open water = real Filament IBL alpine sky & sun glint reflections!
                            material.roughness = mix(0.08, 0.78, foam);
                            material.metallic = 0.0;
                            material.reflectance = mix(0.72, 0.25, foam);
                        }
                        """.trimIndent(),
                    ),
            )

            // Silky scrolling luminous alpha-blended Twin Falls cascades
            val waterfall = buildMat(
                engine,
                MaterialBuilder()
                    .platform(MaterialBuilder.Platform.MOBILE)
                    .name("CrewWaterfall")
                    .shading(MaterialBuilder.Shading.UNLIT)
                    .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
                    .doubleSided(true)
                    .require(MaterialBuilder.VertexAttribute.UV0)
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT, "uTime")
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT, "uScrollSpeed")
                    .samplerParameter(
                        MaterialBuilder.SamplerType.SAMPLER_2D,
                        MaterialBuilder.SamplerFormat.FLOAT,
                        MaterialBuilder.ParameterPrecision.DEFAULT,
                        "cascadeTex",
                    )
                    .material(
                        """
                        void material(inout MaterialInputs material) {
                            prepareMaterial(material);
                            vec2 uv = getUV0();
                            vec4 c1 = texture(materialParams_cascadeTex, vec2(uv.x, uv.y * 1.35 - materialParams.uTime * materialParams.uScrollSpeed));
                            vec4 c2 = texture(materialParams_cascadeTex, vec2(uv.x * 1.35 + 0.17, uv.y * 1.85 - materialParams.uTime * (materialParams.uScrollSpeed * 1.42)));
                            vec3 col = mix(vec3(0.84, 0.94, 1.0), vec3(1.0, 1.0, 1.0), clamp(c1.a * 0.6 + c2.a * 0.5, 0.0, 1.0));
                            float lipFade = smoothstep(0.0, 0.06, uv.y) * smoothstep(1.0, 0.90, uv.y);
                            float alpha = clamp((c1.a * 0.90 + c2.a * 0.55) * (0.35 + 0.65 * lipFade), 0.0, 0.96);
                            // Filament TRANSPARENT expects premultiplied RGB!
                            material.baseColor = vec4(col * alpha, alpha);
                        }
                        """.trimIndent(),
                    ),
            )

            // Soft billowing splash-pool waterfall mist plumes
            val mist = buildMat(
                engine,
                MaterialBuilder()
                    .platform(MaterialBuilder.Platform.MOBILE)
                    .name("CrewWaterfallMist")
                    .shading(MaterialBuilder.Shading.UNLIT)
                    .blending(MaterialBuilder.BlendingMode.TRANSPARENT)
                    .doubleSided(true)
                    .require(MaterialBuilder.VertexAttribute.UV0)
                    .samplerParameter(
                        MaterialBuilder.SamplerType.SAMPLER_2D,
                        MaterialBuilder.SamplerFormat.FLOAT,
                        MaterialBuilder.ParameterPrecision.DEFAULT,
                        "mistTex",
                    )
                    .material(
                        """
                        void material(inout MaterialInputs material) {
                            prepareMaterial(material);
                            vec4 t = texture(materialParams_mistTex, getUV0());
                            float a = t.a * 0.88;
                            material.baseColor = vec4(t.rgb * a, a);
                        }
                        """.trimIndent(),
                    ),
            )

            // Translucent glowing cyan holographic family rival shells
            val ghost = buildMat(
                engine,
                MaterialBuilder()
                    .platform(MaterialBuilder.Platform.MOBILE)
                    .name("CrewHologramGhost")
                    .shading(MaterialBuilder.Shading.UNLIT)
                    .blending(MaterialBuilder.BlendingMode.ADD)
                    .doubleSided(true)
                    .uniformParameter(MaterialBuilder.UniformType.FLOAT, "uTime")
                    .material(
                        """
                        void material(inout MaterialInputs material) {
                            prepareMaterial(material);
                            vec3 wp = getWorldPosition();
                            float scan = 0.5 + 0.5 * sin(wp.y * 8.0 - materialParams.uTime * 4.5);
                            float pulse = 0.82 + 0.18 * sin(materialParams.uTime * 3.2);
                            vec3 col = mix(vec3(0.06, 0.58, 0.78), vec3(0.50, 0.98, 1.0), scan * 0.65) * pulse;
                            material.baseColor = vec4(col * 0.62, 1.0);
                        }
                        """.trimIndent(),
                    ),
            )

            MaterialSet(vertexLit, water, waterfall, mist, ghost)
        } finally {
            MaterialBuilder.shutdown()
        }
    }

    private fun buildMat(engine: Engine, builder: MaterialBuilder): Material {
        val pkg = builder.build()
        check(pkg.isValid) { "Failed to compile Filament material" }
        val buf = pkg.buffer
        return Material.Builder()
            .payload(buf, buf.remaining())
            .build(engine)
    }

    /**
     * Generates a crisp procedural alpine fjord cubemap (zenith azure -> glacial horizon mist ->
     * warm upper-left sunlit scatter -> cool fjord water bounce below) with full mipmaps for
     * real PBR IBL reflections + Skybox!
     */
    fun createAlpineSkyAndIbl(engine: Engine, pack: WaterwayPack): AlpineEnvironment {
        val baseSize = 64
        val levels = 7 // 64 -> 32 -> 16 -> 8 -> 4 -> 2 -> 1
        val tex = Texture.Builder()
            .width(baseSize)
            .height(baseSize)
            .levels(levels)
            .sampler(Texture.Sampler.SAMPLER_CUBEMAP)
            .format(Texture.InternalFormat.SRGB8_A8)
            .build(engine)

        val zR = pack.sky.zenith.r; val zG = pack.sky.zenith.g; val zB = pack.sky.zenith.b
        val hR = pack.sky.horizon.r; val hG = pack.sky.horizon.g; val hB = pack.sky.horizon.b
        val wR = pack.water.deep.r * 0.75f; val wG = pack.water.deep.g * 0.85f; val wB = pack.water.deep.b * 0.92f
        val sunX = -0.52f; val sunY = 0.62f; val sunZ = -0.58f

        for (level in 0 until levels) {
            val size = max(1, baseSize shr level)
            val blur = level.toFloat() / (levels - 1).toFloat()
            for (face in 0 until 6) {
                val buf = ByteBuffer.allocateDirect(size * size * 4)
                for (py in 0 until size) {
                    val v = 1f - 2f * ((py + 0.5f) / size)
                    for (px in 0 until size) {
                        val u = 2f * ((px + 0.5f) / size) - 1f
                        var dx: Float; var dy: Float; var dz: Float
                        when (face) {
                            0 -> { dx = 1f; dy = v; dz = -u }   // +X
                            1 -> { dx = -1f; dy = v; dz = u }   // -X
                            2 -> { dx = u; dy = 1f; dz = -v }   // +Y
                            3 -> { dx = u; dy = -1f; dz = v }   // -Y
                            4 -> { dx = u; dy = v; dz = 1f }    // +Z
                            else -> { dx = -u; dy = v; dz = -1f } // -Z
                        }
                        val invL = 1f / sqrt(dx * dx + dy * dy + dz * dz)
                        dx *= invL; dy *= invL; dz *= invL

                        var r: Float; var g: Float; var b: Float
                        if (dy >= 0f) {
                            val t = dy.pow(0.65f)
                            r = hR + (zR - hR) * t
                            g = hG + (zG - hG) * t
                            b = hB + (zB - hB) * t
                            // Soft glacial horizon mist band
                            val mist = exp(-dy * 5.2f) * (0.42f * (1f - blur * 0.4f))
                            r += (0.98f - r) * mist
                            g += (0.99f - g) * mist
                            b += (1.00f - b) * mist
                            // Warm alpine sun atmospheric scatter
                            val sDot = max(0f, dx * sunX + dy * sunY + dz * sunZ)
                            val sunGlow = sDot.pow(8f - blur * 5f) * (0.48f - blur * 0.2f)
                            r = (r + sunGlow * pack.sky.sun.r).coerceAtMost(1f)
                            g = (g + sunGlow * pack.sky.sun.g).coerceAtMost(1f)
                            b = (b + sunGlow * pack.sky.sun.b).coerceAtMost(1f)
                        } else {
                            val t = (-dy).pow(0.55f)
                            r = hR + (wR - hR) * t
                            g = hG + (wG - hG) * t
                            b = hB + (wB - hB) * t
                        }
                        // Softly average toward sky fill on higher mip levels for smooth IBL
                        if (blur > 0.05f) {
                            val avgR = (hR + zR) * 0.52f
                            val avgG = (hG + zG) * 0.52f
                            val avgB = (hB + zB) * 0.52f
                            val bt = blur * 0.55f
                            r += (avgR - r) * bt
                            g += (avgG - g) * bt
                            b += (avgB - b) * bt
                        }
                        buf.put((r.coerceIn(0f, 1f) * 255f).toInt().toByte())
                        buf.put((g.coerceIn(0f, 1f) * 255f).toInt().toByte())
                        buf.put((b.coerceIn(0f, 1f) * 255f).toInt().toByte())
                        buf.put(255.toByte())
                    }
                }
                buf.flip()
                tex.setImage(
                    engine,
                    level,
                    0, 0, face,
                    size, size, 1,
                    Texture.PixelBufferDescriptor(buf, Texture.Format.RGBA, Texture.Type.UBYTE),
                )
            }
        }

        // Clean 3-band alpine skylight spherical harmonics (luminous sky dome + cool fjord bounce!)
        val sh = floatArrayOf(
            0.78f, 0.86f, 0.94f,   // L00 ambient sky fill
            0.22f, 0.28f, 0.36f,   // L1-1 vertical (+Y brighter sky, -Y darker water bounce)
            -0.04f, -0.04f, -0.05f,// L10
            -0.14f, -0.12f, -0.09f,// L11 upper-left warm alpine key
            0.00f, 0.00f, 0.00f,
            0.02f, 0.02f, 0.03f,
            0.04f, 0.05f, 0.06f,
            0.00f, 0.00f, 0.00f,
            0.02f, 0.02f, 0.02f,
        )

        val indirectLight = IndirectLight.Builder()
            .irradiance(3, sh)
            .reflections(tex)
            .intensity(32_000f)
            .build(engine)

        val skybox = Skybox.Builder()
            .environment(tex)
            .intensity(38_000f)
            .build(engine)

        return AlpineEnvironment(tex, skybox, indirectLight)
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
