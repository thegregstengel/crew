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
import app.crewrower.render.GhostRenderState
import app.crewrower.render.ProjectedGhostTag
import app.crewrower.render.RiverSceneState
import app.crewrower.render.RiverSurfaceView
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
        // 1. Full-bleed OpenGL ES 3.0 3D scene
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                RiverSurfaceView(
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

        // 3. Top-center Broadcast Banner
        BroadcastBanner(
            waterwayName = pack.name.uppercase(),
            landmarkLine = state.upcomingLandmarkLabel,
            rankInfo = state.rankInfo,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 14.dp),
        )

        // 4. Top-left Demo Effort Controls (only shown when using Mock rower)
        if (state.telemetry.source == TelemetrySource.Mock) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(14.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(CrewGlassBg)
                    .border(1.dp, CrewGlassBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("DEMO", color = CrewAmber, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                TextButton(onClick = { onSetMockEffort(20f, 135f) }) { Text("Easy", fontSize = 11.sp) }
                TextButton(onClick = { onSetMockEffort(25f, 210f) }) { Text("Cruise", fontSize = 11.sp) }
                TextButton(onClick = { onSetMockEffort(31f, 300f) }) { Text("Sprint", fontSize = 11.sp) }
            }
        }

        // 5. Top-right Quick Controls (Sound, Drag/Settings, Pause, Finish)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GlassIconButton(onClick = onToggleSound) {
                Icon(
                    if (state.soundEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeOff,
                    contentDescription = if (state.soundEnabled) "Mute Audio" else "Enable Audio",
                    tint = if (state.soundEnabled) CrewCyan else CrewTextSecondary,
                )
            }
            GlassIconButton(onClick = { showDragDialog = true }) {
                Icon(Icons.Default.Settings, contentDescription = "Drag & Settings", tint = CrewTextPrimary)
            }
            GlassIconButton(onClick = onTogglePause) {
                val running = state.telemetry.sessionPhase == SessionPhase.Running
                Icon(
                    if (running) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (running) "Pause" else "Resume",
                    tint = CrewTextPrimary,
                )
            }
            GlassIconButton(onClick = onFinishRow) {
                Icon(Icons.Default.Stop, contentDescription = "Finish Row", tint = CrewOrange)
            }
        }

        // 6. Left Telemetry Rail (Power Curve + Catch-to-Finish Stroke Gauge + Drag)
        LeftTelemetryRail(
            telemetry = state.telemetry,
            onTapDrag = { showDragDialog = true },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 16.dp, bottom = 52.dp),
        )

        // 7. Right Compact Vertical Race Map (quantized to whole meters to avoid redundant redraws)
        RaceMapRail(
            pack = pack,
            spline = spline,
            playerMeters = state.telemetry.distanceMeters.toInt().toFloat(),
            ghosts = state.liveGhostPositions,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp, bottom = 52.dp),
        )

        // 8. Unified Centered Frosted-Glass 5-Metric Telemetry Dock (matches Regatta Cockpit concept)
        BottomTelemetryDock(
            telemetry = state.telemetry,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(0.72f)
                .padding(bottom = 14.dp),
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

@Composable
private fun GlassIconButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(CrewGlassBg)
            .border(1.dp, CrewGlassBorder, RoundedCornerShape(12.dp)),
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
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xCC0D1E2E))
                .border(1.dp, Color(0x557CE8FF), RoundedCornerShape(16.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .width(410.dp)
                    .height(4.dp)
                    .background(Brush.horizontalGradient(listOf(Color(0x4422D3EE), CrewCyan, Color(0x4422D3EE)))),
            )
            Column(
                modifier = Modifier.padding(horizontal = 32.dp, vertical = 11.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "CREW · $waterwayName",
                    color = CrewTextPrimary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.2.sp,
                )
                if (landmarkLine.isNotEmpty()) {
                    Text(
                        text = landmarkLine,
                        color = Color(0xFFD0E3EE),
                        fontSize = 13.sp,
                    )
                }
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
                    .offset(y = (-6).dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(CrewCyan)
                    .padding(horizontal = 14.dp, vertical = 4.dp),
            ) {
                Text(
                    text = "RANK #${rankInfo.rank} / ${rankInfo.totalRacers}$gapText",
                    color = Color(0xFF041D26),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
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
        modifier = modifier.width(168.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Power Curve Sparkline
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CrewGlassBg)
                .border(1.dp, CrewGlassBorder, RoundedCornerShape(14.dp))
                .padding(10.dp),
        ) {
            Text("POWER CURVE", color = CrewTextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(66.dp),
            ) {
                val samples = telemetry.powerCurveSamples
                drawLine(Color(0x28FFFFFF), Offset(0f, size.height * 0.5f), Offset(size.width, size.height * 0.5f), 1f)
                drawLine(Color(0x38FFFFFF), Offset(0f, size.height * 0.94f), Offset(size.width, size.height * 0.94f), 1f)
                if (samples.size >= 2) {
                    val maxW = (samples.maxOrNull() ?: 250f).coerceAtLeast(150f)
                    val linePath = Path()
                    val fillPath = Path()
                    samples.forEachIndexed { idx, w ->
                        val x = idx.toFloat() / samples.lastIndex * size.width
                        val y = size.height - (w / maxW).coerceIn(0f, 1f) * (size.height * 0.84f) - 4f
                        if (idx == 0) {
                            linePath.moveTo(x, y)
                            fillPath.moveTo(x, size.height * 0.94f)
                            fillPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    fillPath.lineTo(size.width, size.height * 0.94f)
                    fillPath.close()
                    drawPath(
                        fillPath,
                        brush = Brush.verticalGradient(listOf(Color(0x6622D3EE), Color(0x0522D3EE))),
                    )
                    drawPath(linePath, color = Color(0xFF4BF0FF), style = Stroke(width = 4f, cap = StrokeCap.Round))
                }
            }
        }

        // Catch -> Finish Handle Position Gauge
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(CrewGlassBg)
                .border(1.dp, CrewGlassBorder, RoundedCornerShape(14.dp))
                .padding(10.dp),
        ) {
            Text("STROKE", color = CrewTextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.height(110.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(20.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xAA0C1E2E))
                        .border(1.dp, Color(0x5594B8CE), RoundedCornerShape(10.dp)),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    val frac = telemetry.handlePositionNorm.coerceIn(0.06f, 1f)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(frac)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFFF2FAFF), CrewCyan))),
                    )
                }
                Column(
                    modifier = Modifier.fillMaxHeight(),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.width(8.dp).height(1.dp).background(Color(0x88FFFFFF)))
                        Text("Finish", color = CrewTextPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                    telemetry.driveRecoveryRatio?.let { ratio ->
                        Text("1:${"%.1f".format(ratio)}", color = CrewCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.width(8.dp).height(1.dp).background(Color(0x66FFFFFF)))
                        Text("Catch", color = CrewTextSecondary, fontSize = 11.sp)
                    }
                }
            }
        }

        // Drag / Current Condition Pill
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(CrewGlassBg)
                .border(
                    1.dp,
                    if (telemetry.autoDragDelta > 0) CrewOrange else CrewGlassBorder,
                    RoundedCornerShape(12.dp),
                )
                .clickable(onClick = onTapDrag)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) {
            Text(
                text = "DRAG ${telemetry.resistance} · ${telemetry.currentCondition}",
                color = if (telemetry.autoDragDelta > 0) CrewAmber else CrewTextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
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
    // Compress lateral swing into a graceful centered S-curve [0.34..0.60] leaving clean label lanes
    fun mapX(nx: Float): Float = 0.47f + (nx - 0.5f) * 0.36f

    Column(
        modifier = modifier
            .width(168.dp)
            .height(374.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xCC0D1E2E))
            .border(1.1.dp, Color(0x5576D8EE), RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "RACE MAP",
            color = Color(0xFFD5E6F0),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            modifier = Modifier.align(Alignment.Start),
        )
        Spacer(Modifier.height(6.dp))
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val padY = 18f
                val usableH = size.height - padY * 2f

                fun toPx(nx: Float, ny: Float): Offset =
                    Offset(mapX(nx) * size.width, size.height - padY - ny * usableH)

                // Subtle canyon bank topographic contours flanking the river (concept-art backdrop)
                for (offset in listOf(-28f, -16f, 16f, 28f)) {
                    val contour = Path()
                    poly.forEachIndexed { idx, (nx, ny) ->
                        val pt = toPx(nx, ny)
                        val cx = (pt.x + offset).coerceIn(2f, size.width - 2f)
                        if (idx == 0) contour.moveTo(cx, pt.y) else contour.lineTo(cx, pt.y)
                    }
                    drawPath(contour, color = Color(0x149CCCE4), style = Stroke(width = 1.5f))
                }

                // Base river channel with soft translucent outer glow
                val path = Path()
                poly.forEachIndexed { idx, (nx, ny) ->
                    val pt = toPx(nx, ny)
                    if (idx == 0) path.moveTo(pt.x, pt.y) else path.lineTo(pt.x, pt.y)
                }
                drawPath(path, color = Color(0x2838BDF8), style = Stroke(width = 18f, cap = StrokeCap.Round))
                drawPath(path, color = Color(0xFF477D9E), style = Stroke(width = 8.5f, cap = StrokeCap.Round))
                drawPath(path, color = Color(0xFF7FD9F5), style = Stroke(width = 3.2f, cap = StrokeCap.Round))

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
                    drawPath(zPath, color = Color(0x44FF8A2B), style = Stroke(width = 18f, cap = StrokeCap.Round))
                    drawPath(zPath, color = CrewOrange, style = Stroke(width = 7.5f, cap = StrokeCap.Round))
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
                    drawPath(progPath, color = Color(0x4422D3EE), style = Stroke(width = 14f, cap = StrokeCap.Round))
                    drawPath(progPath, color = CrewCyan, style = Stroke(width = 5f, cap = StrokeCap.Round))
                }

                // Family ghost markers (glowing halo + crisp dot)
                for (g in ghosts) {
                    val (gx, gy) = spline.normalizedPointAt(g.distanceMeters)
                    val pt = toPx(gx, gy)
                    val gCol = parseComposeColor(g.colorHex)
                    drawCircle(color = gCol.copy(alpha = 0.28f), radius = 11f, center = pt)
                    drawCircle(color = gCol, radius = 6f, center = pt)
                    drawCircle(color = Color.White.copy(alpha = 0.85f), radius = 2.5f, center = pt)
                }

                // Glowing cyan player navigation arrow
                val (px, py) = spline.normalizedPointAt(playerMeters)
                val p = toPx(px, py)
                drawCircle(color = Color(0x4422D3EE), radius = 15f, center = p)
                val chevron = Path().apply {
                    moveTo(p.x, p.y - 13f)
                    lineTo(p.x + 9.5f, p.y + 9.5f)
                    lineTo(p.x, p.y + 3.5f)
                    lineTo(p.x - 9.5f, p.y + 9.5f)
                    close()
                }
                drawPath(chevron, color = CrewCyan)
                drawPath(chevron, color = Color(0xCCFFFFFF), style = Stroke(width = 1.6f))
            }

            // Crisp non-overlapping inline labels (RAPIDS on left, You & Ghosts cleanly on right!)
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val wPx = constraints.maxWidth.toFloat()
                val hPx = constraints.maxHeight.toFloat()
                val padY = 18f
                val usableH = (hPx - padY * 2f).coerceAtLeast(1f)

                val (px, py) = spline.normalizedPointAt(playerMeters)
                Text(
                    text = "You",
                    color = Color(0xFF4BF0FF),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.offset {
                        IntOffset(
                            x = (mapX(px) * wPx + 15f).coerceIn(8f, (wPx - 40f).coerceAtLeast(8f)).roundToInt(),
                            y = (hPx - padY - py * usableH - 10f).coerceIn(0f, (hPx - 18f).coerceAtLeast(0f)).roundToInt(),
                        )
                    },
                )

                pack.zones.firstOrNull { it.type == ZoneType.Rapids }?.let { rz ->
                    val (rx, ry) = spline.normalizedPointAt((rz.startM + rz.endM) * 0.5f)
                    Text(
                        text = "RAPIDS",
                        color = Color(0xFFFFA54C),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.5.sp,
                        modifier = Modifier.offset {
                            IntOffset(
                                x = 2,
                                y = (hPx - padY - ry * usableH - 8f).coerceIn(0f, (hPx - 16f).coerceAtLeast(0f)).roundToInt(),
                            )
                        },
                    )
                }

                ghosts.take(3).forEach { g ->
                    val (gx, gy) = spline.normalizedPointAt(g.distanceMeters)
                    Text(
                        text = g.name,
                        color = Color(0xFFEAF6FC),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.offset {
                            IntOffset(
                                x = (mapX(gx) * wPx + 13f).coerceIn(8f, (wPx - 54f).coerceAtLeast(8f)).roundToInt(),
                                y = (hPx - padY - gy * usableH - 9f).coerceIn(0f, (hPx - 16f).coerceAtLeast(0f)).roundToInt(),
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
            .height(82.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xD20D1F30))
            .border(1.2.dp, Color(0x6658D8F0), RoundedCornerShape(18.dp))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MetricCell(
            value = formatSplit(telemetry.splitSecPer500),
            label = "/500m",
            modifier = Modifier.weight(1f),
        )
        DockDivider()
        MetricCell(
            value = "${telemetry.watts?.toInt() ?: 0} W",
            label = "WATTS",
            modifier = Modifier.weight(1f),
        )
        DockDivider()
        MetricCell(
            value = "${telemetry.spm?.toInt() ?: 0}",
            label = "SPM",
            emphasized = true,
            modifier = Modifier.weight(0.9f),
        )
        DockDivider()
        MetricCell(
            value = "%,d m".format(telemetry.distanceMeters.toInt()),
            label = formatClock(telemetry.elapsedSec),
            modifier = Modifier.weight(1.1f),
        )
        DockDivider()
        HeartRateCell(
            bpm = telemetry.heartRateBpm,
            zone = telemetry.hrZone,
            modifier = Modifier.weight(1.15f),
        )
    }
}

@Composable
private fun DockDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .fillMaxHeight(0.68f)
            .background(Color(0x33A8D8EE)),
    )
}

@Composable
private fun MetricCell(
    value: String,
    label: String,
    emphasized: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            value,
            color = CrewTextPrimary,
            fontSize = if (emphasized) 30.sp else 26.sp,
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
        )
        Text(
            label,
            color = CrewTextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun HeartRateCell(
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
        else -> CrewTextSecondary
    }
    Column(
        modifier = modifier.padding(horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(bpm?.toString() ?: "--", color = CrewTextPrimary, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Text("BPM", color = CrewTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 3.dp))
        }
        Spacer(Modifier.height(3.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(0.90f),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Color(0xFF1E293B)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(((zone ?: 0) / 5f).coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(zoneColor),
                )
            }
            Text(
                text = zone?.let { "ZONE $it" } ?: "--",
                color = zoneColor,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
            )
        }
    }
}
