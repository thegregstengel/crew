package app.crewrower.ui.hub

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.crewrower.BuildConfig
import app.crewrower.data.FamilyLeaderboardEntry
import app.crewrower.data.db.ProfileEntity
import app.crewrower.progression.ChallengeCadence
import app.crewrower.progression.CosmeticsCatalog
import app.crewrower.progression.RaceMode
import app.crewrower.progression.TrophyCatalog
import app.crewrower.rower.TelemetrySource
import app.crewrower.ui.CrewUiState
import app.crewrower.ui.theme.CrewAmber
import app.crewrower.ui.theme.CrewCyan
import app.crewrower.ui.theme.CrewGlassBorder
import app.crewrower.ui.theme.CrewGreen
import app.crewrower.ui.theme.CrewNavy
import app.crewrower.ui.theme.CrewNavyElevated
import app.crewrower.ui.theme.CrewOrange
import app.crewrower.ui.theme.CrewTextPrimary
import app.crewrower.ui.theme.CrewTextSecondary
import app.crewrower.ui.theme.formatClock
import app.crewrower.ui.theme.formatSplit
import app.crewrower.ui.theme.parseComposeColor
import app.crewrower.update.Release
import app.crewrower.update.UpdateChannel
import app.crewrower.update.UpdateState
import app.crewrower.waterway.WaterwayCategory
import app.crewrower.waterway.WaterwayPack
import app.crewrower.waterway.WaterwaySource

private enum class HubTab(val label: String) {
    Waterways("Waterways"),
    Challenges("Challenges & Trophies"),
    Boathouse("Boathouse"),
    Family("Family"),
    Settings("Settings & Updates"),
}

@Composable
fun CrewHubScreen(
    state: CrewUiState,
    customWaterwaysPath: String,
    pairedBtDevices: List<Pair<String, String>>,
    onSelectProfile: (ProfileEntity) -> Unit,
    onAddProfile: (String, String, String) -> Unit,
    onSetProfileHrMac: (String?) -> Unit,
    onCheckInToday: () -> Unit,
    onSelectWaterway: (WaterwayPack) -> Unit,
    onSelectRaceMode: (RaceMode) -> Unit,
    onStartRowing: () -> Unit,
    onEquipBoat: (String) -> Unit,
    onEquipJersey: (String) -> Unit,
    onPickWaterwayFile: () -> Unit,
    onImportWaterwayUrl: (String) -> Unit,
    onReloadWaterways: () -> Unit,
    onDeleteCustomWaterway: (WaterwayPack) -> Unit,
    onSetAutoDrag: (Boolean) -> Unit,
    onSetForceMock: (Boolean) -> Unit,
    onSetUpdateChannel: (UpdateChannel) -> Unit,
    onCheckForUpdates: () -> Unit,
    onInstallUpdate: (Release) -> Unit,
) {
    var activeTab by remember { mutableStateOf(HubTab.Waterways) }
    var showUrlImportDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(CrewNavyElevated, CrewNavy)))
            .padding(16.dp),
    ) {
        // Top Header Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "CREW",
                    color = CrewCyan,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 2.sp,
                )
                HubTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) CrewCyan else Color(0xFF102538))
                            .clickable { activeTab = tab }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = tab.label,
                            color = if (selected) Color(0xFF041D26) else CrewTextPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            // Active Profile + Streak Chip + Sensor Status
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val sensorBadge = if (state.telemetry.source == TelemetrySource.Serial) "ROWER LIVE" else "SIMULATED"
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (state.telemetry.source == TelemetrySource.Serial) Color(0x3310B981) else Color(0x33F59E0B))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        sensorBadge,
                        color = if (state.telemetry.source == TelemetrySource.Serial) CrewGreen else CrewAmber,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                state.activeProfile?.let { p ->
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF11283D))
                            .border(1.dp, parseComposeColor(p.colorHex), RoundedCornerShape(12.dp))
                            .clickable { activeTab = HubTab.Family }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(p.avatarEmoji, fontSize = 16.sp)
                        Text(p.name, color = CrewTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        val streak = state.checkInSummary?.currentStreakDays ?: 0
                        Text("🔥$streak", color = CrewAmber, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Main Tab Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeTab) {
                HubTab.Waterways -> WaterwaysHubTab(
                    state = state,
                    onCheckInToday = onCheckInToday,
                    onSelectWaterway = onSelectWaterway,
                    onSelectRaceMode = onSelectRaceMode,
                    onStartRowing = onStartRowing,
                    onPickWaterwayFile = onPickWaterwayFile,
                    onOpenUrlImport = { showUrlImportDialog = true },
                    onReloadWaterways = onReloadWaterways,
                )
                HubTab.Challenges -> ChallengesAndTrophiesTab(state = state, onCheckInToday = onCheckInToday)
                HubTab.Boathouse -> BoathouseTab(
                    state = state,
                    onEquipBoat = onEquipBoat,
                    onEquipJersey = onEquipJersey,
                )
                HubTab.Family -> FamilyTab(
                    state = state,
                    pairedBtDevices = pairedBtDevices,
                    onSelectProfile = onSelectProfile,
                    onAddProfile = onAddProfile,
                    onSetProfileHrMac = onSetProfileHrMac,
                )
                HubTab.Settings -> SettingsTab(
                    state = state,
                    customWaterwaysPath = customWaterwaysPath,
                    onSetAutoDrag = onSetAutoDrag,
                    onSetForceMock = onSetForceMock,
                    onDeleteCustomWaterway = onDeleteCustomWaterway,
                    onReloadWaterways = onReloadWaterways,
                    onSetUpdateChannel = onSetUpdateChannel,
                    onCheckForUpdates = onCheckForUpdates,
                    onInstallUpdate = onInstallUpdate,
                )
            }
        }
    }

    if (showUrlImportDialog) {
        var urlText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showUrlImportDialog = false },
            title = { Text("Import Waterway Pack by URL") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Paste a direct HTTPS link to a .waterway or .zip pack (must contain waterway.json).",
                        fontSize = 13.sp,
                        color = CrewTextSecondary,
                    )
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        label = { Text("https://.../my-river.waterway") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUrlImportDialog = false
                        onImportWaterwayUrl(urlText)
                    },
                    enabled = urlText.trim().startsWith("https://"),
                ) {
                    Text("Import")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUrlImportDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun WaterwaysHubTab(
    state: CrewUiState,
    onCheckInToday: () -> Unit,
    onSelectWaterway: (WaterwayPack) -> Unit,
    onSelectRaceMode: (RaceMode) -> Unit,
    onStartRowing: () -> Unit,
    onPickWaterwayFile: () -> Unit,
    onOpenUrlImport: () -> Unit,
    onReloadWaterways: () -> Unit,
) {
    var categoryFilter by remember { mutableStateOf<WaterwayCategory?>(null) }
    val filtered = state.waterways.filter { categoryFilter == null || it.category == categoryFilter }

    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        // Left 62%: Daily Check-In Strip + Waterway Pack Catalog
        Column(modifier = Modifier.weight(0.62f).fillMaxHeight()) {
            // Daily Check-in Streak Card
            state.checkInSummary?.let { ci ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF10283E))
                        .border(1.dp, CrewGlassBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            "🔥 ${ci.currentStreakDays}-Day Streak  ·  Best: ${ci.longestStreakDays} days",
                            color = CrewTextPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                            ci.last7DaysActive.forEachIndexed { i, active ->
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(if (active) CrewAmber else Color(0xFF1E3A54)),
                                )
                            }
                            Text("Last 7 days", color = CrewTextSecondary, fontSize = 11.sp)
                        }
                    }
                    if (!ci.checkedInToday) {
                        Button(
                            onClick = onCheckInToday,
                            colors = ButtonDefaults.buttonColors(containerColor = CrewAmber),
                        ) {
                            Text("Daily Check-In", color = Color(0xFF291700), fontWeight = FontWeight.Bold)
                        }
                    } else {
                        Text("✓ Checked in today", color = CrewGreen, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // Category Filters + Custom Pack Import Buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = categoryFilter == null, onClick = { categoryFilter = null }, label = { Text("All") })
                    WaterwayCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = categoryFilter == cat,
                            onClick = { categoryFilter = cat },
                            label = { Text(cat.label) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = onPickWaterwayFile) { Text("+ Import File", fontSize = 12.sp) }
                    OutlinedButton(onClick = onOpenUrlImport) { Text("+ URL", fontSize = 12.sp) }
                    TextButton(onClick = onReloadWaterways) { Text("Reload", fontSize = 12.sp) }
                }
            }

            state.importStatus?.let { msg ->
                Text(msg, color = CrewCyan, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp))
            }

            Spacer(Modifier.height(8.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(filtered, key = { it.id }) { pack ->
                    val selected = pack.id == state.selectedWaterway?.id
                    val skyZenith = Color(pack.sky.zenith.r, pack.sky.zenith.g, pack.sky.zenith.b)
                    val waterCol = Color(pack.water.shallow.r, pack.water.shallow.g, pack.water.shallow.b)
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF0E2133))
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) CrewCyan else CrewGlassBorder,
                                shape = RoundedCornerShape(16.dp),
                            )
                            .clickable { onSelectWaterway(pack) },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(78.dp)
                                .background(Brush.horizontalGradient(listOf(skyZenith, waterCol)))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Column(modifier = Modifier.align(Alignment.BottomStart)) {
                                Text(pack.name, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp)
                                Text(
                                    "${pack.lengthMeters.toInt()}m · ${pack.category.label} · ${pack.author}",
                                    color = Color(0xE6FFFFFF),
                                    fontSize = 11.sp,
                                )
                            }
                            if (pack.source == WaterwaySource.Custom) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xAA081420))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text("CUSTOM", color = CrewAmber, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                pack.description.ifEmpty { pack.subtitle },
                                color = CrewTextSecondary,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                maxLines = 3,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Right 38%: Selected Course Details, Race Mode, Family Leaderboard, ROW NOW!
        Column(
            modifier = Modifier
                .weight(0.38f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0C1E2F))
                .border(1.dp, CrewGlassBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
        ) {
            val pack = state.selectedWaterway
            Text(
                pack?.name ?: "Select a Waterway",
                color = CrewTextPrimary,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
            )
            Text(
                pack?.subtitle.orEmpty(),
                color = CrewTextSecondary,
                fontSize = 12.sp,
            )

            Spacer(Modifier.height(12.dp))
            Text("RACE MODE", color = CrewTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(RaceMode.entries) { mode ->
                    val sel = mode == state.selectedRaceMode
                    FilterChip(
                        selected = sel,
                        onClick = { onSelectRaceMode(mode) },
                        label = { Text(mode.title, fontSize = 12.sp) },
                    )
                }
            }
            Text(state.selectedRaceMode.subtitle, color = CrewTextSecondary, fontSize = 11.sp)

            Spacer(Modifier.height(14.dp))
            Text("FAMILY LEADERBOARD", color = CrewTextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(state.leaderboard.indices.toList()) { idx ->
                    LeaderboardRow(
                        rank = idx + 1,
                        entry = state.leaderboard[idx],
                        isActive = state.leaderboard[idx].profile.id == state.activeProfile?.id,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onStartRowing,
                enabled = pack != null,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CrewCyan),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(
                    "LAUNCH REGATTA",
                    color = Color(0xFF041D26),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 1.sp,
                )
            }
        }
    }
}

@Composable
private fun LeaderboardRow(rank: Int, entry: FamilyLeaderboardEntry, isActive: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (isActive) Color(0x3322D3EE) else Color(0xFF10263A))
            .border(1.dp, if (isActive) CrewCyan else Color.Transparent, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (rank == 1 && entry.bestWorkout != null) "👑" else "#$rank",
                color = if (rank == 1) CrewAmber else CrewTextSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
            )
            Text(entry.profile.avatarEmoji, fontSize = 16.sp)
            Column {
                Text(entry.profile.name, color = CrewTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text(
                    entry.bestWorkout?.let { "Best split ${formatSplit(it.avgSplitSecPer500)}" } ?: "No runs yet",
                    color = CrewTextSecondary,
                    fontSize = 11.sp,
                )
            }
        }
        val scoreText = entry.bestWorkout?.let {
            if (it.finishedCourse) formatClock(it.elapsedSec) else "${it.distanceMeters.toInt()}m"
        } ?: "--"
        Text(scoreText, color = CrewCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun ChallengesAndTrophiesTab(
    state: CrewUiState,
    onCheckInToday: () -> Unit,
) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        // Left: Daily / Weekly / Monthly Challenges
        LazyColumn(
            modifier = Modifier.weight(0.54f).fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ChallengeCadence.entries.forEach { cadence ->
                item {
                    Text(
                        "${cadence.label.uppercase()} CHALLENGES",
                        color = CrewCyan,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                val list = state.challenges.filter { it.cadence == cadence }
                items(list, key = { it.id }) { ch ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0E2133))
                            .border(
                                1.dp,
                                if (ch.completed) CrewGreen else CrewGlassBorder,
                                RoundedCornerShape(12.dp),
                            )
                            .padding(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = if (ch.isHousehold) "🏠 ${ch.title}" else ch.title,
                                color = CrewTextPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                            )
                            Text(
                                text = if (ch.completed) "✓ DONE" else "${ch.current.toInt()} / ${ch.target.toInt()} ${ch.unit}",
                                color = if (ch.completed) CrewGreen else CrewAmber,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                            )
                        }
                        Text(ch.subtitle, color = CrewTextSecondary, fontSize = 12.sp)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { ch.fraction },
                            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
                            color = if (ch.completed) CrewGreen else CrewCyan,
                            trackColor = Color(0xFF1A334A),
                        )
                    }
                }
            }
        }

        // Right: Trophy Case
        Column(
            modifier = Modifier
                .weight(0.46f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0C1E2F))
                .border(1.dp, CrewGlassBorder, RoundedCornerShape(16.dp))
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "TROPHY CABINET (${state.earnedTrophyIds.size}/${TrophyCatalog.all.size})",
                    color = CrewAmber,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                )
                if (state.checkInSummary?.checkedInToday == false) {
                    TextButton(onClick = onCheckInToday) { Text("Claim Check-In") }
                }
            }
            Spacer(Modifier.height(8.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(TrophyCatalog.all, key = { it.id }) { trophy ->
                    val earned = trophy.id in state.earnedTrophyIds
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (earned) Color(0xFF132E47) else Color(0xFF0A1724))
                            .border(
                                1.dp,
                                if (earned) parseComposeColor(trophy.tier.colorHex) else Color(0x22FFFFFF),
                                RoundedCornerShape(12.dp),
                            )
                            .padding(10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(if (earned) trophy.icon else "🔒", fontSize = 18.sp)
                            Text(
                                trophy.title,
                                color = if (earned) CrewTextPrimary else CrewTextSecondary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(trophy.description, color = CrewTextSecondary, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun BoathouseTab(
    state: CrewUiState,
    onEquipBoat: (String) -> Unit,
    onEquipJersey: (String) -> Unit,
) {
    val stats = state.statsSummary
    val profile = state.activeProfile
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        // Custom Unlockable Boats
        Column(modifier = Modifier.weight(0.58f).fillMaxHeight()) {
            Text("CUSTOM BOATS", color = CrewCyan, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(CosmeticsCatalog.boats, key = { it.id }) { boat ->
                    val unlocked = stats?.let { boat.isUnlocked(it) } ?: (boat.id == "classic_cedar")
                    val equipped = profile?.equippedBoatId == boat.id
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF0E2133))
                            .border(
                                if (equipped) 2.dp else 1.dp,
                                if (equipped) CrewCyan else CrewGlassBorder,
                                RoundedCornerShape(14.dp),
                            )
                            .clickable(enabled = unlocked) { onEquipBoat(boat.id) }
                            .padding(12.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            // Stylized top-down preview of the racing shell & sculling oars
                            val hullCol = parseComposeColor(boat.hullColorHex)
                            val trimCol = parseComposeColor(boat.trimColorHex)
                            val bladeCol = parseComposeColor(boat.bladeColorHex)
                            Canvas(
                                modifier = Modifier
                                    .width(96.dp)
                                    .height(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0A2438)),
                            ) {
                                val cy = size.height * 0.5f
                                // Swept sculling oars + colored spoon blades
                                drawLine(Color(0xFF1E293B), Offset(size.width * 0.44f, cy), Offset(size.width * 0.28f, 4f), 2.5f)
                                drawLine(Color(0xFF1E293B), Offset(size.width * 0.44f, cy), Offset(size.width * 0.28f, size.height - 4f), 2.5f)
                                drawLine(bladeCol, Offset(size.width * 0.28f, 4f), Offset(size.width * 0.17f, 4f), 5f, cap = StrokeCap.Round)
                                drawLine(bladeCol, Offset(size.width * 0.28f, size.height - 4f), Offset(size.width * 0.17f, size.height - 4f), 5f, cap = StrokeCap.Round)
                                // Sleek teardrop racing shell silhouette
                                val hull = Path().apply {
                                    moveTo(size.width * 0.94f, cy)
                                    lineTo(size.width * 0.58f, cy - 6.5f)
                                    lineTo(size.width * 0.12f, cy - 3.5f)
                                    lineTo(size.width * 0.12f, cy + 3.5f)
                                    lineTo(size.width * 0.58f, cy + 6.5f)
                                    close()
                                }
                                drawPath(hull, color = hullCol)
                                drawLine(trimCol, Offset(size.width * 0.56f, cy), Offset(size.width * 0.88f, cy), 2.5f, cap = StrokeCap.Round)
                            }
                            Spacer(Modifier.weight(1f))
                            Text(
                                when {
                                    equipped -> "EQUIPPED"
                                    unlocked -> "SELECT"
                                    else -> "LOCKED"
                                },
                                color = if (equipped) CrewCyan else if (unlocked) CrewGreen else CrewAmber,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(boat.name, color = CrewTextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(boat.description, color = CrewTextSecondary, fontSize = 11.sp)
                        if (!unlocked) {
                            Text("Unlock: ${boat.unlockRule}", color = CrewAmber, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
            }
        }

        // Custom Unlockable Jerseys
        Column(modifier = Modifier.weight(0.42f).fillMaxHeight()) {
            Text("ROWER JERSEYS", color = CrewCyan, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(CosmeticsCatalog.jerseys, key = { it.id }) { jersey ->
                    val unlocked = stats?.let { jersey.isUnlocked(it) } ?: (jersey.id == "crew_cobalt")
                    val equipped = profile?.equippedJerseyId == jersey.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF0E2133))
                            .border(if (equipped) 2.dp else 1.dp, if (equipped) CrewCyan else CrewGlassBorder, RoundedCornerShape(12.dp))
                            .clickable(enabled = unlocked) { onEquipJersey(jersey.id) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val jCol = parseComposeColor(jersey.jerseyColorHex)
                            val cCol = parseComposeColor(jersey.capColorHex)
                            Canvas(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF0A2438)),
                            ) {
                                // Cap preview on top + singlet silhouette with chevron
                                drawCircle(cCol, radius = size.width * 0.16f, center = Offset(size.width * 0.5f, size.height * 0.24f))
                                val vest = Path().apply {
                                    moveTo(size.width * 0.26f, size.height * 0.40f)
                                    lineTo(size.width * 0.74f, size.height * 0.40f)
                                    lineTo(size.width * 0.68f, size.height * 0.90f)
                                    lineTo(size.width * 0.32f, size.height * 0.90f)
                                    close()
                                }
                                drawPath(vest, color = jCol)
                                drawLine(Color(0xE6FFFFFF), Offset(size.width * 0.34f, size.height * 0.56f), Offset(size.width * 0.66f, size.height * 0.56f), 2.5f)
                            }
                            Column {
                                Text(jersey.name, color = CrewTextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    if (unlocked) "Unlocked" else "Unlock: ${jersey.unlockRule}",
                                    color = if (unlocked) CrewTextSecondary else CrewAmber,
                                    fontSize = 11.sp,
                                )
                            }
                        }
                        Text(
                            if (equipped) "✓ EQUIPPED" else if (unlocked) "WEAR" else "🔒",
                            color = if (equipped) CrewCyan else CrewTextSecondary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FamilyTab(
    state: CrewUiState,
    pairedBtDevices: List<Pair<String, String>>,
    onSelectProfile: (ProfileEntity) -> Unit,
    onAddProfile: (String, String, String) -> Unit,
    onSetProfileHrMac: (String?) -> Unit,
) {
    var newName by remember { mutableStateOf("") }
    var selectedColor by remember { mutableStateOf("#22D3EE") }
    var selectedEmoji by remember { mutableStateOf("🚣") }
    val palette = listOf("#22D3EE", "#F59E0B", "#EF4444", "#A855F7", "#10B981", "#3B82F6")
    val emojis = listOf("🚣", "⚡", "🔥", "🌟", "🦊", "🐻", "🦅", "🌊")

    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(modifier = Modifier.weight(0.55f).fillMaxHeight()) {
            Text("WHO IS ROWING?", color = CrewCyan, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            Spacer(Modifier.height(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(state.profiles, key = { it.id }) { profile ->
                    val active = profile.id == state.activeProfile?.id
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (active) Color(0x3322D3EE) else Color(0xFF0E2133))
                            .border(
                                if (active) 2.dp else 1.dp,
                                if (active) parseComposeColor(profile.colorHex) else CrewGlassBorder,
                                RoundedCornerShape(14.dp),
                            )
                            .clickable { onSelectProfile(profile) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(parseComposeColor(profile.colorHex).copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(profile.avatarEmoji, fontSize = 22.sp)
                        }
                        Column {
                            Text(profile.name, color = CrewTextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(
                                if (active) "Active rower" else "Tap to switch",
                                color = if (active) CrewCyan else CrewTextSecondary,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(0.45f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0C1E2F))
                .border(1.dp, CrewGlassBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("ADD FAMILY MEMBER", color = CrewCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text("Name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                palette.forEach { hex ->
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(parseComposeColor(hex))
                            .border(if (selectedColor == hex) 2.5.dp else 0.dp, Color.White, CircleShape)
                            .clickable { selectedColor = hex },
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                emojis.forEach { em ->
                    Text(
                        em,
                        fontSize = 20.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selectedEmoji == em) Color(0x4422D3EE) else Color.Transparent)
                            .clickable { selectedEmoji = em }
                            .padding(4.dp),
                    )
                }
            }
            Button(
                onClick = {
                    onAddProfile(newName, selectedColor, selectedEmoji)
                    newName = ""
                },
                enabled = newName.isNotBlank(),
            ) {
                Text("Add Rower")
            }

            Spacer(Modifier.height(8.dp))
            Text("BLUETOOTH HEART RATE STRAP", color = CrewCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(
                state.hrConnectedMac?.let { "Connected: $it" }
                    ?: state.activeProfile?.hrMac?.let { "Paired: $it (waiting)" }
                    ?: "No strap assigned to ${state.activeProfile?.name ?: "profile"}",
                color = CrewTextSecondary,
                fontSize = 12.sp,
            )
            if (pairedBtDevices.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(pairedBtDevices) { (label, mac) ->
                        FilterChip(
                            selected = state.activeProfile?.hrMac.equals(mac, ignoreCase = true),
                            onClick = { onSetProfileHrMac(mac) },
                            label = { Text(label, fontSize = 11.sp) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTab(
    state: CrewUiState,
    customWaterwaysPath: String,
    onSetAutoDrag: (Boolean) -> Unit,
    onSetForceMock: (Boolean) -> Unit,
    onDeleteCustomWaterway: (WaterwayPack) -> Unit,
    onReloadWaterways: () -> Unit,
    onSetUpdateChannel: (UpdateChannel) -> Unit,
    onCheckForUpdates: () -> Unit,
    onInstallUpdate: (Release) -> Unit,
) {
    Row(modifier = Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        // Left: Sensor & Custom Waterway Pack Management
        Column(
            modifier = Modifier
                .weight(0.5f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0C1E2F))
                .border(1.dp, CrewGlassBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("ROWER & GAMEPLAY", color = CrewCyan, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Dynamic River Drag", color = CrewTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Modulate resistance in rapids & headwinds", color = CrewTextSecondary, fontSize = 12.sp)
                }
                Switch(checked = state.autoDragEnabled, onCheckedChange = onSetAutoDrag)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Simulated Rower Mode", color = CrewTextPrimary, fontWeight = FontWeight.SemiBold)
                    Text("Use built-in simulator for testing off-rower", color = CrewTextSecondary, fontSize = 12.sp)
                }
                Switch(checked = state.forceMockRower, onCheckedChange = onSetForceMock)
            }

            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("CUSTOM WATERWAYS", color = CrewCyan, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                TextButton(onClick = onReloadWaterways) { Text("Reload Folder") }
            }
            Text("Drop unzipped packs into: $customWaterwaysPath", color = CrewTextSecondary, fontSize = 11.sp)
            val customPacks = state.waterways.filter { it.source == WaterwaySource.Custom }
            if (customPacks.isEmpty()) {
                Text("No custom packs installed yet. Use Waterways > Import File or URL.", color = CrewTextSecondary, fontSize = 12.sp)
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(customPacks, key = { it.id }) { p ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF102538))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(p.name, color = CrewTextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text("${p.id} · v${p.version} by ${p.author}", color = CrewTextSecondary, fontSize = 11.sp)
                            }
                            TextButton(onClick = { onDeleteCustomWaterway(p) }) {
                                Text("Remove", color = CrewOrange)
                            }
                        }
                    }
                }
            }
        }

        // Right: In-App Self-Updater (GitHub Releases + SHA-256)
        Column(
            modifier = Modifier
                .weight(0.5f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF0C1E2F))
                .border(1.dp, CrewGlassBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("IN-APP UPDATES", color = CrewCyan, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            Text("Installed version: ${BuildConfig.VERSION_NAME}", color = CrewTextPrimary, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                UpdateChannel.entries.forEach { ch ->
                    FilterChip(
                        selected = state.updateChannel == ch,
                        onClick = { onSetUpdateChannel(ch) },
                        label = { Text(ch.name) },
                    )
                }
            }
            Button(onClick = onCheckForUpdates) { Text("Check GitHub Releases") }

            when (val u = state.updateState) {
                UpdateState.Idle -> Text("Updates verify SHA-256 checksums before installing.", color = CrewTextSecondary, fontSize = 12.sp)
                UpdateState.Checking -> Text("Checking GitHub Releases...", color = CrewCyan)
                UpdateState.UpToDate -> Text("✓ Crew is up to date.", color = CrewGreen, fontWeight = FontWeight.Bold)
                is UpdateState.Available -> {
                    Text("Version ${u.release.version} is available!", color = CrewAmber, fontWeight = FontWeight.Bold)
                    if (u.release.notes.isNotBlank()) {
                        Text(u.release.notes, color = CrewTextSecondary, fontSize = 12.sp)
                    }
                    Button(
                        onClick = { onInstallUpdate(u.release) },
                        colors = ButtonDefaults.buttonColors(containerColor = CrewCyan),
                    ) {
                        Text("Download & Install", color = Color(0xFF041D26), fontWeight = FontWeight.Bold)
                    }
                }
                is UpdateState.Downloading -> {
                    Text("Downloading ${u.release.version}... ${(u.progress * 100).toInt()}%", color = CrewCyan)
                    LinearProgressIndicator(progress = { u.progress }, modifier = Modifier.fillMaxWidth())
                }
                is UpdateState.Installing -> Text("Launching Android installer for ${u.release.version}...", color = CrewCyan)
                is UpdateState.Failed -> Text("Update error: ${u.message}", color = CrewOrange, fontSize = 13.sp)
            }
        }
    }
}
