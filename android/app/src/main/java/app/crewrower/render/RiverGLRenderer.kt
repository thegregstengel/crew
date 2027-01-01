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
import kotlin.math.cos
import kotlin.math.sin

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
 * OpenGL ES 3.0 renderer implementing Layout #2B close-up 3rd-person camera
 * (starting right behind the seated rower looking forward out to the pointed bow),
 * 120 Hz handle-driven rower/oar animation, 3D oar/bow splash particles, animated
 * cascading waterfalls, drifting low-poly clouds, soaring flapping birds, and
 * animated rowing family ghost shells with 2D screen-space label projection.
 */
class RiverGLRenderer(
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
        val waterfalls: GpuMesh,
    )

    private var skyProg = 0
    private var lowPolyProg = 0
    private var waterProg = 0
    private var waterfallProg = 0
    private var ghostProg = 0
    private var skyVbo = 0

    private var chunks: List<ChunkGpu> = emptyList()
    private var boatHullMesh: GpuMesh? = null
    private var rowerLegsMesh: GpuMesh? = null
    private var rowerBodyMesh: GpuMesh? = null
    private var leftOarMesh: GpuMesh? = null
    private var rightOarMesh: GpuMesh? = null
    private var ghostBodyMesh: GpuMesh? = null
    private var ghostLeftOarMesh: GpuMesh? = null
    private var ghostRightOarMesh: GpuMesh? = null
    private var cloudMesh: GpuMesh? = null
    private var birdLeftWingMesh: GpuMesh? = null
    private var birdRightWingMesh: GpuMesh? = null
    private var lastVisualSignature = ""

    private val particles = SplashParticleSystem(150)

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)

    private var startTimeNs = System.nanoTime()
    private var lastFrameNs = startTimeNs
    private var smoothedHandle = 0f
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
        waterProg = ShaderLibrary.linkProgram(ShaderLibrary.WATER_VERTEX, ShaderLibrary.WATER_FRAGMENT)
        waterfallProg = ShaderLibrary.linkProgram(ShaderLibrary.LOWPOLY_VERTEX, ShaderLibrary.WATERFALL_FRAGMENT)
        ghostProg = ShaderLibrary.linkProgram(ShaderLibrary.LOWPOLY_VERTEX, ShaderLibrary.GHOST_FRAGMENT)

        skyVbo = uploadSkyQuad()
        particles.initGpu()

        val cpuChunks = RiverWorldBuilder.buildChunks(pack, spline, repository)
        chunks = cpuChunks.map {
            ChunkGpu(
                startM = it.startM,
                endM = it.endM,
                terrain = GpuMesh.upload(it.terrainMesh),
                water = GpuMesh.upload(it.waterMesh),
                waterfalls = GpuMesh.upload(it.waterfallMesh),
            )
        }

        val ghostTint = ColorRgb(0.24f, 0.90f, 0.98f)
        ghostBodyMesh = GpuMesh.upload(LowPolyMeshes.buildGhostBoatBody(ghostTint))
        ghostRightOarMesh = GpuMesh.upload(LowPolyMeshes.buildOar(ghostTint, 1f))
        ghostLeftOarMesh = GpuMesh.upload(LowPolyMeshes.buildOar(ghostTint, -1f))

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

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 54f, aspect, 0.2f, 560f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val state = stateRef.get()
        rebuildPlayerMeshesIfNeeded(state)

        val nowNs = System.nanoTime()
        val dtSec = ((nowNs - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
        lastFrameNs = nowNs
        val timeSec = (nowNs - startTimeNs) / 1_000_000_000f

        smoothedHandle += (state.handlePositionNorm - smoothedHandle) * 0.35f
        smoothedWatts += (state.instantWatts - smoothedWatts) * 0.18f

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)

        // 1. Sky backdrop
        drawSky()

        // 2. Close-up 3rd-person camera right behind the rower looking forward to the bow
        val sample = spline.sampleAt(state.distanceMeters)
        val boatX = sample.x
        val boatZ = -state.distanceMeters
        val bobY = sin(timeSec * (if (state.inRapids) 6.5f else 2.2f)) * (if (state.inRapids) 0.08f else 0.025f)
        val surgePullback = (smoothedWatts / 450f).coerceIn(0f, 0.22f)

        val fwdX = sample.tangentX
        val fwdZ = sample.tangentZ
        val camDistBack = 2.68f + surgePullback
        val camX = boatX - fwdX * camDistBack
        val camY = 1.66f + bobY * 0.35f
        val camZ = boatZ - fwdZ * camDistBack

        val lookX = boatX + fwdX * 24f
        val lookY = 0.72f
        val lookZ = boatZ + fwdZ * 24f

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        val minVisible = state.distanceMeters - 60f
        val maxVisible = state.distanceMeters + 460f

        // 3. Draw visible low-poly terrain & landmark chunks
        GLES30.glUseProgram(lowPolyProg)
        bindCommonLighting(lowPolyProg, camX, camY, camZ)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(lowPolyProg, "uModel"), 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(lowPolyProg, "uMvp"), 1, false, mvpMatrix, 0)
        for (chunk in chunks) {
            if (chunk.endM < minVisible || chunk.startM > maxVisible) continue
            chunk.terrain.draw()
        }

        // 4. Draw drifting low-poly clouds and soaring flapping birds
        drawCloudsAndBirds(boatX, boatZ, timeSec)

        // 5. Draw animated cascading waterfalls
        drawWaterfalls(minVisible, maxVisible, timeSec, camX, camY, camZ)

        // 6. Draw animated flowing river water
        GLES30.glUseProgram(waterProg)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(waterProg, "uMvp"), 1, false, vpMatrix, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(waterProg, "uTime"), timeSec)
        GLES30.glUniform1f(
            GLES30.glGetUniformLocation(waterProg, "uFlowSpeed"),
            pack.water.flowSpeed * (if (state.inRapids) 1.55f else 1f),
        )
        GLES30.glUniform1f(
            GLES30.glGetUniformLocation(waterProg, "uWaveHeight"),
            pack.water.waveHeight * (if (state.inRapids) 1.8f else 1f),
        )
        GLES30.glUniform3f(GLES30.glGetUniformLocation(waterProg, "uFoamColor"), pack.water.foam.r, pack.water.foam.g, pack.water.foam.b)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(waterProg, "uSunColor"), pack.sky.sun.r, pack.sky.sun.g, pack.sky.sun.b)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(waterProg, "uFogColor"), pack.sky.fog.r, pack.sky.fog.g, pack.sky.fog.b)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(waterProg, "uFogDensity"), pack.sky.fogDensity)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(waterProg, "uCamPos"), camX, camY, camZ)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(waterProg, "uBoatPos"), boatX, 0f, boatZ)
        GLES30.glUniform1f(
            GLES30.glGetUniformLocation(waterProg, "uWakeStrength"),
            (0.45f + state.boatSpeedMps * 0.16f + smoothedWatts / 320f).coerceIn(0.35f, 1.35f),
        )
        for (chunk in chunks) {
            if (chunk.endM < minVisible || chunk.startM > maxVisible) continue
            chunk.water.draw()
        }

        // 7. Draw player shell, leaning rower, and 120 Hz handle-driven oars
        drawPlayerBoat(boatX, bobY, boatZ, sample.headingRad, state, camX, camY, camZ)

        // 8. Spawn & draw 3D oar-blade splashes and bow spray particles
        updateAndDrawParticles(boatX, boatZ, sample.headingRad, state, dtSec, camX, camY, camZ)

        // 9. Draw translucent glowing rowing family ghost boats + project HUD tags
        drawGhostBoats(state, timeSec, camX, camY, camZ)
    }

    private fun drawSky() {
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDepthMask(false)
        GLES30.glUseProgram(skyProg)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(skyProg, "uZenith"), pack.sky.zenith.r, pack.sky.zenith.g, pack.sky.zenith.b)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(skyProg, "uHorizon"), pack.sky.horizon.r, pack.sky.horizon.g, pack.sky.horizon.b)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(skyProg, "uSunColor"), pack.sky.sun.r, pack.sky.sun.g, pack.sky.sun.b)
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
        GLES30.glUseProgram(waterfallProg)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(waterfallProg, "uModel"), 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(waterfallProg, "uMvp"), 1, false, mvpMatrix, 0)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(waterfallProg, "uTime"), timeSec)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(waterfallProg, "uFoamColor"), pack.water.foam.r, pack.water.foam.g, pack.water.foam.b)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(waterfallProg, "uFogColor"), pack.sky.fog.r, pack.sky.fog.g, pack.sky.fog.b)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(waterfallProg, "uFogDensity"), pack.sky.fogDensity)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(waterfallProg, "uCamPos"), camX, camY, camZ)
        for (chunk in chunks) {
            if (chunk.endM < minVisible || chunk.startM > maxVisible) continue
            if (chunk.waterfalls.vertexCount > 0) {
                chunk.waterfalls.draw()
            }
        }
    }

    private fun drawCloudsAndBirds(boatX: Float, boatZ: Float, timeSec: Float) {
        // Drifting low-poly clouds spread across the valley ahead
        val cloudSpan = 420f
        for (i in 0 until 12) {
            val zSlot = ((i * 37f + timeSec * 1.2f) % cloudSpan)
            val cz = boatZ - 55f - zSlot
            val lateralBase = ((i * 53 % 170) - 85).toFloat()
            val cx = boatX + lateralBase + sin(timeSec * 0.08f + i) * 14f
            val cy = 58f + (i % 4) * 9.5f
            val scale = 0.85f + (i % 3) * 0.35f

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, cx, cy, cz)
            Matrix.scaleM(modelMatrix, 0, scale, scale * 0.8f, scale)
            drawWithModel(lowPolyProg, cloudMesh)
        }

        // Soaring flapping low-poly bird flocks circling above the river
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

            // Right wing
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, bx, by, bz)
            Matrix.rotateM(modelMatrix, 0, headingDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, flapDeg, 0f, 0f, 1f)
            drawWithModel(lowPolyProg, birdRightWingMesh)

            // Left wing
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, bx, by, bz)
            Matrix.rotateM(modelMatrix, 0, headingDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, -flapDeg, 0f, 0f, 1f)
            drawWithModel(lowPolyProg, birdLeftWingMesh)
        }
        GLES30.glEnable(GLES30.GL_CULL_FACE)
    }

    private fun drawPlayerBoat(
        boatX: Float,
        bobY: Float,
        boatZ: Float,
        headingRad: Float,
        state: RiverSceneState,
        camX: Float,
        camY: Float,
        camZ: Float,
    ) {
        GLES30.glUseProgram(lowPolyProg)
        bindCommonLighting(lowPolyProg, camX, camY, camZ)
        val yawDeg = -Math.toDegrees(headingRad.toDouble()).toFloat()

        // Hull
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, boatX, bobY, boatZ)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        drawWithModel(lowPolyProg, boatHullMesh)

        // Rower seated legs + leaning torso (leans forward at catch, back at finish)
        val seatSlideZ = 0.06f + smoothedHandle * 0.28f
        val torsoPitchDeg = -18f + smoothedHandle * 32f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, boatX, bobY, boatZ)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, 0.16f, seatSlideZ)
        drawWithModel(lowPolyProg, rowerLegsMesh)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, boatX, bobY, boatZ)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, 0.24f, seatSlideZ)
        Matrix.rotateM(modelMatrix, 0, torsoPitchDeg, 1f, 0f, 0f)
        drawWithModel(lowPolyProg, rowerBodyMesh)

        // Oars sweep symmetrically from wing rigger oarlocks & lift cleanly on recovery
        val sweepDeg = -28f + smoothedHandle * 56f
        val dipDeg = if (state.strokePhase == StrokePhase.Recovery) 10f else -5f

        // Right oar
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, boatX, bobY, boatZ)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, 0.84f, 0.45f, -0.30f)
        Matrix.rotateM(modelMatrix, 0, sweepDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, dipDeg, 0f, 0f, 1f)
        drawWithModel(lowPolyProg, rightOarMesh)

        // Left oar
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, boatX, bobY, boatZ)
        Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, -0.84f, 0.45f, -0.30f)
        Matrix.rotateM(modelMatrix, 0, -sweepDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, -dipDeg, 0f, 0f, 1f)
        drawWithModel(lowPolyProg, leftOarMesh)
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
        val sweepRad = Math.toRadians((-28f + smoothedHandle * 56f).toDouble()).toFloat()
        val oarReach = 2.32f

        // Compute world coordinates of left & right oar blade tips
        val rightLocalX = 0.84f + cos(sweepRad) * oarReach
        val rightLocalZ = -0.30f - sin(sweepRad) * oarReach
        val leftLocalX = -0.84f - cos(sweepRad) * oarReach
        val leftLocalZ = -0.30f - sin(sweepRad) * oarReach

        val rx = boatX + rightLocalX * cosH - rightLocalZ * sinH
        val rz = boatZ + rightLocalX * sinH + rightLocalZ * cosH
        val lx = boatX + leftLocalX * cosH - leftLocalZ * sinH
        val lz = boatZ + leftLocalX * sinH + leftLocalZ * cosH

        val powerScale = (0.7f + smoothedWatts / 220f).coerceIn(0.6f, 2.0f)

        // Catch entry burst (moment blades drop into the water!)
        if (state.strokePhase == StrokePhase.Drive && prevStrokePhase != StrokePhase.Drive) {
            particles.spawnBurst(rx, 0.08f, rz, 7, 1.8f * powerScale, 2.4f * powerScale, pack.water.foam, 0.14f)
            particles.spawnBurst(lx, 0.08f, lz, 7, 1.8f * powerScale, 2.4f * powerScale, pack.water.foam, 0.14f)
        }
        prevStrokePhase = state.strokePhase

        // Continuous drive spray off both blades while pulling hard
        if (state.strokePhase == StrokePhase.Drive && state.boatSpeedMps > 0.5f) {
            splashEmitAccumSec += dtSec
            if (splashEmitAccumSec >= 0.065f) {
                splashEmitAccumSec = 0f
                particles.spawnBurst(rx, 0.06f, rz, 2, 1.3f * powerScale, 1.7f * powerScale, pack.water.foam, 0.11f)
                particles.spawnBurst(lx, 0.06f, lz, 2, 1.3f * powerScale, 1.7f * powerScale, pack.water.foam, 0.11f)
            }
        }

        // Bow wave spray when moving fast or cutting through rapids
        if (state.boatSpeedMps > 2.2f || state.inRapids) {
            bowSprayAccumSec += dtSec
            val interval = if (state.inRapids) 0.055f else 0.11f
            if (bowSprayAccumSec >= interval) {
                bowSprayAccumSec = 0f
                val bowX = boatX + 4.1f * sinH
                val bowZ = boatZ - 4.1f * cosH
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
            bindCommonLighting(lowPolyProg, camX, camY, camZ)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(lowPolyProg, "uModel"), 1, false, modelMatrix, 0)
            GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(lowPolyProg, "uMvp"), 1, false, mvpMatrix, 0)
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
        GLES30.glUniform3f(GLES30.glGetUniformLocation(ghostProg, "uCamPos"), camX, camY, camZ)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(ghostProg, "uTime"), timeSec)

        val projected = ArrayList<ProjectedGhostTag>(ghosts.size)
        val worldPt = FloatArray(4)
        val clipPt = FloatArray(4)

        for (g in ghosts) {
            val relDist = g.distanceMeters - state.distanceMeters
            if (relDist < -12f || relDist > 220f) continue
            val s = spline.sampleAt(g.distanceMeters)
            val gx = s.x + g.lateralLaneOffset
            val gz = -g.distanceMeters
            val gy = 0.08f + sin(timeSec * 2.5f + g.id) * 0.04f
            val yawDeg = -Math.toDegrees(s.headingRad.toDouble()).toFloat()

            // Ghost shell & silhouette body
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, gx, gy, gz)
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            drawWithModel(ghostProg, ghostBodyMesh)

            // Rhythmic animated rowing oars on every ghost shell!
            val ghostCycle = (timeSec * 0.42f + g.id * 0.37f) % 1f
            val ghostSweepDeg = -26f + (0.5f - 0.5f * cos(ghostCycle * 2f * PI.toFloat())) * 52f
            val ghostDipDeg = if (ghostCycle < 0.35f) -6f else 10f

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, gx, gy, gz)
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.translateM(modelMatrix, 0, 0.84f, 0.45f, -0.30f)
            Matrix.rotateM(modelMatrix, 0, ghostSweepDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, ghostDipDeg, 0f, 0f, 1f)
            drawWithModel(ghostProg, ghostRightOarMesh)

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, gx, gy, gz)
            Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
            Matrix.translateM(modelMatrix, 0, -0.84f, 0.45f, -0.30f)
            Matrix.rotateM(modelMatrix, 0, -ghostSweepDeg, 0f, 1f, 0f)
            Matrix.rotateM(modelMatrix, 0, -ghostDipDeg, 0f, 0f, 1f)
            drawWithModel(ghostProg, ghostLeftOarMesh)

            // Project point 1.9m above ghost boat for floating pill label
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

    private fun bindCommonLighting(program: Int, camX: Float, camY: Float, camZ: Float) {
        GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uLightDir"), 0.42f, 0.78f, -0.46f)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uSunColor"), pack.sky.sun.r, pack.sky.sun.g, pack.sky.sun.b)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uFogColor"), pack.sky.fog.r, pack.sky.fog.g, pack.sky.fog.b)
        GLES30.glUniform1f(GLES30.glGetUniformLocation(program, "uFogDensity"), pack.sky.fogDensity)
        GLES30.glUniform3f(GLES30.glGetUniformLocation(program, "uCamPos"), camX, camY, camZ)
    }

    private fun drawWithModel(program: Int, mesh: GpuMesh?) {
        if (mesh == null) return
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(program, "uModel"), 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(GLES30.glGetUniformLocation(program, "uMvp"), 1, false, mvpMatrix, 0)
        mesh.draw()
    }

    private fun rebuildPlayerMeshesIfNeeded(state: RiverSceneState) {
        val sig = "${state.hullColorHex}|${state.trimColorHex}|${state.deckColorHex}|${state.bladeColorHex}|${state.jerseyColorHex}|${state.capColorHex}"
        if (sig == lastVisualSignature) return
        lastVisualSignature = sig
        boatHullMesh?.release()
        rowerLegsMesh?.release()
        rowerBodyMesh?.release()
        leftOarMesh?.release()
        rightOarMesh?.release()

        val jerseyColor = ColorRgb.fromHex(state.jerseyColorHex)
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
                capColor = ColorRgb.fromHex(state.capColorHex),
            ),
        )
        val blade = ColorRgb.fromHex(state.bladeColorHex)
        rightOarMesh = GpuMesh.upload(LowPolyMeshes.buildOar(blade, 1f))
        leftOarMesh = GpuMesh.upload(LowPolyMeshes.buildOar(blade, -1f))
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
        preserveEGLContextOnPause = true
        setRenderer(RiverGLRenderer(pack, spline, repository, stateRef, onGhostTagsProjected))
        renderMode = RENDERMODE_CONTINUOUSLY
    }
}
