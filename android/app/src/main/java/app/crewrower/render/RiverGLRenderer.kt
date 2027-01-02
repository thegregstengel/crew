package app.crewrower.render

import android.content.Context
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import app.crewrower.rower.StrokePhase
import app.crewrower.waterway.ColorRgb
import app.crewrower.waterway.RiverSpline
import app.crewrower.waterway.WaterwayPack
import app.crewrower.waterway.WaterwayRepository
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class GhostRenderState(
    val id: Long,
    val name: String,
    val distanceMeters: Float,
    val deltaFromPlayerM: Float,
    val lateralLaneOffset: Float,
    val colorHex: String,
)

data class ProjectedGhostTag(
    val id: Long,
    val name: String,
    val deltaMeters: Float,
    val colorHex: String,
    /** Normalized [0..1] screen position. */
    val screenX: Float,
    val screenY: Float,
)

data class RiverSceneState(
    val distanceMeters: Float = 0f,
    val boatSpeedMps: Float = 0f,
    val handlePositionNorm: Float = 0f,
    val strokePhase: StrokePhase = StrokePhase.Idle,
    val instantWatts: Float = 0f,
    val inRapids: Boolean = false,
    val hullColorHex: String = "#F1F5F9",
    val trimColorHex: String = "#22D3EE",
    val deckColorHex: String = "#E2E8F0",
    val bladeColorHex: String = "#06B6D4",
    val jerseyColorHex: String = "#1D78B4",
    val capColorHex: String = "#0F172A",
    val ghosts: List<GhostRenderState> = emptyList(),
)

/**
 * OpenGL ES 3.0 renderer implementing Layout #2B close-up 3rd-person Regatta Cockpit:
 * - Sculpted racing shell with hull-cutout Fresnel fjord water (zero cockpit water clipping)
 * - True backward-drive oar sweep, smooth entry/extraction dip, blade feathering, and
 *   live 2-bone IK arms + inboard looms locked onto the rower's hands at every stroke angle
 * - Cached GLSL uniform locations for minimal per-frame GC allocation on mobile GPUs
 */
class RiverGLRenderer(
    private val context: Context,
    private val pack: WaterwayPack,
    private val spline: RiverSpline,
    private val repository: WaterwayRepository,
    private val stateRef: AtomicReference<RiverSceneState>,
    private val onGhostTagsProjected: (List<ProjectedGhostTag>) -> Unit,
) : GLSurfaceView.Renderer {

    private data class ChunkGpu(
        val startM: Float,
        val endM: Float,
        val terrain: GpuMesh,
        val water: GpuMesh,
        val waterfalls: TexturedGpuMesh,
        val mist: TexturedGpuMesh,
    )

    private var skyProg = 0
    private var lowPolyProg = 0
    private var texturedProg = 0
    private var waterProg = 0
    private var waterfallProg = 0
    private var ghostProg = 0
    private var skyVbo = 0

    // Mipmapped OpenGL ES 3.0 textures loaded from assets/textures/
    private var waterNormalTex = 0
    private var waterFoamTex = 0
    private var waterfallCascadeTex = 0
    private var waterfallMistTex = 0
    private var rowerTorsoTex = 0

    // Cached GL uniform locations (zero per-frame string/JNI allocations)
    private var skyZenithLoc = -1
    private var skyHorizonLoc = -1
    private var skySunLoc = -1

    private var lpMvpLoc = -1
    private var lpModelLoc = -1
    private var lpLightDirLoc = -1
    private var lpSunColorLoc = -1
    private var lpFogColorLoc = -1
    private var lpFogDensityLoc = -1
    private var lpCamPosLoc = -1

    private var wMvpLoc = -1
    private var wTimeLoc = -1
    private var wFlowSpeedLoc = -1
    private var wWaveHeightLoc = -1
    private var wFoamColorLoc = -1
    private var wSunColorLoc = -1
    private var wFogColorLoc = -1
    private var wFogDensityLoc = -1
    private var wCamPosLoc = -1
    private var wBoatPosLoc = -1
    private var wBoatDirLoc = -1
    private var wWakeStrengthLoc = -1
    private var wWaterNormalLoc = -1
    private var wWaterFoamLoc = -1

    private var tmMvpLoc = -1
    private var tmModelLoc = -1
    private var tmAlbedoLoc = -1
    private var tmTintLoc = -1
    private var tmLightDirLoc = -1
    private var tmSunColorLoc = -1
    private var tmFogColorLoc = -1
    private var tmFogDensityLoc = -1
    private var tmCamPosLoc = -1

    private var wfModelLoc = -1
    private var wfMvpLoc = -1
    private var wfTimeLoc = -1
    private var wfCascadeTexLoc = -1
    private var wfScrollSpeedLoc = -1
    private var wfFogColorLoc = -1
    private var wfFogDensityLoc = -1
    private var wfCamPosLoc = -1

    private var gModelLoc = -1
    private var gMvpLoc = -1
    private var gCamPosLoc = -1
    private var gTimeLoc = -1

    private var chunks: List<ChunkGpu> = emptyList()
    private var boatHullMesh: GpuMesh? = null
    private var rowerLegsMesh: GpuMesh? = null
    private var rowerBodyMesh: GpuMesh? = null
    private var rowerTorsoTexMesh: TexturedGpuMesh? = null
    private var rowerHeadCapMesh: GpuMesh? = null
    private var useTexturedTorso = true
    private var upperArmMesh: GpuMesh? = null
    private var forearmMesh: GpuMesh? = null
    private var oarInboardMesh: GpuMesh? = null
    private var leftOarMesh: GpuMesh? = null
    private var rightOarMesh: GpuMesh? = null
    private var ghostBodyMesh: GpuMesh? = null
    private var ghostLeftOarMesh: GpuMesh? = null
    private var ghostRightOarMesh: GpuMesh? = null
    private var distantVistaMesh: GpuMesh? = null
    private var cloudMesh: GpuMesh? = null
    private var birdLeftWingMesh: GpuMesh? = null
    private var birdRightWingMesh: GpuMesh? = null
    private var lastVisualSignature = ""

    private val particles = SplashParticleSystem(150)
    private val armBuilder = MeshBuilder(16384)
    private val dynamicArmsMesh = DynamicGpuMesh(16384)
    private val armSkin = ColorRgb(0.83f, 0.58f, 0.42f)
    private val armSkinMid = ColorRgb(0.77f, 0.52f, 0.37f)
    private val armSkinWarm = ColorRgb(0.71f, 0.47f, 0.33f)
    private val armRadii = floatArrayOf(0.056f, 0.078f, 0.068f, 0.070f, 0.051f, 0.044f, 0.036f)
    private val armColors = arrayOf(armSkin, armSkin, armSkin, armSkinMid, armSkinMid, armSkinWarm)
    private val armPts = Array(7) { FloatArray(3) }

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val boatBaseMatrix = FloatArray(16)
    private val segMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val worldPt = FloatArray(4)
    private val clipPt = FloatArray(4)

    private var startTimeNs = System.nanoTime()
    private var lastFrameNs = startTimeNs
    private var visualDistanceM = -1f
    private var visualSpeedMps = 0f
    private var smoothedHandle = 0f
    private var smoothedDipDeg = 2f
    private var smoothedFeatherDeg = 0f
    private var smoothedWatts = 0f
    private var prevStrokePhase = StrokePhase.Idle
    private var splashEmitAccumSec = 0f
    private var bowSprayAccumSec = 0f
    private var lastProjectionPostMs = 0L
    private var lastPostedGhostEmpty = true

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glCullFace(GLES30.GL_BACK)
        GLES30.glClearColor(pack.sky.fog.r, pack.sky.fog.g, pack.sky.fog.b, 1f)

        skyProg = ShaderLibrary.linkProgram(ShaderLibrary.SKY_VERTEX, ShaderLibrary.SKY_FRAGMENT)
        lowPolyProg = ShaderLibrary.linkProgram(ShaderLibrary.LOWPOLY_VERTEX, ShaderLibrary.LOWPOLY_FRAGMENT)
        texturedProg = ShaderLibrary.linkProgram(ShaderLibrary.TEXTURED_MODEL_VERTEX, ShaderLibrary.TEXTURED_MODEL_FRAGMENT)
        waterProg = ShaderLibrary.linkProgram(ShaderLibrary.WATER_VERTEX, ShaderLibrary.WATER_FRAGMENT)
        waterfallProg = ShaderLibrary.linkProgram(ShaderLibrary.TEXTURED_MODEL_VERTEX, ShaderLibrary.WATERFALL_TEXTURED_FRAGMENT)
        ghostProg = ShaderLibrary.linkProgram(ShaderLibrary.LOWPOLY_VERTEX, ShaderLibrary.GHOST_FRAGMENT)
        cacheUniformLocations()

        waterNormalTex = TextureLoader.loadAssetTexture(context, "textures/water_normal.png", wrapRepeat = true)
        waterFoamTex = TextureLoader.loadAssetTexture(context, "textures/water_foam.png", wrapRepeat = true)
        waterfallCascadeTex = TextureLoader.loadAssetTexture(context, "textures/waterfall_cascade.png", wrapRepeat = true)
        waterfallMistTex = TextureLoader.loadAssetTexture(context, "textures/waterfall_mist.png", wrapRepeat = false)
        rowerTorsoTex = TextureLoader.loadAssetTexture(context, "textures/rower_torso_uv.png", wrapRepeat = false, maxMipLevel = 1)

        skyVbo = uploadSkyQuad()
        particles.initGpu()
        dynamicArmsMesh.initGpu()

        val cpuChunks = RiverWorldBuilder.buildChunks(pack, spline, repository)
        chunks = cpuChunks.map {
            ChunkGpu(
                startM = it.startM,
                endM = it.endM,
                terrain = GpuMesh.upload(it.terrainMesh),
                water = GpuMesh.upload(it.waterMesh),
                waterfalls = TexturedGpuMesh.upload(it.waterfallMesh),
                mist = TexturedGpuMesh.upload(it.mistMesh),
            )
        }
        rowerTorsoTexMesh = TexturedGpuMesh.upload(LowPolyMeshes.buildRowerTorsoTextured())

        upperArmMesh = GpuMesh.upload(LowPolyMeshes.buildArmSegment(0.080f, 0.062f, withHandCap = false))
        forearmMesh = GpuMesh.upload(LowPolyMeshes.buildArmSegment(0.058f, 0.039f, withHandCap = true))
        oarInboardMesh = GpuMesh.upload(LowPolyMeshes.buildOarInboard())

        val ghostTint = ColorRgb(0.24f, 0.90f, 0.98f)
        ghostBodyMesh = GpuMesh.upload(LowPolyMeshes.buildGhostBoatBody(ghostTint))
        ghostRightOarMesh = GpuMesh.upload(LowPolyMeshes.buildOar(ghostTint, 1f))
        ghostLeftOarMesh = GpuMesh.upload(LowPolyMeshes.buildOar(ghostTint, -1f))

        distantVistaMesh = GpuMesh.upload(
            LowPolyMeshes.buildDistantAlpineVista(pack.terrain.bankHigh, pack.terrain.snowCap),
        )
        val cloudTint = ColorRgb(
            (0.75f + pack.sky.horizon.r * 0.25f).coerceAtMost(1f),
            (0.75f + pack.sky.horizon.g * 0.25f).coerceAtMost(1f),
            (0.75f + pack.sky.horizon.b * 0.25f).coerceAtMost(1f),
        )
        cloudMesh = GpuMesh.upload(LowPolyMeshes.buildCloudCluster(cloudTint))
        birdRightWingMesh = GpuMesh.upload(LowPolyMeshes.buildBirdWing(1f))
        birdLeftWingMesh = GpuMesh.upload(LowPolyMeshes.buildBirdWing(-1f))

        rebuildPlayerMeshesIfNeeded(stateRef.get())
    }

    private fun cacheUniformLocations() {
        skyZenithLoc = GLES30.glGetUniformLocation(skyProg, "uZenith")
        skyHorizonLoc = GLES30.glGetUniformLocation(skyProg, "uHorizon")
        skySunLoc = GLES30.glGetUniformLocation(skyProg, "uSunColor")

        lpMvpLoc = GLES30.glGetUniformLocation(lowPolyProg, "uMvp")
        lpModelLoc = GLES30.glGetUniformLocation(lowPolyProg, "uModel")
        lpLightDirLoc = GLES30.glGetUniformLocation(lowPolyProg, "uLightDir")
        lpSunColorLoc = GLES30.glGetUniformLocation(lowPolyProg, "uSunColor")
        lpFogColorLoc = GLES30.glGetUniformLocation(lowPolyProg, "uFogColor")
        lpFogDensityLoc = GLES30.glGetUniformLocation(lowPolyProg, "uFogDensity")
        lpCamPosLoc = GLES30.glGetUniformLocation(lowPolyProg, "uCamPos")

        wMvpLoc = GLES30.glGetUniformLocation(waterProg, "uMvp")
        wTimeLoc = GLES30.glGetUniformLocation(waterProg, "uTime")
        wFlowSpeedLoc = GLES30.glGetUniformLocation(waterProg, "uFlowSpeed")
        wWaveHeightLoc = GLES30.glGetUniformLocation(waterProg, "uWaveHeight")
        wFoamColorLoc = GLES30.glGetUniformLocation(waterProg, "uFoamColor")
        wSunColorLoc = GLES30.glGetUniformLocation(waterProg, "uSunColor")
        wFogColorLoc = GLES30.glGetUniformLocation(waterProg, "uFogColor")
        wFogDensityLoc = GLES30.glGetUniformLocation(waterProg, "uFogDensity")
        wCamPosLoc = GLES30.glGetUniformLocation(waterProg, "uCamPos")
        wBoatPosLoc = GLES30.glGetUniformLocation(waterProg, "uBoatPos")
        wBoatDirLoc = GLES30.glGetUniformLocation(waterProg, "uBoatDir")
        wWakeStrengthLoc = GLES30.glGetUniformLocation(waterProg, "uWakeStrength")
        wWaterNormalLoc = GLES30.glGetUniformLocation(waterProg, "uWaterNormal")
        wWaterFoamLoc = GLES30.glGetUniformLocation(waterProg, "uWaterFoam")

        tmMvpLoc = GLES30.glGetUniformLocation(texturedProg, "uMvp")
        tmModelLoc = GLES30.glGetUniformLocation(texturedProg, "uModel")
        tmAlbedoLoc = GLES30.glGetUniformLocation(texturedProg, "uAlbedoTex")
        tmTintLoc = GLES30.glGetUniformLocation(texturedProg, "uTint")
        tmLightDirLoc = GLES30.glGetUniformLocation(texturedProg, "uLightDir")
        tmSunColorLoc = GLES30.glGetUniformLocation(texturedProg, "uSunColor")
        tmFogColorLoc = GLES30.glGetUniformLocation(texturedProg, "uFogColor")
        tmFogDensityLoc = GLES30.glGetUniformLocation(texturedProg, "uFogDensity")
        tmCamPosLoc = GLES30.glGetUniformLocation(texturedProg, "uCamPos")

        wfModelLoc = GLES30.glGetUniformLocation(waterfallProg, "uModel")
        wfMvpLoc = GLES30.glGetUniformLocation(waterfallProg, "uMvp")
        wfTimeLoc = GLES30.glGetUniformLocation(waterfallProg, "uTime")
        wfCascadeTexLoc = GLES30.glGetUniformLocation(waterfallProg, "uCascadeTex")
        wfScrollSpeedLoc = GLES30.glGetUniformLocation(waterfallProg, "uScrollSpeed")
        wfFogColorLoc = GLES30.glGetUniformLocation(waterfallProg, "uFogColor")
        wfFogDensityLoc = GLES30.glGetUniformLocation(waterfallProg, "uFogDensity")
        wfCamPosLoc = GLES30.glGetUniformLocation(waterfallProg, "uCamPos")

        gModelLoc = GLES30.glGetUniformLocation(ghostProg, "uModel")
        gMvpLoc = GLES30.glGetUniformLocation(ghostProg, "uMvp")
        gCamPosLoc = GLES30.glGetUniformLocation(ghostProg, "uCamPos")
        gTimeLoc = GLES30.glGetUniformLocation(ghostProg, "uTime")
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 46f, aspect, 0.2f, 580f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val state = stateRef.get()
        rebuildPlayerMeshesIfNeeded(state)

        val nowNs = System.nanoTime()
        val dtSec = ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNs = nowNs
        val timeSec = (nowNs - startTimeNs) / 1_000_000_000f

        // Silky per-frame forward glide & phase-lock so discrete stroke packets never cause visual teleports
        if (visualDistanceM < 0f || state.distanceMeters < visualDistanceM - 15f) {
            visualDistanceM = state.distanceMeters
            visualSpeedMps = state.boatSpeedMps
        } else {
            val speedAlpha = (dtSec * 6.5f).coerceIn(0.05f, 0.35f)
            visualSpeedMps += (state.boatSpeedMps - visualSpeedMps) * speedAlpha
            val err = state.distanceMeters - visualDistanceM
            val baseStep = visualSpeedMps * dtSec
            visualDistanceM += when {
                err > 0.01f -> baseStep + err * (dtSec * 3.0f).coerceIn(0f, 0.22f)
                err < -0.5f -> baseStep * 0.55f
                else -> baseStep
            }
            if (state.boatSpeedMps < 0.05f && err in 0f..0.15f) {
                visualDistanceM = state.distanceMeters
            }
        }

        val handleAlpha = (dtSec * 18f).coerceIn(0.18f, 0.55f)
        smoothedHandle += (state.handlePositionNorm - smoothedHandle) * handleAlpha
        smoothedWatts += (state.instantWatts - smoothedWatts) * (dtSec * 8f).coerceIn(0.08f, 0.30f)

        val targetDip = when (state.strokePhase) {
            StrokePhase.Drive -> -2.0f
            StrokePhase.Recovery -> 8.5f
            StrokePhase.Idle -> 0.0f
        }
        val targetFeather = if (state.strokePhase == StrokePhase.Recovery) 68f else 0f
        val bladeAlpha = (dtSec * 12f).coerceIn(0.08f, 0.42f)
        smoothedDipDeg += (targetDip - smoothedDipDeg) * bladeAlpha
        smoothedFeatherDeg += (targetFeather - smoothedFeatherDeg) * bladeAlpha

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // 1. Sky backdrop
        drawSky()

        // 2. Exact Regatta Cockpit 3rd-person camera framing full rower, wing riggers, spoon blades & stern chevron
        val sample = spline.sampleAt(visualDistanceM)
        val boatX = sample.x
        val boatZ = -visualDistanceM
        val bobY = 0.04f + sin(timeSec * (if (state.inRapids) 6.2f else 2.1f)) * (if (state.inRapids) 0.045f else 0.012f)
        val surgePullback = (smoothedWatts / 620f).coerceIn(0f, 0.14f)

        val fwdX = sample.tangentX
        val fwdZ = sample.tangentZ
        // Exact framing matched to our full-size 146dp regatta-cockpit bottom dock (butt rests right on top, chevron peeks cleanly below!)
        val camDistBack = 3.55f + surgePullback
        val camX = boatX - fwdX * camDistBack
        val camY = 1.54f + bobY * 0.20f
        val camZ = boatZ - fwdZ * camDistBack

        val lookX = boatX + fwdX * 24f
        val lookY = -0.95f
        val lookZ = boatZ + fwdZ * 24f

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        val minVisible = visualDistanceM - 50f
        val maxVisible = visualDistanceM + 390f

        // 3. Draw distant alpine mountain vista closing off the misty fjord horizon + terrain chunks
        GLES30.glUseProgram(lowPolyProg)
        bindCommonLighting(camX, camY, camZ)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, boatX + fwdX * 330f, -2f, boatZ + fwdZ * 330f)
        drawLowPolyMesh(distantVistaMesh)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(lpModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(lpMvpLoc, 1, false, mvpMatrix, 0)
        for (chunk in chunks) {
            if (chunk.endM < minVisible || chunk.startM > maxVisible) continue
            chunk.terrain.draw()
        }

        // 4. Draw soaring alpine birds (clean luminous sky matching Regatta Cockpit concept)
        drawCloudsAndBirds(boatX, boatZ, timeSec)

        // 5. Draw reflective normal-mapped fjord water FIRST, then alpha-blended waterfalls & mist plumes on top!
        GLES30.glUseProgram(waterProg)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, waterNormalTex)
        GLES30.glUniform1i(wWaterNormalLoc, 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, waterFoamTex)
        GLES30.glUniform1i(wWaterFoamLoc, 1)

        GLES30.glUniformMatrix4fv(wMvpLoc, 1, false, vpMatrix, 0)
        GLES30.glUniform1f(wTimeLoc, timeSec)
        GLES30.glUniform1f(
            wFlowSpeedLoc,
            pack.water.flowSpeed * (if (state.inRapids) 1.55f else 1f),
        )
        GLES30.glUniform1f(
            wWaveHeightLoc,
            pack.water.waveHeight * (if (state.inRapids) 1.6f else 1f),
        )
        GLES30.glUniform3f(wFoamColorLoc, pack.water.foam.r, pack.water.foam.g, pack.water.foam.b)
        GLES30.glUniform3f(wSunColorLoc, pack.sky.sun.r, pack.sky.sun.g, pack.sky.sun.b)
        GLES30.glUniform3f(wFogColorLoc, pack.sky.fog.r, pack.sky.fog.g, pack.sky.fog.b)
        GLES30.glUniform1f(wFogDensityLoc, pack.sky.fogDensity)
        GLES30.glUniform3f(wCamPosLoc, camX, camY, camZ)
        GLES30.glUniform3f(wBoatPosLoc, boatX, 0f, boatZ)
        GLES30.glUniform2f(wBoatDirLoc, fwdX, fwdZ)
        GLES30.glUniform1f(
            wWakeStrengthLoc,
            (0.50f + visualSpeedMps * 0.16f + smoothedWatts / 320f).coerceIn(0.45f, 1.35f),
        )
        for (chunk in chunks) {
            if (chunk.endM < minVisible || chunk.startM > maxVisible) continue
            chunk.water.draw()
        }

        // 6. Draw silky alpha-blended cascading waterfalls + billowing base mist plumes
        drawWaterfalls(minVisible, maxVisible, timeSec, camX, camY, camZ)

        // 7. Draw player shell (with dynamic drive bow-lift & subtle rapids roll), leaning rower, IK arms & oars
        val driveSurgePitch = if (state.strokePhase == StrokePhase.Drive) {
            (smoothedWatts / 260f).coerceIn(0f, 1.45f)
        } else {
            -(smoothedWatts / 650f).coerceIn(0f, 0.35f)
        }
        val hullRollDeg = sin(timeSec * (if (state.inRapids) 4.4f else 1.5f)) * (if (state.inRapids) 2.2f else 0.55f)
        drawPlayerBoat(boatX, bobY, boatZ, sample.headingRad, driveSurgePitch, hullRollDeg, camX, camY, camZ)

        // 8. Spawn & draw 3D oar-blade splashes and bow spray particles
        updateAndDrawParticles(boatX, boatZ, sample.headingRad, state, dtSec, camX, camY, camZ)

        // 9. Draw translucent glowing rowing family ghost boats + project HUD tags
        drawGhostBoats(state, timeSec, camX, camY, camZ)
    }

    private fun drawSky() {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(skyProg)
        GLES30.glUniform3f(skyZenithLoc, pack.sky.zenith.r, pack.sky.zenith.g, pack.sky.zenith.b)
        GLES30.glUniform3f(skyHorizonLoc, pack.sky.horizon.r, pack.sky.horizon.g, pack.sky.horizon.b)
        GLES30.glUniform3f(skySunLoc, pack.sky.sun.r, pack.sky.sun.g, pack.sky.sun.b)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, skyVbo)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        GLES30.glDepthMask(true)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
    }

    private fun drawWaterfalls(
        minVisible: Float,
        maxVisible: Float,
        timeSec: Float,
        camX: Float,
        camY: Float,
        camZ: Float,
    ) {
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        GLES30.glDisable(GLES30.GL_CULL_FACE)

        // 1. Silky scrolling waterfall cascade ribbons
        GLES30.glUseProgram(waterfallProg)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(wfModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(wfMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform1f(wfTimeLoc, timeSec)
        GLES30.glUniform1f(wfScrollSpeedLoc, 0.88f)
        GLES30.glUniform3f(wfFogColorLoc, pack.sky.fog.r, pack.sky.fog.g, pack.sky.fog.b)
        GLES30.glUniform1f(wfFogDensityLoc, pack.sky.fogDensity)
        GLES30.glUniform3f(wfCamPosLoc, camX, camY, camZ)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, waterfallCascadeTex)
        GLES30.glUniform1i(wfCascadeTexLoc, 0)
        for (chunk in chunks) {
            if (chunk.endM < minVisible || chunk.startM > maxVisible) continue
            if (chunk.waterfalls.vertexCount > 0) chunk.waterfalls.draw()
        }

        // 2. Soft billowing mist plumes churning at the splash pool
        GLES30.glUseProgram(texturedProg)
        GLES30.glUniformMatrix4fv(tmModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(tmMvpLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform3f(tmTintLoc, 1f, 1f, 1f)
        GLES30.glUniform3f(tmLightDirLoc, -0.36f, 0.80f, -0.48f)
        GLES30.glUniform3f(tmSunColorLoc, pack.sky.sun.r, pack.sky.sun.g, pack.sky.sun.b)
        GLES30.glUniform3f(tmFogColorLoc, pack.sky.fog.r, pack.sky.fog.g, pack.sky.fog.b)
        GLES30.glUniform1f(tmFogDensityLoc, pack.sky.fogDensity)
        GLES30.glUniform3f(tmCamPosLoc, camX, camY, camZ)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, waterfallMistTex)
        GLES30.glUniform1i(tmAlbedoLoc, 0)
        for (chunk in chunks) {
            if (chunk.endM < minVisible || chunk.startM > maxVisible) continue
            if (chunk.mist.vertexCount > 0) chunk.mist.draw()
        }

        GLES30.glEnable(GLES30.GL_CULL_FACE)
        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
    }

    private fun drawCloudsAndBirds(boatX: Float, boatZ: Float, timeSec: Float) {
        // Keep the alpine sky clean & airy (no blocky sky slabs); soaring birds add gentle motion
        GLES30.glDisable(GLES30.GL_CULL_FACE)
        for (b in 0 until 6) {
            val flockCenterZ = boatZ - 75f - (b / 3) * 85f
            val orbitAngle = timeSec * (0.42f + (b % 3) * 0.06f) + b * 1.15f
            val radius = 18f + (b % 3) * 6f
            val bx = boatX + cos(orbitAngle) * radius
            val bz = flockCenterZ + sin(orbitAngle) * radius
            val by = 24f + (b % 3) * 4.5f + sin(timeSec * 1.6f + b) * 1.8f
            val headingDeg = -Math.toDegrees(orbitAngle.toDouble()).toFloat()
            val flapDeg = sin(timeSec * 8.5f + b * 1.7f) * 34f

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, bx, by, bz)
            Matrix.rotateM(modelMatrix, 0, headingDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, flapDeg, 0f, 0f, 1f)
            drawLowPolyMesh(birdRightWingMesh)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, bx, by, bz)
            Matrix.rotateM(modelMatrix, 0, headingDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, -flapDeg, 0f, 0f, 1f)
            drawLowPolyMesh(birdLeftWingMesh)
        }
        GLES30.glEnable(GLES30.GL_CULL_FACE)
    }

    private fun drawPlayerBoat(
        boatX: Float,
        bobY: Float,
        boatZ: Float,
        headingRad: Float,
        surgePitchDeg: Float,
        hullRollDeg: Float,
        camX: Float,
        camY: Float,
        camZ: Float,
    ) {
        GLES30.glUseProgram(lowPolyProg)
        bindCommonLighting(camX, camY, camZ)
        val yawDeg = -Math.toDegrees(headingRad.toDouble()).toFloat()

        Matrix.setIdentityM(boatBaseMatrix, 0)
        Matrix.translateM(boatBaseMatrix, 0, boatX, bobY, boatZ)
        Matrix.rotateM(boatBaseMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(boatBaseMatrix, 0, surgePitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(boatBaseMatrix, 0, hullRollDeg, 0f, 0f, 1f)

        // 1. Racing shell hull & wing riggers
        System.arraycopy(boatBaseMatrix, 0, modelMatrix, 0, 16)
        drawLowPolyMesh(boatHullMesh)

        // 2. Seated rower legs & athletic leaning torso matching Regatta Cockpit exact silhouette
        // Upper-left-rear alpine key light rotated with boat heading so rower's left shoulder is
        // warmly sunlit & right shoulder richly sculpted just like the concept art!
        val cosH = cos(headingRad); val sinH = sin(headingRad)
        val heroLx = -0.6776f * cosH - 0.3986f * sinH
        val heroLy = 0.6178f
        val heroLz = -0.6776f * sinH + 0.3986f * cosH
        GLES30.glUniform3f(lpLightDirLoc, heroLx, heroLy, heroLz)

        val seatSlideZ = 0.14f + smoothedHandle * 0.12f
        val hipY = 0.258f
        val torsoPitchDeg = -5f + smoothedHandle * 11f
        val pitchRad = Math.toRadians(torsoPitchDeg.toDouble()).toFloat()
        val cosP = cos(pitchRad)
        val sinP = sin(pitchRad)

        System.arraycopy(boatBaseMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, hipY, seatSlideZ)
        drawLowPolyMesh(rowerLegsMesh)

        System.arraycopy(boatBaseMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, hipY, seatSlideZ)
        Matrix.rotateM(modelMatrix, 0, torsoPitchDeg, 1f, 0f, 0f)
        if (useTexturedTorso && rowerTorsoTex != 0) {
            // Render crisp UV-mapped hero torso with baked muscle AO & anti-aliased "CREW" texture!
            GLES30.glUseProgram(texturedProg)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(tmModelLoc, 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(tmMvpLoc, 1, false, mvpMatrix, 0)
            GLES30.glUniform3f(tmTintLoc, 1f, 1f, 1f)
            GLES30.glUniform3f(tmLightDirLoc, heroLx, heroLy, heroLz)
            GLES30.glUniform3f(tmSunColorLoc, pack.sky.sun.r, pack.sky.sun.g, pack.sky.sun.b)
            GLES30.glUniform3f(tmFogColorLoc, pack.sky.fog.r, pack.sky.fog.g, pack.sky.fog.b)
            GLES30.glUniform1f(tmFogDensityLoc, pack.sky.fogDensity)
            GLES30.glUniform3f(tmCamPosLoc, camX, camY, camZ)
            GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, rowerTorsoTex)
            GLES30.glUniform1i(tmAlbedoLoc, 0)
            rowerTorsoTexMesh?.draw()
            // Restore lowPolyProg for head/cap & dynamic arms (keeping hero directional light!)
            GLES30.glUseProgram(lowPolyProg)
            bindCommonLighting(camX, camY, camZ)
            GLES30.glUniform3f(lpLightDirLoc, heroLx, heroLy, heroLz)
            drawLowPolyMesh(rowerHeadCapMesh)
        } else {
            drawLowPolyMesh(rowerBodyMesh)
        }

        // 3. Complete 100% collinear sculling oars + seamless 7-station faceted anatomical IK arms (zero seams!)
        val sweepDeg = 10f - smoothedHandle * 28f
        val sweepRad = Math.toRadians(sweepDeg.toDouble()).toFloat()
        val dipRad = Math.toRadians(smoothedDipDeg.toDouble()).toFloat()
        val baseLen = sqrt(1f + 0.28f * 0.28f)
        val localGripX = -0.52f / baseLen
        val localGripY = 0.52f * 0.28f / baseLen

        armBuilder.reset()
        for (side in listOf(-1f, 1f)) {
            val pinX = 0.88f * side
            val pinY = 0.50f
            val pinZ = -0.22f

            // Exact collinear inboard grip position matching rotated oar matrix (RotY(side*sweep) * RotZ(side*dip))
            val gx0 = localGripX * side
            val gy0 = localGripY
            val cDip = cos(dipRad * side); val sDip = sin(dipRad * side)
            val gx1 = gx0 * cDip - gy0 * sDip
            val gy1 = gx0 * sDip + gy0 * cDip
            val cSw = cos(sweepRad * side); val sSw = sin(sweepRad * side)
            val handX = pinX + gx1 * cSw
            val handY = pinY + gy1
            val handZ = pinZ - gx1 * sSw

            // Seamless 7-station sculpted athletic arm: inner trap -> deltoid cap -> insertion taper -> tricep belly -> elbow -> forearm -> hand!
            val shInX = 0.138f * side
            val shInY = hipY + (0.556f * cosP - (-0.010f) * sinP)
            val shInZ = seatSlideZ + (0.556f * sinP + (-0.010f) * cosP)

            val deltHiX = 0.210f * side
            val deltHiY = hipY + (0.542f * cosP - (-0.012f) * sinP)
            val deltHiZ = seatSlideZ + (0.542f * sinP + (-0.012f) * cosP)

            val deltLoX = 0.272f * side
            val deltLoY = hipY + (0.484f * cosP - (-0.024f) * sinP)
            val deltLoZ = seatSlideZ + (0.484f * sinP + (-0.024f) * cosP)

            val elbowX = deltLoX + side * (0.064f + smoothedHandle * 0.026f)
            val elbowY = handY - 0.012f - smoothedHandle * 0.012f
            val elbowZ = handZ + 0.070f + smoothedHandle * 0.045f

            val tricepX = (deltLoX + elbowX) * 0.5f + side * 0.012f
            val tricepY = (deltLoY + elbowY) * 0.5f + 0.012f
            val tricepZ = (deltLoZ + elbowZ) * 0.5f + 0.010f

            val foreX = elbowX * 0.48f + handX * 0.52f
            val foreY = elbowY * 0.48f + handY * 0.52f
            val foreZ = elbowZ * 0.48f + handZ * 0.52f

            armPts[0][0] = shInX;   armPts[0][1] = shInY;   armPts[0][2] = shInZ
            armPts[1][0] = deltHiX; armPts[1][1] = deltHiY; armPts[1][2] = deltHiZ
            armPts[2][0] = deltLoX; armPts[2][1] = deltLoY; armPts[2][2] = deltLoZ
            armPts[3][0] = tricepX; armPts[3][1] = tricepY; armPts[3][2] = tricepZ
            armPts[4][0] = elbowX;  armPts[4][1] = elbowY;  armPts[4][2] = elbowZ
            armPts[5][0] = foreX;   armPts[5][1] = foreY;   armPts[5][2] = foreZ
            armPts[6][0] = handX;   armPts[6][1] = handY;   armPts[6][2] = handZ
            armBuilder.addFacetedChain(armPts, armRadii, sides = 8, colors = armColors, phase = 0.5f)
        }
        System.arraycopy(boatBaseMatrix, 0, modelMatrix, 0, 16)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(lpModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(lpMvpLoc, 1, false, mvpMatrix, 0)
        dynamicArmsMesh.updateAndDraw(armBuilder)

        // Restore world light for collinear sculling oars
        bindCommonLighting(camX, camY, camZ)
        for (side in listOf(-1f, 1f)) {
            System.arraycopy(boatBaseMatrix, 0, modelMatrix, 0, 16)
            Matrix.translateM(modelMatrix, 0, 0.88f * side, 0.50f, -0.22f)
            Matrix.rotateM(modelMatrix, 0, sweepDeg * side, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, smoothedDipDeg * side, 0f, 0f, 1f)
            Matrix.rotateM(modelMatrix, 0, smoothedFeatherDeg, 1f, 0f, 0f)
            drawLowPolyMesh(if (side > 0f) rightOarMesh else leftOarMesh)
        }
    }

    /** Draws a unit-length (+Z 0..1) mesh stretched cleanly from (x0,y0,z0) to (x1,y1,z1) in boat space. */
    private fun drawBoatLocalSegment(
        mesh: GpuMesh?,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
    ) {
        if (mesh == null) return
        val dx = x1 - x0
        val dy = y1 - y0
        val dz = z1 - z0
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        if (len < 1e-4f) return
        val fzX = dx / len; val fzY = dy / len; val fzZ = dz / len

        val refX = if (abs(fzY) < 0.9f) 0f else 1f
        val refY = if (abs(fzY) < 0.9f) 1f else 0f
        var rx = refY * fzZ - 0f * fzY
        var ry = 0f * fzX - refX * fzZ
        var rz = refX * fzY - refY * fzX
        val rLen = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-5f)
        rx /= rLen; ry /= rLen; rz /= rLen

        val ux = fzY * rz - fzZ * ry
        val uy = fzZ * rx - fzX * rz
        val uz = fzX * ry - fzY * rx

        // Column-major 4x4 local segment matrix: col0=right, col1=up, col2=forward*len, col3=origin
        segMatrix[0] = rx;      segMatrix[1] = ry;      segMatrix[2] = rz;      segMatrix[3] = 0f
        segMatrix[4] = ux;      segMatrix[5] = uy;      segMatrix[6] = uz;      segMatrix[7] = 0f
        segMatrix[8] = dx;      segMatrix[9] = dy;      segMatrix[10] = dz;     segMatrix[11] = 0f
        segMatrix[12] = x0;     segMatrix[13] = y0;     segMatrix[14] = z0;     segMatrix[15] = 1f

        Matrix.multiplyMM(modelMatrix, 0, boatBaseMatrix, 0, segMatrix, 0)
        drawLowPolyMesh(mesh)
    }

    private fun updateAndDrawParticles(
        boatX: Float,
        boatZ: Float,
        headingRad: Float,
        state: RiverSceneState,
        dtSec: Float,
        camX: Float,
        camY: Float,
        camZ: Float,
    ) {
        val cosH = cos(headingRad)
        val sinH = sin(headingRad)
        val sweepRad = Math.toRadians((10f - smoothedHandle * 28f).toDouble()).toFloat()
        val oarReach = 0.96f

        val rightLocalX = 0.88f + cos(sweepRad) * oarReach
        val rightLocalZ = -0.22f - sin(sweepRad) * oarReach
        val leftLocalX = -0.88f - cos(sweepRad) * oarReach
        val leftLocalZ = -0.22f - sin(sweepRad) * oarReach

        val rx = boatX + rightLocalX * cosH - rightLocalZ * sinH
        val rz = boatZ + rightLocalX * sinH + rightLocalZ * cosH
        val lx = boatX + leftLocalX * cosH - leftLocalZ * sinH
        val lz = boatZ + leftLocalX * sinH + leftLocalZ * cosH

        val powerScale = (0.7f + smoothedWatts / 220f).coerceIn(0.6f, 2.0f)

        if (state.strokePhase == StrokePhase.Drive && prevStrokePhase != StrokePhase.Drive) {
            particles.spawnBurst(rx, 0.08f, rz, 10, 2.1f * powerScale, 2.7f * powerScale, pack.water.foam, 0.16f)
            particles.spawnBurst(lx, 0.08f, lz, 10, 2.1f * powerScale, 2.7f * powerScale, pack.water.foam, 0.16f)
        }
        prevStrokePhase = state.strokePhase

        if (state.strokePhase == StrokePhase.Drive && state.boatSpeedMps > 0.4f) {
            splashEmitAccumSec += dtSec
            if (splashEmitAccumSec >= 0.055f) {
                splashEmitAccumSec = 0f
                particles.spawnBurst(rx, 0.06f, rz, 3, 1.5f * powerScale, 1.9f * powerScale, pack.water.foam, 0.12f)
                particles.spawnBurst(lx, 0.06f, lz, 3, 1.5f * powerScale, 1.9f * powerScale, pack.water.foam, 0.12f)
            }
        }

        if (state.boatSpeedMps > 2.2f || state.inRapids) {
            bowSprayAccumSec += dtSec
            val interval = if (state.inRapids) 0.055f else 0.11f
            if (bowSprayAccumSec >= interval) {
                bowSprayAccumSec = 0f
                val bowX = boatX + 4.6f * sinH
                val bowZ = boatZ - 4.6f * cosH
                particles.spawnBurst(
                    bowX, 0.14f, bowZ,
                    if (state.inRapids) 3 else 1,
                    1.6f, if (state.inRapids) 2.2f else 1.4f,
                    pack.water.foam, 0.10f,
                )
            }
        }

        particles.update(dtSec)
        if (particles.activeCount > 0) {
            GLES30.glUseProgram(lowPolyProg)
            bindCommonLighting(camX, camY, camZ)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(lpModelLoc, 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(lpMvpLoc, 1, false, mvpMatrix, 0)
            particles.uploadAndDraw()
        }
    }

    private fun drawGhostBoats(
        state: RiverSceneState,
        timeSec: Float,
        camX: Float,
        camY: Float,
        camZ: Float,
    ) {
        val ghosts = state.ghosts
        if (ghosts.isEmpty()) {
            maybePostProjectedTags(emptyList())
            return
        }

        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(ghostProg)
        GLES30.glUniform3f(gCamPosLoc, camX, camY, camZ)
        GLES30.glUniform1f(gTimeLoc, timeSec)

        val projected = ArrayList<ProjectedGhostTag>(ghosts.size)

        for (g in ghosts) {
            val relDist = g.distanceMeters - visualDistanceM
            if (relDist < -12f || relDist > 220f) continue
            val s = spline.sampleAt(g.distanceMeters)
            val gx = s.x + g.lateralLaneOffset
            val gz = -g.distanceMeters
            val gy = 0.08f + sin(timeSec * 2.5f + g.id) * 0.04f
            val yawDeg = -Math.toDegrees(s.headingRad.toDouble()).toFloat()

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, gx, gy, gz)
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            drawGhostMesh(ghostBodyMesh)

            val ghostCycle = (timeSec * 0.42f + g.id * 0.37f) % 1f
            val ghostSweepDeg = 24f - (0.5f - 0.5f * cos(ghostCycle * 2f * PI.toFloat())) * 52f
            val ghostDipDeg = if (ghostCycle < 0.38f) -5f else 9f

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, gx, gy, gz)
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.translateM(modelMatrix, 0, 0.84f, 0.45f, -0.30f)
            Matrix.rotateM(modelMatrix, 0, ghostSweepDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, ghostDipDeg, 0f, 0f, 1f)
            drawGhostMesh(ghostRightOarMesh)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, gx, gy, gz)
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.translateM(modelMatrix, 0, -0.84f, 0.45f, -0.30f)
            Matrix.rotateM(modelMatrix, 0, -ghostSweepDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, -ghostDipDeg, 0f, 0f, 1f)
            drawGhostMesh(ghostLeftOarMesh)

            worldPt[0] = gx
            worldPt[1] = gy + 1.9f
            worldPt[2] = gz
            worldPt[3] = 1f
            Matrix.multiplyMV(clipPt, 0, vpMatrix, 0, worldPt, 0)
            if (clipPt[3] > 0.5f) {
                val ndcX = clipPt[0] / clipPt[3]
                val ndcY = clipPt[1] / clipPt[3]
                if (ndcX in -0.85f..0.85f && ndcY in -0.65f..0.80f) {
                    projected.add(
                        ProjectedGhostTag(
                            id = g.id,
                            name = g.name,
                            deltaMeters = g.deltaFromPlayerM,
                            colorHex = g.colorHex,
                            screenX = ndcX * 0.5f + 0.5f,
                            screenY = 0.5f - ndcY * 0.5f,
                        ),
                    )
                }
            }
        }

        GLES30.glDepthMask(true)
        GLES30.glDisable(GLES30.GL_BLEND)
        maybePostProjectedTags(projected)
    }

    private fun maybePostProjectedTags(tags: List<ProjectedGhostTag>) {
        if (tags.isEmpty() && lastPostedGhostEmpty) return
        val now = System.currentTimeMillis()
        if (now - lastProjectionPostMs >= 50L) {
            lastProjectionPostMs = now
            lastPostedGhostEmpty = tags.isEmpty()
            onGhostTagsProjected(tags)
        }
    }

    private fun bindCommonLighting(camX: Float, camY: Float, camZ: Float) {
        GLES30.glUniform3f(lpLightDirLoc, -0.36f, 0.80f, -0.48f)
        GLES30.glUniform3f(lpSunColorLoc, pack.sky.sun.r, pack.sky.sun.g, pack.sky.sun.b)
        GLES30.glUniform3f(lpFogColorLoc, pack.sky.fog.r, pack.sky.fog.g, pack.sky.fog.b)
        GLES30.glUniform1f(lpFogDensityLoc, pack.sky.fogDensity)
        GLES30.glUniform3f(lpCamPosLoc, camX, camY, camZ)
    }

    private fun drawLowPolyMesh(mesh: GpuMesh?) {
        if (mesh == null) return
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(lpModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(lpMvpLoc, 1, false, mvpMatrix, 0)
        mesh.draw()
    }

    private fun drawGhostMesh(mesh: GpuMesh?) {
        if (mesh == null) return
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(gModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(gMvpLoc, 1, false, mvpMatrix, 0)
        mesh.draw()
    }

    private fun rebuildPlayerMeshesIfNeeded(state: RiverSceneState) {
        val sig = "${state.hullColorHex}|${state.trimColorHex}|${state.deckColorHex}|${state.bladeColorHex}|${state.jerseyColorHex}|${state.capColorHex}"
        if (sig == lastVisualSignature) return
        lastVisualSignature = sig
        boatHullMesh?.release()
        rowerLegsMesh?.release()
        rowerBodyMesh?.release()
        rowerHeadCapMesh?.release()
        leftOarMesh?.release()
        rightOarMesh?.release()

        val jerseyColor = ColorRgb.fromHex(state.jerseyColorHex)
        val capColor = ColorRgb.fromHex(state.capColorHex)
        useTexturedTorso = state.jerseyColorHex.equals("#1D78B4", ignoreCase = true)
        boatHullMesh = GpuMesh.upload(
            LowPolyMeshes.buildBoatHull(
                hullColor = ColorRgb.fromHex(state.hullColorHex),
                trimColor = ColorRgb.fromHex(state.trimColorHex),
                deckColor = ColorRgb.fromHex(state.deckColorHex),
            ),
        )
        rowerLegsMesh = GpuMesh.upload(LowPolyMeshes.buildRowerLegs(jerseyColor))
        rowerBodyMesh = GpuMesh.upload(
            LowPolyMeshes.buildRowerUpperBody(
                jerseyColor = jerseyColor,
                capColor = capColor,
            ),
        )
        rowerHeadCapMesh = GpuMesh.upload(LowPolyMeshes.buildRowerHeadAndCap(capColor))
        val blade = ColorRgb.fromHex(state.bladeColorHex)
        rightOarMesh = GpuMesh.upload(LowPolyMeshes.buildOarOutboard(blade, 1f))
        leftOarMesh = GpuMesh.upload(LowPolyMeshes.buildOarOutboard(blade, -1f))
    }

    private fun uploadSkyQuad(): Int {
        val quad = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val ids = IntArray(1)
        GLES30.glGenBuffers(1, ids, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
        val buf = ByteBuffer.allocateDirect(quad.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(quad)
            position(0)
        }
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, quad.size * 4, buf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, 0)
        return ids[0]
    }
}

class RiverSurfaceView(
    context: Context,
    pack: WaterwayPack,
    spline: RiverSpline,
    repository: WaterwayRepository,
    stateRef: AtomicReference<RiverSceneState>,
    onGhostTagsProjected: (List<ProjectedGhostTag>) -> Unit,
) : GLSurfaceView(context) {
    init {
        setEGLContextClientVersion(3)
        // Render 3D scene at 720p hardware-upscaled while Compose HUD stays crisp native 1080p (~2.25x GPU boost!)
        holder.setFixedSize(1280, 720)
        preserveEGLContextOnPause = true
        setRenderer(RiverGLRenderer(context, pack, spline, repository, stateRef, onGhostTagsProjected))
        renderMode = RENDERMODE_CONTINUOUSLY
    }
}
