package app.crewrower.progression

import app.crewrower.data.db.WorkoutEntity

enum class RaceMode(val title: String, val subtitle: String, val targetMetersOverride: Float? = null) {
    GhostRace("Ghost Race", "Race family PBs down the full waterway"),
    TimeTrial2K("2K Regatta", "Competitive 2,000m timed race for trophies", 2000f),
    DailySprint("500m Sprint", "Fast all-out 500m dash", 500f),
    ScenicCruise("Scenic Cruise", "Relaxed row with live telemetry & ghosts"),
}

data class BoatStyle(
    val id: String,
    val name: String,
    val description: String,
    val unlockRule: String,
    val hullColorHex: String,
    val trimColorHex: String,
    val deckColorHex: String,
    val bladeColorHex: String,
    val isUnlocked: (PlayerStatsSummary) -> Boolean,
)

data class JerseyStyle(
    val id: String,
    val name: String,
    val unlockRule: String,
    val jerseyColorHex: String,
    val capColorHex: String,
    val isUnlocked: (PlayerStatsSummary) -> Boolean,
)

data class PlayerStatsSummary(
    val totalMeters: Float,
    val totalWorkouts: Int,
    val bestSplitSec: Float?,
    val bestPeakWatts: Float,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val totalCheckIns: Int,
    val completedWaterwayIds: Set<String>,
    val racesWonOrGhostPassed: Int,
    val distinctWaterwaysRowed: Int,
) {
    companion object {
        fun from(workouts: List<WorkoutEntity>, streakDays: Int, longestStreak: Int, totalCheckIns: Int): PlayerStatsSummary {
            val validSplits = workouts.filter { it.distanceMeters >= 500f && it.avgSplitSecPer500 > 60f }
                .map { it.avgSplitSecPer500 }
            return PlayerStatsSummary(
                totalMeters = workouts.sumOf { it.distanceMeters.toDouble() }.toFloat(),
                totalWorkouts = workouts.size,
                bestSplitSec = validSplits.minOrNull(),
                bestPeakWatts = workouts.maxOfOrNull { it.peakWatts } ?: 0f,
                currentStreakDays = streakDays,
                longestStreakDays = longestStreak,
                totalCheckIns = totalCheckIns,
                completedWaterwayIds = workouts.filter { it.finishedCourse }.map { it.waterwayId }.toSet(),
                racesWonOrGhostPassed = workouts.sumOf { it.beatGhostCount },
                distinctWaterwaysRowed = workouts.map { it.waterwayId }.toSet().size,
            )
        }
    }
}

object CosmeticsCatalog {
    val boats: List<BoatStyle> = listOf(
        BoatStyle(
            id = "classic_cedar",
            name = "Classic Regatta",
            description = "Crisp white composite shell with signature cyan accents.",
            unlockRule = "Starter boat",
            hullColorHex = "#F1F5F9",
            trimColorHex = "#22D3EE",
            deckColorHex = "#E2E8F0",
            bladeColorHex = "#06B6D4",
            isUnlocked = { true },
        ),
        BoatStyle(
            id = "carbon_pro",
            name = "Carbon Stealth",
            description = "Matte carbon fiber hull with electric turquoise blades.",
            unlockRule = "Row 5,000m lifetime or 3-day streak",
            hullColorHex = "#1E293B",
            trimColorHex = "#38BDF8",
            deckColorHex = "#334155",
            bladeColorHex = "#22D3EE",
            isUnlocked = { it.totalMeters >= 5_000f || it.longestStreakDays >= 3 },
        ),
        BoatStyle(
            id = "nordic_oak",
            name = "Nordic Longboat",
            description = "Carved timber hull with crimson blades and brass trim.",
            unlockRule = "Finish Norwegian Fjords",
            hullColorHex = "#8C5A34",
            trimColorHex = "#F59E0B",
            deckColorHex = "#A97142",
            bladeColorHex = "#EF4444",
            isUnlocked = { "norwegian-fjords" in it.completedWaterwayIds },
        ),
        BoatStyle(
            id = "royal_gilded",
            name = "Royal Gilded Skiff",
            description = "Ivory hull inlaid with warm gold and amber blades.",
            unlockRule = "Finish River of Kings",
            hullColorHex = "#F8F3E6",
            trimColorHex = "#EAB308",
            deckColorHex = "#EDE0C8",
            bladeColorHex = "#F59E0B",
            isUnlocked = { "river-of-kings" in it.completedWaterwayIds },
        ),
        BoatStyle(
            id = "glacier_hydro",
            name = "Glacier Hydro-Blade",
            description = "Ice-blue hull engineered for sustained distance.",
            unlockRule = "Row 20,000m lifetime",
            hullColorHex = "#BAE6FD",
            trimColorHex = "#0284C7",
            deckColorHex = "#E0F2FE",
            bladeColorHex = "#38BDF8",
            isUnlocked = { it.totalMeters >= 20_000f },
        ),
        BoatStyle(
            id = "inferno_sprint",
            name = "Inferno Sprint",
            description = "Obsidian hull with molten orange sprint stripes.",
            unlockRule = "Sub-2:00 /500m avg split (500m+) or pass 5 ghosts",
            hullColorHex = "#18181B",
            trimColorHex = "#F97316",
            deckColorHex = "#27272A",
            bladeColorHex = "#FB923C",
            isUnlocked = { (it.bestSplitSec != null && it.bestSplitSec <= 120f) || it.racesWonOrGhostPassed >= 5 },
        ),
    )

    val jerseys: List<JerseyStyle> = listOf(
        JerseyStyle("crew_cobalt", "Crew Cobalt", "Starter kit", "#1D78B4", "#0F172A") { true },
        JerseyStyle("fjord_teal", "Fjord Teal", "Complete 1 row", "#0D9488", "#134E4A") { it.totalWorkouts >= 1 },
        JerseyStyle("sunset_amber", "Sunset Gold", "3-day check-in streak", "#D97706", "#78350F") { it.longestStreakDays >= 3 },
        JerseyStyle("crimson_race", "Regatta Crimson", "Pass a family ghost", "#DC2626", "#450A0A") { it.racesWonOrGhostPassed >= 1 },
        JerseyStyle("emerald_pine", "Emerald Pine", "Row 10,000m lifetime", "#059669", "#064E3B") { it.totalMeters >= 10_000f },
        JerseyStyle("aurora_violet", "Aurora Violet", "Row 2+ different waterways", "#7C3AED", "#2E1065") { it.distinctWaterwaysRowed >= 2 },
    )

    fun boatById(id: String): BoatStyle = boats.firstOrNull { it.id == id } ?: boats.first()
    fun jerseyById(id: String): JerseyStyle = jerseys.firstOrNull { it.id == id } ?: jerseys.first()
}
