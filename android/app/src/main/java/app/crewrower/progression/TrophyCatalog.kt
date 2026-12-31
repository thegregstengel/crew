package app.crewrower.progression

enum class TrophyTier(val label: String, val colorHex: String) {
    Bronze("Bronze", "#CD7F32"),
    Silver("Silver", "#CBD5E1"),
    Gold("Gold", "#FACC15"),
    Platinum("Platinum", "#38BDF8"),
}

data class TrophyDefinition(
    val id: String,
    val title: String,
    val description: String,
    val icon: String,
    val tier: TrophyTier,
    val evaluate: (PlayerStatsSummary) -> Boolean,
)

object TrophyCatalog {
    val all: List<TrophyDefinition> = listOf(
        TrophyDefinition("first_catch", "First Catch", "Complete your first Crew session.", "🛶", TrophyTier.Bronze) {
            it.totalWorkouts >= 1
        },
        TrophyDefinition("voyager_5k", "5K Voyager", "Row 5,000 total meters.", "🌊", TrophyTier.Bronze) {
            it.totalMeters >= 5_000f
        },
        TrophyDefinition("mariner_25k", "25K Mariner", "Row 25,000 total meters.", "⚓", TrophyTier.Silver) {
            it.totalMeters >= 25_000f
        },
        TrophyDefinition("legend_100k", "100K Legend", "Row 100,000 total meters.", "👑", TrophyTier.Platinum) {
            it.totalMeters >= 100_000f
        },
        TrophyDefinition("streak_3", "3-Day Spark", "Check in or row 3 days in a row.", "🔥", TrophyTier.Bronze) {
            it.longestStreakDays >= 3
        },
        TrophyDefinition("streak_7", "Iron Week", "Reach a 7-day check-in streak.", "⚡", TrophyTier.Gold) {
            it.longestStreakDays >= 7
        },
        TrophyDefinition("streak_30", "Unstoppable Month", "Check in 30 total days.", "🌟", TrophyTier.Platinum) {
            it.totalCheckIns >= 30
        },
        TrophyDefinition("sub_200", "Sub-2:00 Club", "Average under 2:00 /500m over 500m+.", "⏱️", TrophyTier.Gold) {
            it.bestSplitSec != null && it.bestSplitSec <= 120f
        },
        TrophyDefinition("power_surge", "Power Surge", "Hit 260+ peak watts in a drive.", "💥", TrophyTier.Silver) {
            it.bestPeakWatts >= 260f
        },
        TrophyDefinition("fjord_conqueror", "Fjord Conqueror", "Finish the Norwegian Fjords waterway.", "🏔️", TrophyTier.Silver) {
            "norwegian-fjords" in it.completedWaterwayIds
        },
        TrophyDefinition("kings_voyager", "River of Kings", "Finish the River of Kings waterway.", "🏛️", TrophyTier.Gold) {
            "river-of-kings" in it.completedWaterwayIds
        },
        TrophyDefinition("ghost_buster", "Ghost Buster", "Pass a family ghost boat in a race.", "👻", TrophyTier.Silver) {
            it.racesWonOrGhostPassed >= 1
        },
    )

    fun newlyEarned(stats: PlayerStatsSummary, alreadyEarnedIds: Set<String>): List<TrophyDefinition> =
        all.filter { it.id !in alreadyEarnedIds && it.evaluate(stats) }
}
