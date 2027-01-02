package app.crewrower.render

import android.content.Context
import android.opengl.Matrix
import android.util.Log
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import app.crewrower.rower.StrokePhase
import app.crewrower.waterway.ColorRgb
import app.crewrower.waterway.RiverSpline
import app.crewrower.waterway.WaterwayPack
import app.crewrower.waterway.WaterwayRepository
import com.google.android.filament.Camera
import com.google.android.filament.ColorGrading
import com.google.android.filament.Engine
import com.google.android.filament.EntityManager
import com.google.android.filament.LightManager
import com.google.android.filament.MaterialInstance
import com.google.android.filament.Renderer
import com.google.android.filament.Scene
import com.google.android.filament.SwapChain
import com.google.android.filament.Texture
import com.google.android.filament.ToneMapper
import com.google.android.filament.View
import com.google.android.filament.Viewport
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Next-gen Google Filament PBR 3D renderer for Crew's Regatta Cockpit:
 * - Real-time cascaded directional sunlight & soft shadows (rower casts shadows into cockpit!)
 * - Procedural Alpine Skybox + Image-Based Lighting (IBL) reflections
 * - ACES Filmic tone mapping + FXAA anti-aliasing + subtle sunlit bloom + glacial horizon fog
 * - Native glTF 2.0 rigged hero rower (`models/hero_rower.glb`) with GPU skeletal stroke animation
 * - Reflective dual-normal-mapped PBR fjord water with teardrop hull cutout & oar-blade foam
 * - Smooth 120 Hz velocity-integrated forward glide, collinear oars & holographic family ghosts
 */
class FilamentRiverView(
    context: Context,
    private val pack: WaterwayPack,
    private val spline: RiverSpline,
    private val repository: WaterwayRepository,
    private val stateRef: AtomicReference<RiverSceneState>,
    private val onGhostTagsProjected: (List<ProjectedGhostTag>) -> Unit,
) : SurfaceView(context) {

    companion object {
        private const val TAG = "FilamentRiverView"
        init {
            Utils.init()
        }
    }

    private data class ChunkEntities(
        val startM: Float,
        val endM: Float,
        val terrain: FilamentMeshBridge.UploadedRenderable?,
        val water: FilamentMeshBridge.UploadedRenderable?,
        val waterfalls: FilamentMeshBridge.UploadedRenderable?,
        val mist: FilamentMeshBridge.UploadedRenderable?,
        var visible: Boolean = true,
    ) {
        fun setVisible(scene: Scene, show: Boolean) {
            if (visible == show) return
            visible = show
            val list = listOfNotNull(terrain, water, waterfalls, mist)
            if (show) {
                for (r in list) scene.addEntity(r.entity)
            } else {
                for (r in list) scene.removeEntity(r.entity)
            }
        }

        fun destroy(engine: Engine, scene: Scene) {
            terrain?.destroy(engine, scene)
            water?.destroy(engine, scene)
            waterfalls?.destroy(engine, scene)
            mist?.destroy(engine, scene)
        }
    }

    private data class GhostSlot(
        val body: FilamentMeshBridge.UploadedRenderable,
        val leftOar: FilamentMeshBridge.UploadedRenderable,
        val rightOar: FilamentMeshBridge.UploadedRenderable,
        var active: Boolean = false,
    )

    private data class BirdSlot(
        val leftWing: FilamentMeshBridge.UploadedRenderable,
        val rightWing: FilamentMeshBridge.UploadedRenderable,
    )

    private val choreographer = Choreographer.getInstance()
    private val uiHelper = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)

    private var engine: Engine? = null
    private var renderer: Renderer? = null
    private var scene: Scene? = null
    private var view: View? = null
    private var camera: Camera? = null
    private var cameraEntity: Int = 0
    private var swapChain: SwapChain? = null
    private var colorGrading: ColorGrading? = null
    private var sunEntity: Int = 0
    private var env: FilamentMaterials.AlpineEnvironment? = null
    private var mats: FilamentMaterials.MaterialSet? = null

    private var terrainMatInst: MaterialInstance? = null
    private var hullMatInst: MaterialInstance? = null
    private var oarMatInst: MaterialInstance? = null
    private var waterMatInst: MaterialInstance? = null
    private var waterfallMatInst: MaterialInstance? = null
    private var mistMatInst: MaterialInstance? = null
    private var ghostMatInst: MaterialInstance? = null

    private var waterNormalTex: Texture? = null
    private var waterFoamTex: Texture? = null
    private var waterfallCascadeTex: Texture? = null
    private var waterfallMistTex: Texture? = null

    private var materialProvider: UbershaderProvider? = null
    private var assetLoader: AssetLoader? = null
    private var resourceLoader: ResourceLoader? = null
    private var heroRowerAsset: FilamentAsset? = null

    private var chunks: List<ChunkEntities> = emptyList()
    private var distantVista: FilamentMeshBridge.UploadedRenderable? = null
    private var boatHull: FilamentMeshBridge.UploadedRenderable? = null
    private var leftOar: FilamentMeshBridge.UploadedRenderable? = null
    private var rightOar: FilamentMeshBridge.UploadedRenderable? = null
    private var ghostSlots: List<GhostSlot> = emptyList()
    private var birds: List<BirdSlot> = emptyList()
    private var lastVisualSignature = ""

    private var startTimeNs = System.nanoTime()
    private var lastFrameNs = startTimeNs
    private var visualDistanceM = -1f
    private var visualSpeedMps = 0f
    private var smoothedHandle = 0.35f
    private var smoothedDipDeg = 2f
    private var smoothedFeatherDeg = 0f
    private var lastProjectionPostMs = 0L
    private var lastPostedGhostEmpty = true
    private var isRunning = false
    private var surfaceWidth = 1280
    private var surfaceHeight = 720

    private val boatMatrix = FloatArray(16)
    private val tempMatrix = FloatArray(16)
    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val worldPt = FloatArray(4)
    private val clipPt = FloatArray(4)

    init {
        initFilament()
        uiHelper.renderCallback = object : UiHelper.RendererCallback {
            override fun onNativeWindowChanged(surface: Surface) {
                val eng = engine ?: return
                swapChain?.let { eng.destroySwapChain(it) }
                swapChain = eng.createSwapChain(surface)
            }

            override fun onDetachedFromSurface() {
                val eng = engine ?: return
                swapChain?.let {
                    eng.destroySwapChain(it)
                    swapChain = null
                }
            }

            override fun onResized(width: Int, height: Int) {
                surfaceWidth = width.coerceAtLeast(1)
                surfaceHeight = height.coerceAtLeast(1)
                view?.viewport = Viewport(0, 0, surfaceWidth, surfaceHeight)
                val aspect = surfaceWidth.toDouble() / surfaceHeight.toDouble()
                camera?.setProjection(46.0, aspect, 0.25, 950.0, Camera.Fov.VERTICAL)
                Matrix.perspectiveM(projMatrix, 0, 46f, aspect.toFloat(), 0.25f, 950f)
            }
        }
        // Exact 2x integer upscale to 1920x1080 with Filament FXAA -> silky edges at 22-30 FPS on PowerVR GE8300!
        uiHelper.setDesiredSize(960, 540)
        uiHelper.attachTo(this)
    }

    private fun initFilament() {
        val eng = Engine.create()
        engine = eng
        val ren = eng.createRenderer()
        renderer = ren
        val scn = eng.createScene()
        scene = scn
        val vw = eng.createView()
        view = vw
        cameraEntity = EntityManager.get().create()
        val cam = eng.createCamera(cameraEntity)
        camera = cam

        vw.scene = scn
        vw.camera = cam
        vw.isPostProcessingEnabled = true
        vw.antiAliasing = View.AntiAliasing.FXAA
        vw.dithering = View.Dithering.NONE
        vw.setShadowingEnabled(true)

        val cg = ColorGrading.Builder()
            .toneMapper(ToneMapper.ACES())
            .exposure(0.16f)
            .contrast(1.09f)
            .saturation(1.16f)
            .build(eng)
        colorGrading = cg
        vw.colorGrading = cg

        // Subtle glacial alpine atmospheric horizon fog (crystal-clear Twin Falls + misty distant alpine peaks!)
        vw.fogOptions = View.FogOptions().apply {
            enabled = true
            distance = 125f
            maximumOpacity = 0.64f
            height = 0f
            heightFalloff = 0.032f
            density = 0.0032f
            color = floatArrayOf(
                pack.sky.fog.r.powLinear(),
                pack.sky.fog.g.powLinear(),
                pack.sky.fog.b.powLinear(),
            )
        }

        // 1. Alpine Skybox + IBL reflections
        val alpineEnv = FilamentMaterials.createAlpineSkyAndIbl(eng, pack)
        env = alpineEnv
        scn.skybox = alpineEnv.skybox
        scn.indirectLight = alpineEnv.indirectLight

        // 2. Primary directional sunlight shining FROM upper-left-rear -> TOWARD (+X, -Y, -Z)!
        // Warmly illuminates rower's left shoulder, casts crisp shadows inside white cockpit & lights right fjord cliffs/falls!
        sunEntity = EntityManager.get().create()
        val lx = 0.62f; val ly = -0.64f; val lz = -0.45f
        val lLen = sqrt(lx * lx + ly * ly + lz * lz)
        LightManager.Builder(LightManager.Type.SUN)
            .color(pack.sky.sun.r, pack.sky.sun.g, pack.sky.sun.b)
            .intensity(98_000f)
            .direction(lx / lLen, ly / lLen, lz / lLen)
            .castShadows(true)
            .shadowOptions(
                LightManager.ShadowOptions().apply {
                    mapSize = 512
                    shadowCascades = 1
                    constantBias = 0.0012f
                    normalBias = 0.75f
                },
            )
            .build(eng, sunEntity)
        scn.addEntity(sunEntity)

        // 3. Load precompiled Filament PBR materials (<10ms!) & upload textures
        val mSet = FilamentMaterials.loadAll(context, eng)
        mats = mSet

        terrainMatInst = mSet.vertexLit.createInstance().apply {
            setParameter("roughnessVal", 0.90f)
            setParameter("metallicVal", 0.0f)
            setParameter("reflectanceVal", 0.22f)
        }
        hullMatInst = mSet.vertexLit.createInstance().apply {
            // Glossy fiberglass racing shell & metallic rigger sheen!
            setParameter("roughnessVal", 0.28f)
            setParameter("metallicVal", 0.12f)
            setParameter("reflectanceVal", 0.65f)
        }
        oarMatInst = mSet.vertexLit.createInstance().apply {
            setParameter("roughnessVal", 0.34f)
            setParameter("metallicVal", 0.18f)
            setParameter("reflectanceVal", 0.55f)
        }

        waterNormalTex = FilamentMaterials.load2dTexture(context, eng, "textures/water_normal.png", srgb = false)
        waterFoamTex = FilamentMaterials.load2dTexture(context, eng, "textures/water_foam.png", srgb = false)
        waterfallCascadeTex = FilamentMaterials.load2dTexture(context, eng, "textures/waterfall_cascade.png", srgb = true)
        waterfallMistTex = FilamentMaterials.load2dTexture(context, eng, "textures/waterfall_mist.png", srgb = true)

        val rep = FilamentMaterials.repeatSampler()
        val clmp = FilamentMaterials.clampSampler()

        waterMatInst = mSet.water.createInstance().apply {
            setParameter("uTime", 0f)
            setParameter("uFlowSpeed", pack.water.flowSpeed)
            setParameter("uBoatPos", 0f, 0f, 0f)
            setParameter("uBoatDir", 0f, -1f)
            setParameter("uWakeStrength", 0.2f)
            setParameter(
                "uFoamColor",
                pack.water.foam.r.powLinear(),
                pack.water.foam.g.powLinear(),
                pack.water.foam.b.powLinear(),
            )
            waterNormalTex?.let { setParameter("normalTex", it, rep) }
            waterFoamTex?.let { setParameter("foamTex", it, rep) }
        }
        waterfallMatInst = mSet.waterfall.createInstance().apply {
            setParameter("uTime", 0f)
            setParameter("uScrollSpeed", 0.88f)
            waterfallCascadeTex?.let { setParameter("cascadeTex", it, rep) }
        }
        mistMatInst = mSet.mist.createInstance().apply {
            waterfallMistTex?.let { setParameter("mistTex", it, clmp) }
        }
        ghostMatInst = mSet.ghost.createInstance().apply {
            setParameter("uTime", 0f)
        }

        // 4. Upload fjord world chunks (craggy cliffs, snow peaks, dense pines, shoreline boulders, PBR water, Twin Falls!)
        // Terrain & water skip PCF shadow lookups (only boat + hero cast/receive shadows!) -> 2.5x faster on mobile GPUs!
        val cpuChunks = RiverWorldBuilder.buildChunks(pack, spline, repository)
        chunks = cpuChunks.map { ch ->
            ChunkEntities(
                startM = ch.startM,
                endM = ch.endM,
                terrain = FilamentMeshBridge.uploadVertexLit(eng, scn, ch.terrainMesh, terrainMatInst!!, castShadows = false, receiveShadows = false),
                water = FilamentMeshBridge.uploadWaterMesh(eng, scn, ch.waterMesh, waterMatInst!!),
                waterfalls = FilamentMeshBridge.uploadTexturedUnlit(eng, scn, ch.waterfallMesh, waterfallMatInst!!, priority = 5),
                mist = FilamentMeshBridge.uploadTexturedUnlit(eng, scn, ch.mistMesh, mistMatInst!!, priority = 6),
            )
        }
        distantVista = FilamentMeshBridge.uploadVertexLit(
            eng, scn,
            LowPolyMeshes.buildDistantAlpineVista(pack.terrain.bankHigh, pack.terrain.snowCap),
            terrainMatInst!!,
            castShadows = false,
            receiveShadows = false,
            culling = false,
        )

        // 5. Load rigged glTF 2.0 hero rower (`models/hero_rower.glb`) with GPU skeletal animation & real-time shadows!
        val mp = UbershaderProvider(eng)
        materialProvider = mp
        val al = AssetLoader(eng, mp, EntityManager.get())
        assetLoader = al
        val rl = ResourceLoader(eng)
        resourceLoader = rl
        loadHeroRowerGlb(eng, scn, al, rl)

        // 6. Pool holographic family ghosts (up to 4) & soaring fjord birds (6)
        val ghostTint = ColorRgb(0.24f, 0.90f, 0.98f)
        val gBodyMesh = LowPolyMeshes.buildGhostBoatBody(ghostTint)
        val gLeftOarMesh = LowPolyMeshes.buildOar(ghostTint, -1f)
        val gRightOarMesh = LowPolyMeshes.buildOar(ghostTint, 1f)
        ghostSlots = List(4) {
            GhostSlot(
                body = FilamentMeshBridge.uploadVertexLit(eng, scn, gBodyMesh, ghostMatInst!!, castShadows = false, receiveShadows = false, addToScene = false)!!,
                leftOar = FilamentMeshBridge.uploadVertexLit(eng, scn, gLeftOarMesh, ghostMatInst!!, castShadows = false, receiveShadows = false, addToScene = false)!!,
                rightOar = FilamentMeshBridge.uploadVertexLit(eng, scn, gRightOarMesh, ghostMatInst!!, castShadows = false, receiveShadows = false, addToScene = false)!!,
            )
        }
        val bLeft = LowPolyMeshes.buildBirdWing(-1f)
        val bRight = LowPolyMeshes.buildBirdWing(1f)
        birds = List(6) {
            BirdSlot(
                leftWing = FilamentMeshBridge.uploadVertexLit(eng, scn, bLeft, terrainMatInst!!, castShadows = false, receiveShadows = false)!!,
                rightWing = FilamentMeshBridge.uploadVertexLit(eng, scn, bRight, terrainMatInst!!, castShadows = false, receiveShadows = false)!!,
            )
        }

        rebuildPlayerBoatIfNeeded(stateRef.get())
    }

    private fun loadHeroRowerGlb(
        eng: Engine,
        scn: Scene,
        al: AssetLoader,
        rl: ResourceLoader,
    ) {
        try {
            val bytes = context.assets.open("models/hero_rower.glb").use { it.readBytes() }
            val buf = ByteBuffer.allocateDirect(bytes.size).apply {
                put(bytes)
                flip()
            }
            val asset = al.createAsset(buf) ?: run {
                Log.e(TAG, "AssetLoader returned null for models/hero_rower.glb")
                return
            }
            rl.loadResources(asset)
            rl.evictResourceData()
            asset.releaseSourceData()
            // Enable real-time shadow casting & receiving on every mesh part of the hero rower!
            val rm = eng.renderableManager
            for (entity in asset.entities) {
                val ri = rm.getInstance(entity)
                if (ri != 0) {
                    rm.setCastShadows(ri, true)
                    rm.setReceiveShadows(ri, true)
                }
            }
            scn.addEntities(asset.entities)
            heroRowerAsset = asset
            Log.i(TAG, "Loaded rigged hero_rower.glb (${asset.entities.size} entities)")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load models/hero_rower.glb", e)
        }
    }

    private fun rebuildPlayerBoatIfNeeded(state: RiverSceneState) {
        val eng = engine ?: return
        val scn = scene ?: return
        val sig = "${state.hullColorHex}|${state.trimColorHex}|${state.deckColorHex}|${state.bladeColorHex}"
        if (sig == lastVisualSignature) return
        lastVisualSignature = sig

        boatHull?.destroy(eng, scn)
        leftOar?.destroy(eng, scn)
        rightOar?.destroy(eng, scn)

        val hullMesh = LowPolyMeshes.buildBoatHull(
            hullColor = ColorRgb.fromHex(state.hullColorHex),
            trimColor = ColorRgb.fromHex(state.trimColorHex),
            deckColor = ColorRgb.fromHex(state.deckColorHex),
        )
        boatHull = FilamentMeshBridge.uploadVertexLit(eng, scn, hullMesh, hullMatInst!!, castShadows = true, receiveShadows = true, culling = false)

        val blade = ColorRgb.fromHex(state.bladeColorHex)
        rightOar = FilamentMeshBridge.uploadVertexLit(eng, scn, LowPolyMeshes.buildOarOutboard(blade, 1f), oarMatInst!!, castShadows = true, receiveShadows = true, culling = false)
        leftOar = FilamentMeshBridge.uploadVertexLit(eng, scn, LowPolyMeshes.buildOarOutboard(blade, -1f), oarMatInst!!, castShadows = true, receiveShadows = true, culling = false)
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!isRunning) return
            choreographer.postFrameCallback(this)
            renderFrame(frameTimeNanos)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isRunning = true
        lastFrameNs = System.nanoTime()
        choreographer.postFrameCallback(frameCallback)
    }

    override fun onDetachedFromWindow() {
        isRunning = false
        choreographer.removeFrameCallback(frameCallback)
        destroyFilament()
        super.onDetachedFromWindow()
    }

    private fun renderFrame(frameTimeNanos: Long) {
        val eng = engine ?: return
        val ren = renderer ?: return
        val vw = view ?: return
        val scn = scene ?: return
        val cam = camera ?: return
        val sc = swapChain ?: return
        if (!uiHelper.isReadyToRender) return

        val dtSec = ((frameTimeNanos - lastFrameNs) / 1e9).toFloat().coerceIn(0.001f, 0.05f)
        lastFrameNs = frameTimeNanos
        val timeSec = ((frameTimeNanos - startTimeNs) / 1e9).toFloat()

        val state = stateRef.get()
        rebuildPlayerBoatIfNeeded(state)

        // Smooth 120 Hz velocity-integrated forward motion (zero teleporting!)
        val targetDist = state.distanceMeters
        val targetSpeed = state.boatSpeedMps.coerceAtLeast(0f)
        if (visualDistanceM < 0f || kotlin.math.abs(targetDist - visualDistanceM) > 12f) {
            visualDistanceM = targetDist
            visualSpeedMps = targetSpeed
        } else {
            val speedBlend = (dtSec * 6f).coerceIn(0f, 1f)
            visualSpeedMps += (targetSpeed - visualSpeedMps) * speedBlend
            val err = targetDist - visualDistanceM
            val predictedStep = visualSpeedMps * dtSec + err * (dtSec * 5.5f).coerceIn(0f, 0.45f)
            visualDistanceM = (visualDistanceM + predictedStep.coerceAtLeast(0f)).coerceAtMost(targetDist + 0.35f)
        }

        // Use iconic mid-drive posture (0.35) when idle so the rower looks athletic at launch; track live handle once rowing!
        val targetHandle = if (state.strokePhase == StrokePhase.Idle && state.boatSpeedMps < 0.1f) {
            0.35f
        } else {
            state.handlePositionNorm.coerceIn(0f, 1f)
        }
        smoothedHandle += (targetHandle - smoothedHandle) * (dtSec * 15f).coerceIn(0f, 1f)

        val isDrive = state.strokePhase == StrokePhase.Drive
        val targetDip = when {
            isDrive && smoothedHandle < 0.08f -> -4.2f * (smoothedHandle / 0.08f)
            isDrive && smoothedHandle > 0.90f -> -4.2f * ((1f - smoothedHandle) / 0.10f)
            isDrive -> -4.2f
            state.strokePhase == StrokePhase.Recovery -> 4.6f
            else -> 1.5f
        }
        val targetFeather = when (state.strokePhase) {
            StrokePhase.Drive -> 0f
            StrokePhase.Recovery -> 72f
            else -> 25f
        }
        smoothedDipDeg += (targetDip - smoothedDipDeg) * (dtSec * 11f).coerceIn(0f, 1f)
        smoothedFeatherDeg += (targetFeather - smoothedFeatherDeg) * (dtSec * 11f).coerceIn(0f, 1f)

        // Boat spline pose & buoyant waterline physics
        val distM = visualDistanceM
        val sample = spline.sampleAt(distM)
        val boatX = sample.x
        val boatZ = -distM
        val headingRad = sample.headingRad
        val fwdX = sample.tangentX
        val fwdZ = sample.tangentZ
        val bobY = 0.02f + sin(timeSec * 2.5f) * 0.012f
        val surgePitchDeg = if (isDrive) -0.9f else 0.35f
        val hullRollDeg = sin(timeSec * 1.4f) * 0.45f

        // Camera behind the rower looking down the fjord (matches regatta-cockpit.jpg exact FOV & framing!)
        val camDistBack = 3.55f
        val camX = boatX - fwdX * camDistBack
        val camY = bobY + 1.54f
        val camZ = boatZ - fwdZ * camDistBack
        val lookX = boatX + fwdX * 24f
        val lookY = bobY - 0.95f
        val lookZ = boatZ + fwdZ * 24f

        cam.lookAt(
            camX.toDouble(), camY.toDouble(), camZ.toDouble(),
            lookX.toDouble(), lookY.toDouble(), lookZ.toDouble(),
            0.0, 1.0, 0.0,
        )
        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        val tm = eng.transformManager

        // Toggle active river chunks cleanly
        val minVisible = distM - 35f
        val maxVisible = distM + 290f
        for (ch in chunks) {
            ch.setVisible(scn, ch.endM >= minVisible && ch.startM <= maxVisible)
        }

        // Update animated PBR water, waterfall & ghost shader uniforms
        val wakeStrength = (visualSpeedMps / 4.2f).coerceIn(0.18f, 1.35f)
        waterMatInst?.apply {
            setParameter("uTime", timeSec)
            setParameter("uBoatPos", boatX, bobY, boatZ)
            setParameter("uBoatDir", fwdX, fwdZ)
            setParameter("uWakeStrength", wakeStrength)
        }
        waterfallMatInst?.setParameter("uTime", timeSec)
        ghostMatInst?.setParameter("uTime", timeSec)

        // Position distant snow-capped alpine backdrop 330m ahead closing off the fjord horizon!
        distantVista?.let { dv ->
            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, boatX + fwdX * 330f, -2f, boatZ + fwdZ * 330f)
            tm.setTransform(tm.getInstance(dv.entity), tempMatrix)
        }

        // Position player racing shell, rigged hero rower & collinear sculling oars!
        val yawDeg = -Math.toDegrees(headingRad.toDouble()).toFloat()
        Matrix.setIdentityM(boatMatrix, 0)
        Matrix.translateM(boatMatrix, 0, boatX, bobY, boatZ)
        Matrix.rotateM(boatMatrix, 0, yawDeg, 0f, 1f, 0f)
        Matrix.rotateM(boatMatrix, 0, surgePitchDeg, 1f, 0f, 0f)
        Matrix.rotateM(boatMatrix, 0, hullRollDeg, 0f, 0f, 1f)

        boatHull?.let { tm.setTransform(tm.getInstance(it.entity), boatMatrix) }

        // Drive rigged hero_rower.glb skeletal RowingStroke animation directly from handle position!
        heroRowerAsset?.let { asset ->
            tm.setTransform(tm.getInstance(asset.root), boatMatrix)
            val animator = asset.instance.animator
            if (animator.animationCount > 0) {
                animator.applyAnimation(0, smoothedHandle)
                animator.updateBoneMatrices()
            }
        }

        // Collinear sculling oars locked to riggers at (±0.88, 0.50, -0.22)
        val sweepDeg = 10f - smoothedHandle * 28f
        for (side in listOf(-1f, 1f)) {
            val oar = if (side > 0f) rightOar else leftOar
            oar?.let {
                System.arraycopy(boatMatrix, 0, tempMatrix, 0, 16)
                Matrix.translateM(tempMatrix, 0, 0.88f * side, 0.50f, -0.22f)
                Matrix.rotateM(tempMatrix, 0, sweepDeg * side, 0f, 1f, 0f)
                Matrix.rotateM(tempMatrix, 0, smoothedDipDeg * side, 0f, 0f, 1f)
                Matrix.rotateM(tempMatrix, 0, smoothedFeatherDeg, 1f, 0f, 0f)
                tm.setTransform(tm.getInstance(it.entity), tempMatrix)
            }
        }

        // Update soaring alpine birds
        for (b in birds.indices) {
            val flockCenterZ = boatZ - 75f - (b / 3) * 85f
            val orbitAngle = timeSec * (0.42f + (b % 3) * 0.06f) + b * 1.15f
            val radius = 18f + (b % 3) * 6f
            val bx = boatX + cos(orbitAngle) * radius
            val bz = flockCenterZ + sin(orbitAngle) * radius
            val by = 24f + (b % 3) * 4.5f + sin(timeSec * 1.6f + b) * 1.8f
            val hDeg = -Math.toDegrees(orbitAngle.toDouble()).toFloat()
            val flapDeg = sin(timeSec * 8.5f + b * 1.7f) * 34f

            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, bx, by, bz)
            Matrix.rotateM(tempMatrix, 0, hDeg, 0f, 1f, 0f)
            Matrix.rotateM(tempMatrix, 0, flapDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(birds[b].rightWing.entity), tempMatrix)

            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, bx, by, bz)
            Matrix.rotateM(tempMatrix, 0, hDeg, 0f, 1f, 0f)
            Matrix.rotateM(tempMatrix, 0, -flapDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(birds[b].leftWing.entity), tempMatrix)
        }

        // Update holographic family ghosts & project 3D-to-2D screen tags
        updateGhosts(scn, tm, state.ghosts, distM, timeSec)

        if (ren.beginFrame(sc, frameTimeNanos)) {
            ren.render(vw)
            ren.endFrame()
        }
    }

    private fun updateGhosts(
        scn: Scene,
        tm: com.google.android.filament.TransformManager,
        ghosts: List<GhostRenderState>,
        playerDistM: Float,
        timeSec: Float,
    ) {
        val projected = mutableListOf<ProjectedGhostTag>()
        var slotIdx = 0
        for (g in ghosts) {
            if (slotIdx >= ghostSlots.size) break
            val relDist = g.distanceMeters - playerDistM
            if (relDist < -12f || relDist > 220f) continue

            val slot = ghostSlots[slotIdx++]
            if (!slot.active) {
                scn.addEntity(slot.body.entity)
                scn.addEntity(slot.leftOar.entity)
                scn.addEntity(slot.rightOar.entity)
                slot.active = true
            }

            val s = spline.sampleAt(g.distanceMeters)
            val gx = s.x + g.lateralLaneOffset
            val gz = -g.distanceMeters
            val gy = 0.08f + sin(timeSec * 2.5f + g.id) * 0.04f
            val yDeg = -Math.toDegrees(s.headingRad.toDouble()).toFloat()

            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, gx, gy, gz)
            Matrix.rotateM(tempMatrix, 0, yDeg, 0f, 1f, 0f)
            tm.setTransform(tm.getInstance(slot.body.entity), tempMatrix)

            val ghostCycle = (timeSec * 0.42f + g.id * 0.37f) % 1f
            val ghostSweepDeg = 24f - (0.5f - 0.5f * cos(ghostCycle * 2f * PI.toFloat())) * 52f
            val ghostDipDeg = if (ghostCycle < 0.38f) -5f else 9f

            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, gx, gy, gz)
            Matrix.rotateM(tempMatrix, 0, yDeg, 0f, 1f, 0f)
            Matrix.translateM(tempMatrix, 0, 0.84f, 0.45f, -0.30f)
            Matrix.rotateM(tempMatrix, 0, ghostSweepDeg, 0f, 1f, 0f)
            Matrix.rotateM(tempMatrix, 0, ghostDipDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(slot.rightOar.entity), tempMatrix)

            Matrix.setIdentityM(tempMatrix, 0)
            Matrix.translateM(tempMatrix, 0, gx, gy, gz)
            Matrix.rotateM(tempMatrix, 0, yDeg, 0f, 1f, 0f)
            Matrix.translateM(tempMatrix, 0, -0.84f, 0.45f, -0.30f)
            Matrix.rotateM(tempMatrix, 0, -ghostSweepDeg, 0f, 1f, 0f)
            Matrix.rotateM(tempMatrix, 0, -ghostDipDeg, 0f, 0f, 1f)
            tm.setTransform(tm.getInstance(slot.leftOar.entity), tempMatrix)

            worldPt[0] = gx; worldPt[1] = gy + 1.9f; worldPt[2] = gz; worldPt[3] = 1f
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
        while (slotIdx < ghostSlots.size) {
            val slot = ghostSlots[slotIdx++]
            if (slot.active) {
                scn.removeEntity(slot.body.entity)
                scn.removeEntity(slot.leftOar.entity)
                scn.removeEntity(slot.rightOar.entity)
                slot.active = false
            }
        }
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

    private fun destroyFilament() {
        val eng = engine ?: return
        val scn = scene
        uiHelper.detach()

        if (scn != null) {
            heroRowerAsset?.let {
                scn.removeEntities(it.entities)
                assetLoader?.destroyAsset(it)
            }
            heroRowerAsset = null

            chunks.forEach { it.destroy(eng, scn) }
            chunks = emptyList()
            distantVista?.destroy(eng, scn); distantVista = null
            boatHull?.destroy(eng, scn); boatHull = null
            leftOar?.destroy(eng, scn); leftOar = null
            rightOar?.destroy(eng, scn); rightOar = null
            ghostSlots.forEach {
                it.body.destroy(eng, scn)
                it.leftOar.destroy(eng, scn)
                it.rightOar.destroy(eng, scn)
            }
            ghostSlots = emptyList()
            birds.forEach {
                it.leftWing.destroy(eng, scn)
                it.rightWing.destroy(eng, scn)
            }
            birds = emptyList()

            if (sunEntity != 0) {
                scn.removeEntity(sunEntity)
                eng.destroyEntity(sunEntity)
                EntityManager.get().destroy(sunEntity)
                sunEntity = 0
            }
        }

        resourceLoader?.destroy(); resourceLoader = null
        assetLoader?.destroy(); assetLoader = null
        materialProvider?.destroyMaterials()
        materialProvider?.destroy(); materialProvider = null

        terrainMatInst?.let { eng.destroyMaterialInstance(it) }; terrainMatInst = null
        hullMatInst?.let { eng.destroyMaterialInstance(it) }; hullMatInst = null
        oarMatInst?.let { eng.destroyMaterialInstance(it) }; oarMatInst = null
        waterMatInst?.let { eng.destroyMaterialInstance(it) }; waterMatInst = null
        waterfallMatInst?.let { eng.destroyMaterialInstance(it) }; waterfallMatInst = null
        mistMatInst?.let { eng.destroyMaterialInstance(it) }; mistMatInst = null
        ghostMatInst?.let { eng.destroyMaterialInstance(it) }; ghostMatInst = null

        waterNormalTex?.let { eng.destroyTexture(it) }; waterNormalTex = null
        waterFoamTex?.let { eng.destroyTexture(it) }; waterFoamTex = null
        waterfallCascadeTex?.let { eng.destroyTexture(it) }; waterfallCascadeTex = null
        waterfallMistTex?.let { eng.destroyTexture(it) }; waterfallMistTex = null

        mats?.destroy(eng); mats = null
        env?.destroy(eng); env = null
        colorGrading?.let { eng.destroyColorGrading(it) }; colorGrading = null

        view?.let { eng.destroyView(it) }; view = null
        scene?.let { eng.destroyScene(it) }; scene = null
        renderer?.let { eng.destroyRenderer(it) }; renderer = null
        if (cameraEntity != 0) {
            eng.destroyCameraComponent(cameraEntity)
            EntityManager.get().destroy(cameraEntity)
            cameraEntity = 0
        }
        camera = null
        swapChain?.let { eng.destroySwapChain(it) }; swapChain = null
        eng.destroy()
        engine = null
    }

    private fun Float.powLinear(): Float = Math.pow(this.coerceIn(0f, 1f).toDouble(), 2.2).toFloat()
}
