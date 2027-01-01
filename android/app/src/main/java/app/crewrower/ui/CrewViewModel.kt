package app.crewrower.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.crewrower.CrewApp
import app.crewrower.audio.RowingAudioEngine
import app.crewrower.catchbridge.CatchBridge
import app.crewrower.data.FamilyLeaderboardEntry
import app.crewrower.data.SessionSaveResult
import app.crewrower.data.db.ProfileEntity
import app.crewrower.data.db.WorkoutEntity
import app.crewrower.progression.ChallengeProgress
import app.crewrower.progression.CheckInSummary
import app.crewrower.progression.CosmeticsCatalog
import app.crewrower.progression.GhostRecorder
import app.crewrower.progression.PlayerStatsSummary
import app.crewrower.progression.RaceMode
import app.crewrower.render.GhostRenderState
import app.crewrower.render.ProjectedGhostTag
import app.crewrower.render.RiverSceneState
import app.crewrower.rower.MockRowerHal
import app.crewrower.rower.RowerHal
import app.crewrower.rower.RowerHalFactory
import app.crewrower.rower.RowerTelemetry
import app.crewrower.rower.SessionPhase
import app.crewrower.rower.StrokePhase
import app.crewrower.update.Release
import app.crewrower.update.UpdateChannel
import app.crewrower.update.UpdateChecker
import app.crewrower.update.UpdateInstaller
import app.crewrower.update.UpdateState
import app.crewrower.waterway.RiverSpline
import app.crewrower.waterway.WaterwayPack
import app.crewrower.waterway.ZoneType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicReference

enum class AppScreen {
    Hub,
    Rowing,
}

data class ActiveRankInfo(
    val rank: Int,
    val totalRacers: Int,
    val aheadName: String?,
    val gapToAheadMeters: Float?,
)

data class CrewUiState(
    val screen: AppScreen = AppScreen.Hub,
    val profiles: List<ProfileEntity> = emptyList(),
    val activeProfile: ProfileEntity? = null,
    val waterways: List<WaterwayPack> = emptyList(),
    val selectedWaterway: WaterwayPack? = null,
    val selectedRaceMode: RaceMode = RaceMode.GhostRace,
    val leaderboard: List<FamilyLeaderboardEntry> = emptyList(),
    val checkInSummary: CheckInSummary? = null,
    val statsSummary: PlayerStatsSummary? = null,
    val earnedTrophyIds: Set<String> = emptySet(),
    val challenges: List<ChallengeProgress> = emptyList(),
    val telemetry: RowerTelemetry = RowerTelemetry(),
    val rankInfo: ActiveRankInfo? = null,
    val upcomingLandmarkLabel: String = "",
    val projectedGhostTags: List<ProjectedGhostTag> = emptyList(),
    val liveGhostPositions: List<GhostRenderState> = emptyList(),
    val sessionResult: SessionSaveResult? = null,
    val lastCompletedWorkout: WorkoutEntity? = null,
    val lastSessionStrokeWatts: List<Float> = emptyList(),
    val autoDragEnabled: Boolean = true,
    val soundEnabled: Boolean = true,
    val forceMockRower: Boolean = false,
    val updateChannel: UpdateChannel = UpdateChannel.Stable,
    val updateState: UpdateState = UpdateState.Idle,
    val importStatus: String? = null,
    val isImporting: Boolean = false,
    val hrConnectedMac: String? = null,
)

class CrewViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as CrewApp
    private val repo = app.repository
    private val waterwayRepo = app.waterwayRepository
    private val waterwayImporter = app.waterwayImporter
    private val hrMonitor = app.heartRateMonitor
    private val prefs = app.updatePrefs

    private val _uiState = MutableStateFlow(
        CrewUiState(
            autoDragEnabled = prefs.autoDragEnabled,
            soundEnabled = prefs.soundEnabled,
            forceMockRower = prefs.forceMockRower,
            updateChannel = prefs.channel,
        ),
    )
    val uiState: StateFlow<CrewUiState> = _uiState.asStateFlow()

    val sceneStateRef = AtomicReference(RiverSceneState())
    private val audioEngine = RowingAudioEngine(viewModelScope).apply { enabled = prefs.soundEnabled }
    private var activeSpline: RiverSpline? = null
    private var rowerHal: RowerHal = MockRowerHal(viewModelScope)
    private var telemetryJob: Job? = null
    private val ghostRecorder = GhostRecorder()
    private val sessionStrokeWatts = ArrayList<Float>(128)
    private var sessionPeakWatts = 0f
    private var passedGhostIds = mutableSetOf<Long>()
    private var lastAppliedZoneLabel: String? = null
    private var lastUiEmitMs = 0L
    private var lastUiStrokeCount = -1
    private var lastUiPhase: SessionPhase? = null
    private var lastUiStrokePhase: StrokePhase? = null
    private var lastUiResistance = -1
    private var lastUiElapsedSec = -1
    private var lastAudioStrokePhase: StrokePhase = StrokePhase.Idle
    private var lastMilestoneAnnounced: String? = null
    private var halPausedForBackground = false

    init {
        viewModelScope.launch {
            val profiles = repo.ensureDefaultProfiles()
            val packs = withContext(Dispatchers.IO) { waterwayRepo.loadAll() }
            val defaultProfile = profiles.firstOrNull()
            val defaultPack = packs.firstOrNull()
            _uiState.update {
                it.copy(
                    profiles = profiles,
                    activeProfile = defaultProfile,
                    waterways = packs,
                    selectedWaterway = defaultPack,
                )
            }
            if (defaultPack != null) {
                activeSpline = RiverSpline(defaultPack)
            }
            refreshProfileAndBoard()
            rowerHal = withContext(Dispatchers.IO) {
                RowerHalFactory.create(viewModelScope, prefs.forceMockRower)
            }
            startRowerHal()
        }

        viewModelScope.launch {
            repo.profiles.collectLatest { list ->
                val cur = _uiState.value.activeProfile
                val updatedActive = list.firstOrNull { it.id == cur?.id } ?: list.firstOrNull()
                _uiState.update { it.copy(profiles = list, activeProfile = updatedActive) }
            }
        }

        viewModelScope.launch {
            hrMonitor.bpm.collectLatest { bpm -> rowerHal.setHeartRate(bpm) }
        }
        viewModelScope.launch {
            hrMonitor.connectedMac.collectLatest { mac ->
                _uiState.update { it.copy(hrConnectedMac = mac) }
            }
        }
        viewModelScope.launch {
            UpdateInstaller.failure.collectLatest { err ->
                if (err != null) {
                    _uiState.update { it.copy(updateState = UpdateState.Failed(err)) }
                }
            }
        }
    }

    fun applyLaunchIntent(intent: Intent?) {
        val ctx = CatchBridge.parseLaunchIntent(intent)
        if (ctx.profileName == null && ctx.hrMac == null && ctx.resistance == null) return
        viewModelScope.launch {
            val profile = ctx.profileName?.let { repo.findOrCreateProfileByName(it) }
                ?: _uiState.value.activeProfile
            if (profile != null) {
                val updated = profile.copy(
                    hrMac = ctx.hrMac ?: profile.hrMac,
                    preferredResistance = ctx.resistance ?: profile.preferredResistance,
                )
                repo.updateProfile(updated)
                selectProfile(updated)
            }
        }
    }

    private fun startRowerHal() {
        telemetryJob?.cancel()
        viewModelScope.launch {
            rowerHal.start()
            _uiState.value.activeProfile?.let { rowerHal.setBaseResistance(it.preferredResistance) }
        }
        telemetryJob = viewModelScope.launch {
            rowerHal.telemetry.collectLatest { t ->
                onTelemetryUpdate(t)
            }
        }
    }

    private fun onTelemetryUpdate(t: RowerTelemetry) {
        val state = _uiState.value
        val pack = state.selectedWaterway
        val spline = activeSpline
        val profile = state.activeProfile

        if (state.screen == AppScreen.Rowing && pack != null && spline != null) {
            if (t.sessionPhase == SessionPhase.Running) {
                ghostRecorder.record(t.elapsedSec, t.distanceMeters)
                if (t.instantWatts > sessionPeakWatts) sessionPeakWatts = t.instantWatts
                if (t.strokeCount > lastUiStrokeCount && t.strokeCount > 0) {
                    val sw = t.watts ?: t.instantWatts
                    if (sw > 0f) sessionStrokeWatts.add(sw)
                }
            }

            // Procedural audio updates (oar splash on Drive entry, water glide speed)
            audioEngine.updateState(
                speedMps = if (t.sessionPhase == SessionPhase.Running) t.boatSpeedMps else 0f,
                rapids = spline.zoneAt(t.distanceMeters)?.type == ZoneType.Rapids,
            )
            if (t.sessionPhase == SessionPhase.Running &&
                t.strokePhase == StrokePhase.Drive &&
                lastAudioStrokePhase != StrokePhase.Drive
            ) {
                audioEngine.triggerOarSplash(t.instantWatts.coerceAtLeast(t.watts ?: 140f))
            }
            lastAudioStrokePhase = t.strokePhase

            // Dynamic river zone drag (optional & safe)
            val zone = spline.zoneAt(t.distanceMeters)
            val zoneLabel = zone?.label ?: "CALM"
            if (zoneLabel != lastAppliedZoneLabel) {
                lastAppliedZoneLabel = zoneLabel
                val delta = if (state.autoDragEnabled) (zone?.dragDelta ?: 0) else 0
                rowerHal.setEnvironmentDrag(delta, zoneLabel)
            }

            // Upcoming landmark callout
            val nextLm = spline.nextLandmarkAfter(t.distanceMeters)
            val landmarkText = if (nextLm != null) {
                if (nextLm.distanceRemainingM <= 25f && lastMilestoneAnnounced != nextLm.landmark.name) {
                    lastMilestoneAnnounced = nextLm.landmark.name
                    audioEngine.triggerChime()
                }
                "Approaching ${nextLm.landmark.name} — ${nextLm.distanceRemainingM.toInt()}m"
            } else {
                val rem = (courseTargetMeters(pack, state.selectedRaceMode) - t.distanceMeters).coerceAtLeast(0f)
                "Finish Line — ${rem.toInt()}m"
            }

            // Compute live family ghost boat positions & live rank
            val ghosts = computeLiveGhosts(state.leaderboard, profile?.id, t.elapsedSec.toFloat(), t.distanceMeters)
            for (g in ghosts) {
                if (t.distanceMeters > 50f && t.distanceMeters > g.distanceMeters) {
                    passedGhostIds.add(g.id)
                }
            }
            val rankInfo = computeRankInfo(ghosts, t.distanceMeters)

            val boat = CosmeticsCatalog.boatById(profile?.equippedBoatId ?: "classic_cedar")
            val jersey = CosmeticsCatalog.jerseyById(profile?.equippedJerseyId ?: "crew_cobalt")

            // Full-rate lock-free update for 3D OpenGL renderer (zero Compose overhead!)
            sceneStateRef.set(
                RiverSceneState(
                    distanceMeters = t.distanceMeters,
                    boatSpeedMps = t.boatSpeedMps,
                    handlePositionNorm = t.handlePositionNorm,
                    strokePhase = t.strokePhase,
                    instantWatts = t.instantWatts,
                    inRapids = zone?.type == ZoneType.Rapids,
                    hullColorHex = boat.hullColorHex,
                    trimColorHex = boat.trimColorHex,
                    deckColorHex = boat.deckColorHex,
                    bladeColorHex = boat.bladeColorHex,
                    jerseyColorHex = jersey.jerseyColorHex,
                    capColorHex = jersey.capColorHex,
                    ghosts = ghosts,
                ),
            )

            // Throttle Compose HUD recompositions to ~12 Hz (instant on stroke/phase/resistance changes)
            val nowMs = System.currentTimeMillis()
            val importantChange = t.strokeCount != lastUiStrokeCount ||
                t.sessionPhase != lastUiPhase ||
                t.strokePhase != lastUiStrokePhase ||
                t.resistance != lastUiResistance ||
                t.elapsedSec != lastUiElapsedSec
            if (importantChange || nowMs - lastUiEmitMs >= 85L) {
                lastUiEmitMs = nowMs
                lastUiStrokeCount = t.strokeCount
                lastUiPhase = t.sessionPhase
                lastUiStrokePhase = t.strokePhase
                lastUiResistance = t.resistance
                lastUiElapsedSec = t.elapsedSec
                _uiState.update {
                    it.copy(
                        telemetry = t,
                        upcomingLandmarkLabel = landmarkText,
                        liveGhostPositions = ghosts,
                        rankInfo = rankInfo,
                    )
                }
            }

            // Auto-finish when reaching target course distance
            val targetM = courseTargetMeters(pack, state.selectedRaceMode)
            if (t.sessionPhase == SessionPhase.Running && t.distanceMeters >= targetM) {
                audioEngine.triggerChime()
                finishRow(completedCourse = true)
            }
        } else {
            val nowMs = System.currentTimeMillis()
            val hubChanged = t.connected != state.telemetry.connected ||
                t.source != state.telemetry.source ||
                t.resistance != state.telemetry.resistance ||
                t.heartRateBpm != state.telemetry.heartRateBpm
            if (hubChanged || nowMs - lastUiEmitMs >= 500L) {
                lastUiEmitMs = nowMs
                _uiState.update { it.copy(telemetry = t) }
            }
        }
    }

    private fun computeLiveGhosts(
        board: List<FamilyLeaderboardEntry>,
        activeProfileId: Long?,
        elapsedSec: Float,
        playerMeters: Float,
    ): List<GhostRenderState> {
        val lanes = listOf(4.2f, -4.4f, 7.2f, -7.2f)
        val out = ArrayList<GhostRenderState>()
        var laneIdx = 0
        val others = board.filter { it.profile.id != activeProfileId && it.bestWorkout != null }
        val entriesToRace = if (others.isNotEmpty()) {
            others
        } else {
            // Let a solo rower race their own Personal Best ghost on repeat runs!
            board.filter { it.profile.id == activeProfileId && it.bestWorkout != null }
        }
        for (entry in entriesToRace) {
            val best = entry.bestWorkout ?: continue
            val isSelf = entry.profile.id == activeProfileId
            val dist = GhostRecorder.distanceAt(
                timeline = entry.timeline,
                elapsedSec = elapsedSec,
                fallbackTotalMeters = best.distanceMeters,
                fallbackTotalSec = best.elapsedSec,
            )
            out.add(
                GhostRenderState(
                    id = entry.profile.id,
                    name = if (isSelf) "${entry.profile.name} PB" else entry.profile.name,
                    distanceMeters = dist,
                    deltaFromPlayerM = dist - playerMeters,
                    lateralLaneOffset = lanes[laneIdx % lanes.size],
                    colorHex = entry.profile.colorHex,
                ),
            )
            laneIdx++
        }
        return out
    }

    private fun computeRankInfo(ghosts: List<GhostRenderState>, playerMeters: Float): ActiveRankInfo {
        val ahead = ghosts.filter { it.distanceMeters > playerMeters }.sortedBy { it.distanceMeters }
        val rank = ahead.size + 1
        val nearestAhead = ahead.firstOrNull()
        return ActiveRankInfo(
            rank = rank,
            totalRacers = ghosts.size + 1,
            aheadName = nearestAhead?.name,
            gapToAheadMeters = nearestAhead?.let { it.distanceMeters - playerMeters },
        )
    }

    fun courseTargetMeters(pack: WaterwayPack, mode: RaceMode): Float =
        mode.targetMetersOverride?.coerceAtMost(pack.lengthMeters) ?: pack.lengthMeters

    fun getActiveSpline(): RiverSpline? = activeSpline
    fun getWaterwayRepository() = waterwayRepo
    fun pairedBluetoothDevices(): List<Pair<String, String>> = hrMonitor.pairedDevices()

    fun updateProjectedGhostTags(tags: List<ProjectedGhostTag>) {
        _uiState.update { it.copy(projectedGhostTags = tags) }
    }

    fun selectProfile(profile: ProfileEntity) {
        _uiState.update { it.copy(activeProfile = profile) }
        hrMonitor.setPreferredMac(profile.hrMac)
        rowerHal.setBaseResistance(profile.preferredResistance)
        viewModelScope.launch { refreshProfileAndBoard() }
    }

    fun addProfile(name: String, colorHex: String, emoji: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val created = repo.addProfile(name, colorHex, emoji)
            selectProfile(created)
        }
    }

    fun updateProfileHrMac(mac: String?) {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val updated = profile.copy(hrMac = mac)
            repo.updateProfile(updated)
            _uiState.update { it.copy(activeProfile = updated) }
            hrMonitor.setPreferredMac(mac)
        }
    }

    fun equipBoat(boatId: String) {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val updated = profile.copy(equippedBoatId = boatId)
            repo.updateProfile(updated)
            _uiState.update { it.copy(activeProfile = updated) }
        }
    }

    fun equipJersey(jerseyId: String) {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val updated = profile.copy(equippedJerseyId = jerseyId)
            repo.updateProfile(updated)
            _uiState.update { it.copy(activeProfile = updated) }
        }
    }

    fun checkInToday() {
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val summary = repo.checkInToday(profile.id)
            _uiState.update { it.copy(checkInSummary = summary) }
            refreshProfileAndBoard()
        }
    }

    fun selectWaterway(pack: WaterwayPack) {
        activeSpline = RiverSpline(pack)
        _uiState.update { it.copy(selectedWaterway = pack) }
        viewModelScope.launch { refreshProfileAndBoard() }
    }

    fun selectRaceMode(mode: RaceMode) {
        _uiState.update { it.copy(selectedRaceMode = mode) }
    }

    fun startRowing() {
        val pack = _uiState.value.selectedWaterway ?: return
        activeSpline = RiverSpline(pack)
        ghostRecorder.reset()
        sessionStrokeWatts.clear()
        sessionPeakWatts = 0f
        passedGhostIds.clear()
        lastAppliedZoneLabel = null
        lastMilestoneAnnounced = null
        lastAudioStrokePhase = StrokePhase.Idle
        rowerHal.resetSession()
        _uiState.value.activeProfile?.let { rowerHal.setBaseResistance(it.preferredResistance) }
        rowerHal.startSession()
        audioEngine.start()
        _uiState.update {
            it.copy(
                screen = AppScreen.Rowing,
                sessionResult = null,
                lastCompletedWorkout = null,
                lastSessionStrokeWatts = emptyList(),
            )
        }
    }

    fun togglePause() {
        when (_uiState.value.telemetry.sessionPhase) {
            SessionPhase.Running -> {
                rowerHal.pauseSession()
                audioEngine.updateState(0f, false)
            }
            SessionPhase.Paused, SessionPhase.Idle -> rowerHal.startSession()
        }
    }

    fun toggleSound() {
        val next = !_uiState.value.soundEnabled
        prefs.soundEnabled = next
        audioEngine.enabled = next
        _uiState.update { it.copy(soundEnabled = next) }
    }

    fun onAppBackground() {
        audioEngine.stop()
        if (_uiState.value.screen != AppScreen.Rowing) {
            halPausedForBackground = true
            viewModelScope.launch { rowerHal.stop() }
        }
    }

    fun onAppForeground() {
        if (_uiState.value.screen == AppScreen.Rowing) {
            audioEngine.start()
        }
        if (halPausedForBackground) {
            halPausedForBackground = false
            startRowerHal()
        }
    }

    fun setBaseResistance(level: Int) {
        rowerHal.setBaseResistance(level)
        val profile = _uiState.value.activeProfile ?: return
        viewModelScope.launch {
            val updated = profile.copy(preferredResistance = level)
            repo.updateProfile(updated)
            _uiState.update { it.copy(activeProfile = updated) }
        }
    }

    fun setMockEffort(spm: Float, watts: Float) {
        (rowerHal as? MockRowerHal)?.setMockEffort(spm, watts)
    }

    fun finishRow(completedCourse: Boolean = false) {
        rowerHal.pauseSession()
        val state = _uiState.value
        val profile = state.activeProfile
        val pack = state.selectedWaterway
        val t = state.telemetry
        if (profile == null || pack == null || t.distanceMeters < 20f) {
            exitToHub()
            return
        }
        val targetM = courseTargetMeters(pack, state.selectedRaceMode)
        val finished = completedCourse || t.distanceMeters >= targetM
        val workout = WorkoutEntity(
            profileId = profile.id,
            waterwayId = pack.id,
            waterwayName = pack.name,
            raceMode = state.selectedRaceMode.name,
            distanceMeters = t.distanceMeters,
            elapsedSec = t.elapsedSec.coerceAtLeast(1),
            avgWatts = t.avgWatts ?: t.watts ?: 0f,
            peakWatts = sessionPeakWatts.coerceAtLeast(t.watts ?: 0f),
            avgSplitSecPer500 = t.avgSplitSecPer500 ?: t.splitSecPer500 ?: 0f,
            avgSpm = t.spm ?: 0f,
            calories = t.calories,
            strokes = t.strokeCount,
            finishedCourse = finished,
            beatGhostCount = passedGhostIds.size,
            ghostTimelineCsv = ghostRecorder.serialize(t.elapsedSec, t.distanceMeters),
        )
        audioEngine.stop()
        val strokeSamplesCopy = sessionStrokeWatts.toList()
        viewModelScope.launch {
            val result = repo.saveWorkoutAndEvaluateRewards(workout)
            CatchBridge.broadcastWorkoutCompleted(
                context = app,
                profileName = profile.name,
                waterwayId = pack.id,
                waterwayName = pack.name,
                distanceMeters = workout.distanceMeters,
                elapsedSec = workout.elapsedSec,
                avgWatts = workout.avgWatts,
                avgSplitSecPer500 = workout.avgSplitSecPer500,
                calories = workout.calories,
                strokes = workout.strokes,
            )
            refreshProfileAndBoard()
            _uiState.update {
                it.copy(
                    sessionResult = result,
                    lastCompletedWorkout = workout,
                    lastSessionStrokeWatts = strokeSamplesCopy,
                )
            }
        }
    }

    fun exitToHub() {
        audioEngine.stop()
        rowerHal.resetSession()
        _uiState.update {
            it.copy(
                screen = AppScreen.Hub,
                sessionResult = null,
                lastCompletedWorkout = null,
                projectedGhostTags = emptyList(),
            )
        }
        viewModelScope.launch { refreshProfileAndBoard() }
    }

    fun reloadWaterways() {
        viewModelScope.launch {
            val packs = withContext(Dispatchers.IO) { waterwayRepo.loadAll() }
            val currentId = _uiState.value.selectedWaterway?.id
            val nextSelected = packs.firstOrNull { it.id == currentId } ?: packs.firstOrNull()
            nextSelected?.let { activeSpline = RiverSpline(it) }
            _uiState.update { it.copy(waterways = packs, selectedWaterway = nextSelected) }
            refreshProfileAndBoard()
        }
    }

    fun importWaterwayUri(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, importStatus = "Importing waterway pack...") }
            runCatching { waterwayImporter.importFromUri(uri) }
                .onSuccess { pack ->
                    reloadWaterways()
                    selectWaterway(pack)
                    _uiState.update {
                        it.copy(isImporting = false, importStatus = "Imported \"${pack.name}\" (${pack.lengthMeters.toInt()}m)")
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isImporting = false, importStatus = "Import failed: ${err.message}")
                    }
                }
        }
    }

    fun importWaterwayUrl(url: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(isImporting = true, importStatus = "Downloading waterway pack...") }
            runCatching { waterwayImporter.importFromUrl(url) }
                .onSuccess { pack ->
                    reloadWaterways()
                    selectWaterway(pack)
                    _uiState.update {
                        it.copy(isImporting = false, importStatus = "Imported \"${pack.name}\" (${pack.lengthMeters.toInt()}m)")
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isImporting = false, importStatus = "Import failed: ${err.message}")
                    }
                }
        }
    }

    fun deleteCustomWaterway(pack: WaterwayPack) {
        viewModelScope.launch(Dispatchers.IO) {
            waterwayRepo.deleteCustomPack(pack)
            reloadWaterways()
        }
    }

    fun setAutoDragEnabled(enabled: Boolean) {
        prefs.autoDragEnabled = enabled
        _uiState.update { it.copy(autoDragEnabled = enabled) }
        if (!enabled) rowerHal.setEnvironmentDrag(0, "MANUAL")
    }

    fun setForceMockRower(forceMock: Boolean) {
        prefs.forceMockRower = forceMock
        _uiState.update { it.copy(forceMockRower = forceMock) }
        viewModelScope.launch {
            rowerHal.stop()
            rowerHal = withContext(Dispatchers.IO) { RowerHalFactory.create(viewModelScope, forceMock) }
            startRowerHal()
        }
    }

    fun setUpdateChannel(channel: UpdateChannel) {
        prefs.channel = channel
        _uiState.update { it.copy(updateChannel = channel) }
    }

    fun checkForUpdates() {
        viewModelScope.launch {
            _uiState.update { it.copy(updateState = UpdateState.Checking) }
            runCatching { UpdateChecker.latest(_uiState.value.updateChannel) }
                .onSuccess { release ->
                    _uiState.update {
                        it.copy(
                            updateState = if (release != null) UpdateState.Available(release) else UpdateState.UpToDate,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(updateState = UpdateState.Failed(err.message ?: "Update check failed")) }
                }
        }
    }

    fun installUpdate(release: Release) {
        viewModelScope.launch {
            _uiState.update { it.copy(updateState = UpdateState.Downloading(release, 0f)) }
            runCatching {
                val apk = UpdateInstaller.download(app, release) { progress ->
                    _uiState.update { it.copy(updateState = UpdateState.Downloading(release, progress)) }
                }
                _uiState.update { it.copy(updateState = UpdateState.Installing(release)) }
                UpdateInstaller.install(app, apk)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(updateState = UpdateState.Failed(err.message ?: "Install failed", release))
                }
            }
        }
    }

    private suspend fun refreshProfileAndBoard() {
        val profile = _uiState.value.activeProfile
        val pack = _uiState.value.selectedWaterway
        val board = pack?.let { repo.getWaterwayLeaderboard(it.id) }.orEmpty()
        val checkIns = profile?.let { repo.getCheckInSummary(it.id) }
        val stats = profile?.let { repo.getStatsSummary(it.id) }
        val trophies = profile?.let { repo.getEarnedTrophyIds(it.id) }.orEmpty()
        val challenges = profile?.let { repo.getChallenges(it.id) }.orEmpty()
        _uiState.update {
            it.copy(
                leaderboard = board,
                checkInSummary = checkIns,
                statsSummary = stats,
                earnedTrophyIds = trophies,
                challenges = challenges,
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioEngine.stop()
        hrMonitor.disconnect()
    }
}
