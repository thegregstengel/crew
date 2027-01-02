package app.crewrower.ui.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import app.crewrower.render.FilamentRiverView
import app.crewrower.render.GhostRenderState
import app.crewrower.render.ProjectedGhostTag
import app.crewrower.render.RiverSceneState
import app.crewrower.rower.RowerTelemetry
import app.crewrower.rower.SessionPhase
import app.crewrower.rower.TelemetrySource
import app.crewrower.ui.ActiveRankInfo
import app.crewrower.ui.CrewUiState
import app.crewrower.ui.theme.CrewAmber
import app.crewrower.ui.theme.CrewCyan
import app.crewrower.ui.theme.CrewGlassBg
import app.crewrower.ui.theme.CrewGlassBorder
import app.crewrower.ui.theme.CrewGreen
import app.crewrower.ui.theme.CrewNavyElevated
import app.crewrower.ui.theme.CrewOrange
import app.crewrower.ui.theme.CrewRed
import app.crewrower.ui.theme.CrewTextPrimary
import app.crewrower.ui.theme.CrewTextSecondary
import app.crewrower.ui.theme.formatClock
import app.crewrower.ui.theme.formatSplit
import app.crewrower.ui.theme.parseComposeColor
import app.crewrower.waterway.RiverSpline
import app.crewrower.waterway.WaterwayPack
import app.crewrower.waterway.WaterwayRepository
import app.crewrower.waterway.ZoneType
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/**
 * Approved Layout #2B — "Regatta Cockpit":
 * Full-bleed close 3rd-person low-poly 3D river view (starting behind the rower to the bow)
 * with top broadcast banner, left 120 Hz Power Curve / Stroke / Drag rail, right vertical
 * Race Map spline, floating 3D-projected ghost tags, and 5 high-contrast bottom metric cards.
 */
@Composable
fun RegattaCockpitScreen(
    state: CrewUiState,
    pack: WaterwayPack,
    spline: RiverSpline,
    waterwayRepository: WaterwayRepository,
    sceneStateRef: AtomicReference<RiverSceneState>,
    onGhostTagsProjected: (List<ProjectedGhostTag>) -> Unit,
    onToggleSound: () -> Unit,
    onTogglePause: () -> Unit,
    onFinishRow: () -> Unit,
    onExitToHub: () -> Unit,
    onSetResistance: (Int) -> Unit,
    onSetAutoDrag: (Boolean) -> Unit,
    onSetMockEffort: (Float, Float) -> Unit,
) {
    var showDragDialog by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. Full-bleed Google Filament PBR 3D scene (shadows, IBL, ACES, FXAA, bloom & rigged GLB hero!)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                FilamentRiverView(
                    context = ctx,
                    pack = pack,
                    spline = spline,
                    repository = waterwayRepository,
                    stateRef = sceneStateRef,
                    onGhostTagsProjected = onGhostTagsProjected,
                )
            },
        )

        // 2. Floating 3D-projected family ghost pills
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val wPx = constraints.maxWidth.toFloat()
            val hPx = constraints.maxHeight.toFloat()
            for (tag in state.projectedGhostTags) {
                val sign = if (tag.deltaMeters >= 0f) "+" else ""
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                x = (tag.screenX * wPx - 56f).roundToInt(),
                                y = (tag.screenY * hPx - 18f).roundToInt(),
                            )
                        }
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xBB0B1926))
                        .border(1.dp, parseComposeColor(tag.colorHex), RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "${tag.name}  $sign${tag.deltaMeters.toInt()}m",
                        color = CrewTextPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }

        // 3. Top-center Broadcast Banner (pixel-matched to regatta-cockpit.jpg at 1920x1080 160dpi)
        BroadcastBanner(
            waterwayName = pack.name.uppercase(),
            landmarkLine = state.upcomingLandmarkLabel,
            rankInfo = state.rankInfo,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 30.dp),
        )

        // 4. Top-left Demo Effort Controls (only shown when using Mock rower)
        if (state.telemetry.source == TelemetrySource.Mock) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 48.dp, top = 30.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(CrewGlassBg)
                    .border(1.dp, CrewGlassBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("DEMO", color = CrewAmber, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { onSetMockEffort(20f, 135f) }) { Text("Easy", fontSize = 14.sp) }
                TextButton(onClick = { onSetMockEffort(25f, 210f) }) { Text("Cruise", fontSize = 14.sp) }
                TextButton(onClick = { onSetMockEffort(31f, 300f) }) { Text("Sprint", fontSize = 14.sp) }
            }
        }

        // 5. Top-right Quick Controls (Sound, Drag/Settings, Pause, Finish)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(end = 46.dp, top = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            GlassIconButton(onClick = onToggleSound) {
                Icon(
                    if (state.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = if (state.soundEnabled) "Mute Audio" else "Enable Audio",
                    tint = if (state.soundEnabled) CrewCyan else CrewTextSecondary,
                    modifier = Modifier.size(28.dp),
                )
            }
            GlassIconButton(onClick = { showDragDialog = true }) {
                Icon(Icons.Default.Settings, contentDescription = "Drag & Settings", tint = CrewTextPrimary, modifier = Modifier.size(28.dp))
            }
            GlassIconButton(onClick = onTogglePause) {
                val running = state.telemetry.sessionPhase == SessionPhase.Running
                Icon(
                    if (running) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (running) "Pause" else "Resume",
                    tint = CrewTextPrimary,
                    modifier = Modifier.size(30.dp),
                )
            }
            GlassIconButton(onClick = onFinishRow) {
                Icon(Icons.Default.Stop, contentDescription = "Finish Row", tint = CrewOrange, modifier = Modifier.size(28.dp))
            }
        }

        // 6. Left Telemetry Rail (Power Curve + Catch-to-Finish Stroke Gauge + Drag)
        LeftTelemetryRail(
            telemetry = state.telemetry,
            onTapDrag = { showDragDialog = true },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 48.dp, bottom = 58.dp),
        )

        // 7. Right Tall Vertical Race Map (quantized to whole meters to avoid redundant redraws)
        RaceMapRail(
            pack = pack,
            spline = spline,
            playerMeters = state.telemetry.distanceMeters.toInt().toFloat(),
            ghosts = state.liveGhostPositions,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 48.dp, bottom = 58.dp),
        )

        // 8. Bold Frosted-Glass 5-Card Bottom Telemetry Dock (pixel-matched to regatta-cockpit.jpg)
        BottomTelemetryDock(
            telemetry = state.telemetry,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(0.69f)
                .padding(bottom = 32.dp),
        )

        // Paused overlay banner
        if (state.telemetry.sessionPhase == SessionPhase.Paused && state.sessionResult == null) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xE6081420))
                    .border(1.5.dp, CrewCyan, RoundedCornerShape(18.dp))
                    .padding(horizontal = 32.dp, vertical = 22.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("ROW PAUSED", color = CrewTextPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(onClick = onTogglePause) { Text("Resume") }
                        OutlinedButton(onClick = onFinishRow) { Text("Finish & Save") }
                    }
                }
            }
        }

        // Drag / Auto-Drag quick dialog
        if (showDragDialog) {
            val range = state.telemetry.resistanceRange
            AlertDialog(
                onDismissRequest = { showDragDialog = false },
                title = { Text("Resistance & River Drag") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            "Base Drag: ${state.telemetry.baseResistance}  (Active: ${state.telemetry.resistance} · ${state.telemetry.currentCondition})",
                            color = CrewTextPrimary,
                        )
                        Slider(
                            value = state.telemetry.baseResistance.toFloat(),
                            onValueChange = { onSetResistance(it.roundToInt()) },
                            valueRange = range.first.toFloat()..range.last.toFloat(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Dynamic River Drag", fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Adjust resistance in rapids, headwinds & tailwinds",
                                    fontSize = 12.sp,
                                    color = CrewTextSecondary,
                                )
                            }
                            Switch(checked = state.autoDragEnabled, onCheckedChange = onSetAutoDrag)
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showDragDialog = false }) { Text("Done") } },
            )
        }

        // Session Complete Summary + Rewards Dialog
        val result = state.sessionResult
        val completed = state.lastCompletedWorkout
        if (result != null && completed != null) {
            AlertDialog(
                onDismissRequest = onExitToHub,
                title = {
                    Column {
                        Text(
                            if (completed.finishedCourse) "COURSE COMPLETE!" else "ROW SAVED",
                            color = CrewCyan,
                            fontWeight = FontWeight.ExtraBold,
                        )
                        if (result.isNewPersonalBest) {
                            Text("NEW PERSONAL BEST!", color = CrewAmber, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${completed.waterwayName} · ${completed.distanceMeters.toInt()}m in ${formatClock(completed.elapsedSec)}")
                        Text(
                            "Avg Split: ${formatSplit(completed.avgSplitSecPer500)}  |  Avg: ${completed.avgWatts.toInt()}W  |  Peak: ${completed.peakWatts.toInt()}W  |  ${completed.calories.toInt()} kcal",
                            color = CrewTextSecondary,
                            fontSize = 13.sp,
                        )
                        if (state.lastSessionStrokeWatts.size >= 2) {
                            Spacer(Modifier.height(2.dp))
                            Text("SESSION POWER BY STROKE", color = CrewTextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            Canvas(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0A1826))
                                    .padding(6.dp),
                            ) {
                                val samples = state.lastSessionStrokeWatts
                                val maxW = (samples.maxOrNull() ?: 220f).coerceAtLeast(120f)
                                val path = Path()
                                samples.forEachIndexed { idx, w ->
                                    val x = idx.toFloat() / samples.lastIndex * size.width
                                    val y = size.height - (w / maxW).coerceIn(0f, 1f) * (size.height * 0.85f) - 2f
                                    if (idx == 0) path.moveTo(x, y) else path.lineTo(x, y)
                                }
                                drawPath(path, color = CrewCyan, style = Stroke(width = 3.5f, cap = StrokeCap.Round))
                            }
                        }
                        if (result.newlyEarnedTrophies.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text("TROPHIES UNLOCKED", color = CrewAmber, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            result.newlyEarnedTrophies.forEach { t ->
                                Text("${t.icon} ${t.title} — ${t.description}", fontSize = 13.sp)
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = onExitToHub,
                        colors = ButtonDefaults.buttonColors(containerColor = CrewCyan),
                    ) {
                        Text("Back to Hub")
                    }
                },
            )
        }
    }
}

private val FrostedPanelBrush = Brush.verticalGradient(
    colors = listOf(Color(0xD421384A), Color(0xDF142636)),
)
private val FrostedBorderBrush = Brush.verticalGradient(
    colors = listOf(Color(0x70BCEBFF), Color(0x38669CB8)),
)

@Composable
private fun GlassIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(58.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(FrostedPanelBrush)
            .border(1.3.dp, FrostedBorderBrush, RoundedCornerShape(15.dp)),
        content = content,
    )
}

@Composable
private fun BroadcastBanner(
    waterwayName: String,
    landmarkLine: String,
    rankInfo: ActiveRankInfo?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .width(652.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(FrostedPanelBrush)
                .border(1.4.dp, FrostedBorderBrush, RoundedCornerShape(20.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Bold glowing cyan top accent strip matching regatta-cockpit.jpg
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF19D3EE), Color(0xFF4BF3FF), Color(0xFF19D3EE)),
                        ),
                    ),
            )
            Column(
                modifier = Modifier.padding(horizontal = 36.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "CREW · $waterwayName",
                    color = Color.White,
                    fontSize = 35.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.4.sp,
                    maxLines = 1,
                )
                if (landmarkLine.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = landmarkLine,
                        color = Color(0xFFD2E6F2),
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }
        if (rankInfo != null) {
            val gapText = if (rankInfo.aheadName != null && rankInfo.gapToAheadMeters != null) {
                "  ·  -${rankInfo.gapToAheadMeters.toInt()}m to ${rankInfo.aheadName}"
            } else {
                "  ·  LEADING!"
            }
            Box(
                modifier = Modifier
                    .offset(y = (-16).dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(Color(0xFF28D6F0), Color(0xFF46EEFF), Color(0xFF28D6F0)),
                        ),
                    )
                    .border(1.2.dp, Color(0xAAFFFFFF), RoundedCornerShape(24.dp))
                    .padding(horizontal = 24.dp, vertical = 7.dp),
            ) {
                Text(
                    text = "RANK #${rankInfo.rank} / ${rankInfo.totalRacers}$gapText",
                    color = Color(0xFF0A2432),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.4.sp,
                )
            }
        }
    }
}

@Composable
private fun LeftTelemetryRail(
    telemetry: RowerTelemetry,
    onTapDrag: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.width(272.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Power Curve Sparkline (large frosted card with glowing cyan Bezier spline)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(FrostedPanelBrush)
                .border(1.3.dp, FrostedBorderBrush, RoundedCornerShape(18.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Text(
                "POWER CURVE",
                color = Color(0xFFD0E3EE),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.9.sp,
            )
            Spacer(Modifier.height(10.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp),
            ) {
                val baseY = size.height * 0.92f
                drawLine(Color(0x28FFFFFF), Offset(0f, size.height * 0.28f), Offset(size.width, size.height * 0.28f), 1.2f)
                drawLine(Color(0x28FFFFFF), Offset(0f, size.height * 0.60f), Offset(size.width, size.height * 0.60f), 1.2f)
                drawLine(Color(0x40FFFFFF), Offset(0f, baseY), Offset(size.width, baseY), 1.5f)
                val samples = telemetry.powerCurveSamples
                if (samples.size >= 2) {
                    val maxW = (samples.maxOrNull() ?: 250f).coerceAtLeast(150f)
                    val pts = samples.mapIndexed { idx, w ->
                        Offset(
                            x = idx.toFloat() / samples.lastIndex * size.width,
                            y = baseY - (w / maxW).coerceIn(0f, 1f) * (size.height * 0.80f),
                        )
                    }
                    val linePath = Path().apply {
                        moveTo(pts.first().x, pts.first().y)
                        for (i in 1 until pts.size) {
                            val prev = pts[i - 1]
                            val cur = pts[i]
                            val midX = (prev.x + cur.x) * 0.5f
                            cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
                        }
                    }
                    val fillPath = Path().apply {
                        addPath(linePath)
                        lineTo(pts.last().x, baseY)
                        lineTo(pts.first().x, baseY)
                        close()
                    }
                    drawPath(
                        fillPath,
                        brush = Brush.verticalGradient(listOf(Color(0x662AE8FF), Color(0x042AE8FF))),
                    )
                    // Soft cyan neon halo + crisp bright core stroke
                    drawPath(linePath, color = Color(0x4422E4FF), style = Stroke(width = 13f, cap = StrokeCap.Round))
                    drawPath(linePath, color = Color(0xFF66F4FF), style = Stroke(width = 4.8f, cap = StrokeCap.Round))
                }
            }
        }

        // Catch -> Finish Vertical Stroke Gauge (Catch upper, Finish lower matching regatta-cockpit.jpg!)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(FrostedPanelBrush)
                .border(1.3.dp, FrostedBorderBrush, RoundedCornerShape(18.dp))
                .padding(horizontal = 18.dp, vertical = 14.dp),
        ) {
            Text(
                "STROKE",
                color = Color(0xFFD0E3EE),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.9.sp,
            )
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.height(198.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(34.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0x99122434))
                        .border(1.4.dp, Color(0x6692BCD4), RoundedCornerShape(10.dp))
                        .padding(3.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val frac = telemetry.handlePositionNorm.coerceIn(0.08f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(frac)
                            .clip(RoundedCornerShape(7.dp))
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color(0xFFF6FCFF), Color(0xFFD4EEF8), Color(0xFF9EDCEB)),
                                ),
                            ),
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(vertical = 18.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.width(12.dp).height(1.5.dp).background(Color(0x88FFFFFF)))
                        Text("Catch", color = Color(0xFFE6F2F8), fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    }
                    telemetry.driveRecoveryRatio?.let { ratio ->
                        Text("1:${"%.1f".format(ratio)}", color = CrewCyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.width(12.dp).height(1.5.dp).background(Color(0x66FFFFFF)))
                        Text("Finish", color = Color(0xFFAEC6D6), fontSize = 18.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        // Drag / Current Condition Pill
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(FrostedPanelBrush)
                .border(
                    1.3.dp,
                    if (telemetry.autoDragDelta > 0) Brush.verticalGradient(listOf(CrewOrange, CrewAmber)) else FrostedBorderBrush,
                    RoundedCornerShape(14.dp),
                )
                .clickable(onClick = onTapDrag)
                .padding(horizontal = 18.dp, vertical = 13.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "DRAG",
                    color = Color(0xFFAEC6D6),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.8.sp,
                )
                Text(
                    text = "${telemetry.resistance}",
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
                Text(
                    text = "·  ${telemetry.currentCondition}",
                    color = if (telemetry.autoDragDelta > 0) CrewAmber else Color(0xFFD0E3EE),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun RaceMapRail(
    pack: WaterwayPack,
    spline: RiverSpline,
    playerMeters: Float,
    ghosts: List<GhostRenderState>,
    modifier: Modifier = Modifier,
) {
    val poly = remember(pack.id) { spline.normalizedPolyline(64) }
    fun mapX(nx: Float): Float = 0.48f + (nx - 0.5f) * 0.34f

    Column(
        modifier = modifier
            .width(276.dp)
            .height(506.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(FrostedPanelBrush)
            .border(1.4.dp, FrostedBorderBrush, RoundedCornerShape(22.dp))
            .padding(horizontal = 20.dp, vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "RACE MAP",
            color = Color(0xFFD5E6F0),
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.1.sp,
            modifier = Modifier.align(Alignment.Start),
        )
        Spacer(Modifier.height(10.dp))
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padY = 26f
                val usableH = size.height - padY * 2f

                fun toPx(nx: Float, ny: Float): Offset =
                    Offset(mapX(nx) * size.width, size.height - padY - ny * usableH)

                // Subtle canyon bank topographic contours flanking the river
                for (offset in listOf(-46f, -26f, 26f, 46f)) {
                    val contour = Path()
                    poly.forEachIndexed { idx, (nx, ny) ->
                        val pt = toPx(nx, ny)
                        val cx = (pt.x + offset).coerceIn(2f, size.width - 2f)
                        if (idx == 0) contour.moveTo(cx, pt.y) else contour.lineTo(cx, pt.y)
                    }
                    drawPath(contour, color = Color(0x169CCCE4), style = Stroke(width = 1.8f))
                }

                // Base river channel with soft translucent outer glow
                val path = Path()
                poly.forEachIndexed { idx, (nx, ny) ->
                    val pt = toPx(nx, ny)
                    if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                }
                drawPath(path, color = Color(0x2838BDF8), style = Stroke(width = 28f, cap = StrokeCap.Round))
                drawPath(path, color = Color(0xFF3E6F8E), style = Stroke(width = 13f, cap = StrokeCap.Round))
                drawPath(path, color = Color(0xFF7AD6F2), style = Stroke(width = 4.5f, cap = StrokeCap.Round))

                // Glowing orange rapids bend
                for (zone in pack.zones.filter { it.type == ZoneType.Rapids }) {
                    val zPath = Path()
                    var started = false
                    for (s in 0..18) {
                        val d = zone.startM + (zone.endM - zone.startM) * (s / 18f)
                        val (nx, ny) = spline.normalizedPointAt(d)
                        val pt = toPx(nx, ny)
                        if (!started) {
                            zPath.moveTo(pt.x, pt.y)
                            started = true
                        } else {
                            zPath.lineTo(pt.x, pt.y)
                        }
                    }
                    drawPath(zPath, color = Color(0x55FF8826), style = Stroke(width = 26f, cap = StrokeCap.Round))
                    drawPath(zPath, color = CrewOrange, style = Stroke(width = 11f, cap = StrokeCap.Round))
                }

                // Glowing cyan progress trail up to the player
                val progPath = Path()
                var startedProg = false
                val steps = 20
                for (s in 0..steps) {
                    val d = playerMeters * (s / steps.toFloat())
                    val (nx, ny) = spline.normalizedPointAt(d)
                    val pt = toPx(nx, ny)
                    if (!startedProg) {
                        progPath.moveTo(pt.x, pt.y)
                        startedProg = true
                    } else {
                        progPath.lineTo(pt.x, pt.y)
                    }
                }
                if (playerMeters > 1f) {
                    drawPath(progPath, color = Color(0x4C22D3EE), style = Stroke(width = 22f, cap = StrokeCap.Round))
                    drawPath(progPath, color = CrewCyan, style = Stroke(width = 7.5f, cap = StrokeCap.Round))
                }

                // Family ghost markers (glowing halo + crisp dot)
                for (g in ghosts) {
                    val (gx, gy) = spline.normalizedPointAt(g.distanceMeters)
                    val pt = toPx(gx, gy)
                    val gCol = parseComposeColor(g.colorHex)
                    drawCircle(color = gCol.copy(alpha = 0.30f), radius = 16f, center = pt)
                    drawCircle(color = gCol, radius = 9f, center = pt)
                    drawCircle(color = Color.White.copy(alpha = 0.90f), radius = 3.8f, center = pt)
                }

                // Glowing cyan player navigation arrow
                val (px, py) = spline.normalizedPointAt(playerMeters)
                val p = toPx(px, py)
                drawCircle(color = Color(0x4C22D3EE), radius = 24f, center = p)
                val chevron = Path().apply {
                    moveTo(p.x, p.y - 20f)
                    lineTo(p.x + 14.5f, p.y + 14f)
                    lineTo(p.x, p.y + 5f)
                    lineTo(p.x - 14.5f, p.y + 14f)
                    close()
                }
                drawPath(chevron, color = CrewCyan)
                drawPath(chevron, color = Color(0xDDFFFFFF), style = Stroke(width = 2.2f))
            }

            // Crisp non-overlapping inline labels (RAPIDS on left, You & Ghosts cleanly on right!)
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val wPx = constraints.maxWidth.toFloat()
                val hPx = constraints.maxHeight.toFloat()
                val padY = 26f
                val usableH = (hPx - padY * 2f).coerceAtLeast(1f)

                val (px, py) = spline.normalizedPointAt(playerMeters)
                Text(
                    text = "You",
                    color = Color(0xFF4FF2FF),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.offset {
                        IntOffset(
                            x = (mapX(px) * wPx + 22f).coerceIn(10f, (wPx - 64f).coerceAtLeast(10f)).roundToInt(),
                            y = (hPx - padY - py * usableH - 16f).coerceIn(0f, (hPx - 28f).coerceAtLeast(0f)).roundToInt(),
                        )
                    },
                )

                pack.zones.firstOrNull { it.type == ZoneType.Rapids }?.let { rz ->
                    val (_, ry) = spline.normalizedPointAt((rz.startM + rz.endM) * 0.5f)
                    Text(
                        text = "RAPIDS",
                        color = Color(0xFFFFA54C),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.7.sp,
                        modifier = Modifier.offset {
                            IntOffset(
                                x = 2,
                                y = (hPx - padY - ry * usableH - 12f).coerceIn(0f, (hPx - 24f).coerceAtLeast(0f)).roundToInt(),
                            )
                        },
                    )
                }

                ghosts.take(3).forEach { g ->
                    val (gx, gy) = spline.normalizedPointAt(g.distanceMeters)
                    Text(
                        text = g.name,
                        color = Color(0xFFEAF6FC),
                        fontSize = 19.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.offset {
                            IntOffset(
                                x = (mapX(gx) * wPx + 20f).coerceIn(10f, (wPx - 80f).coerceAtLeast(10f)).roundToInt(),
                                y = (hPx - padY - gy * usableH - 14f).coerceIn(0f, (hPx - 24f).coerceAtLeast(0f)).roundToInt(),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomTelemetryDock(
    telemetry: RowerTelemetry,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(146.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(FrostedPanelBrush)
            .border(1.5.dp, FrostedBorderBrush, RoundedCornerShape(24.dp))
            .padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MetricCard(
            value = formatSplit(telemetry.splitSecPer500),
            unit = null,
            label = "/500m",
            modifier = Modifier.weight(1f),
        )
        MetricCard(
            value = "${telemetry.watts?.toInt() ?: 0}",
            unit = "W",
            label = "WATTS",
            modifier = Modifier.weight(1f),
        )
        MetricCard(
            value = "${telemetry.spm?.toInt() ?: 0}",
            unit = null,
            label = "SPM",
            emphasized = true,
            modifier = Modifier.weight(0.95f),
        )
        MetricCard(
            value = "%,d".format(telemetry.distanceMeters.toInt()),
            unit = "m",
            label = formatClock(telemetry.elapsedSec),
            modifier = Modifier.weight(1.1f),
        )
        HeartRateCard(
            bpm = telemetry.heartRateBpm,
            zone = telemetry.hrZone,
            modifier = Modifier.weight(1.15f),
        )
    }
}

@Composable
private fun MetricCard(
    value: String,
    unit: String?,
    label: String,
    emphasized: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x55102232))
            .border(1.1.dp, Color(0x389BD5EE), RoundedCornerShape(16.dp))
            .padding(horizontal = 10.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                value,
                color = Color.White,
                fontSize = if (emphasized) 54.sp else 46.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            if (unit != null) {
                Text(
                    unit,
                    color = Color(0xFFD6E8F2),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 7.dp),
                )
            }
        }
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = Color(0xFFA8C2D4),
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.8.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun HeartRateCard(
    bpm: Int?,
    zone: Int?,
    modifier: Modifier = Modifier,
) {
    val zoneColor = when (zone) {
        1 -> Color(0xFF38BDF8)
        2 -> CrewGreen
        3 -> CrewAmber
        4 -> CrewOrange
        5 -> CrewRed
        else -> Color(0xFF6B8598)
    }
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0x55102232))
            .border(1.1.dp, Color(0x389BD5EE), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                bpm?.toString() ?: "--",
                color = Color.White,
                fontSize = 46.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            Text(
                "BPM",
                color = Color(0xFFC8DFEC),
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(0.94f),
        ) {
            // Glowing zone pill bar matching regatta-cockpit.jpg (orange pill left, ZONE text center, dark cap right)
            val fillFrac = ((zone ?: 0) / 5f).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Color(0x9925394A)),
            ) {
                if (fillFrac > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fillFrac)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(5.dp))
                            .background(zoneColor),
                    )
                }
            }
            Text(
                text = zone?.let { "ZONE $it" } ?: "NO HR",
                color = if (zone != null) zoneColor else Color(0xFF90AABF),
                fontSize = 14.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp,
                maxLines = 1,
            )
        }
    }
}
