package app.crewrower.ui

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import app.crewrower.ui.hub.CrewHubScreen
import app.crewrower.ui.hud.RegattaCockpitScreen
import app.crewrower.ui.theme.CrewTheme

class MainActivity : ComponentActivity() {
    private val viewModel: CrewViewModel by viewModels()

    private val pickWaterwayLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.importWaterwayUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()
        viewModel.applyLaunchIntent(intent)

        setContent {
            CrewTheme {
                val state by viewModel.uiState.collectAsState()
                val pack = state.selectedWaterway
                val spline = viewModel.getActiveSpline()

                if (state.screen == AppScreen.Rowing && pack != null && spline != null) {
                    RegattaCockpitScreen(
                        state = state,
                        pack = pack,
                        spline = spline,
                        waterwayRepository = viewModel.getWaterwayRepository(),
                        sceneStateRef = viewModel.sceneStateRef,
                        onGhostTagsProjected = viewModel::updateProjectedGhostTags,
                        onToggleSound = viewModel::toggleSound,
                        onTogglePause = viewModel::togglePause,
                        onFinishRow = { viewModel.finishRow(completedCourse = false) },
                        onExitToHub = viewModel::exitToHub,
                        onSetResistance = viewModel::setBaseResistance,
                        onSetAutoDrag = viewModel::setAutoDragEnabled,
                        onSetMockEffort = viewModel::setMockEffort,
                    )
                } else {
                    CrewHubScreen(
                        state = state,
                        customWaterwaysPath = viewModel.getWaterwayRepository().customWaterwaysDir().absolutePath,
                        pairedBtDevices = viewModel.pairedBluetoothDevices(),
                        onSelectProfile = viewModel::selectProfile,
                        onAddProfile = viewModel::addProfile,
                        onSetProfileHrMac = viewModel::updateProfileHrMac,
                        onCheckInToday = viewModel::checkInToday,
                        onSelectWaterway = viewModel::selectWaterway,
                        onSelectRaceMode = viewModel::selectRaceMode,
                        onStartRowing = viewModel::startRowing,
                        onEquipBoat = viewModel::equipBoat,
                        onEquipJersey = viewModel::equipJersey,
                        onPickWaterwayFile = {
                            pickWaterwayLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
                        },
                        onImportWaterwayUrl = viewModel::importWaterwayUrl,
                        onReloadWaterways = viewModel::reloadWaterways,
                        onDeleteCustomWaterway = viewModel::deleteCustomWaterway,
                        onSetAutoDrag = viewModel::setAutoDragEnabled,
                        onSetForceMock = viewModel::setForceMockRower,
                        onSetUpdateChannel = viewModel::setUpdateChannel,
                        onCheckForUpdates = viewModel::checkForUpdates,
                        onInstallUpdate = viewModel::installUpdate,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        viewModel.onAppForeground()
    }

    override fun onStop() {
        super.onStop()
        viewModel.onAppBackground()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        viewModel.applyLaunchIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }
}
