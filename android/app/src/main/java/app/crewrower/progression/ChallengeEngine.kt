package app.crewrower.progression

import app.crewrower.data.db.CheckInEntity
import app.crewrower.data.db.WorkoutEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale

enum class ChallengeCadence(val label: String) {
    Daily("Daily"),
    Weekly("Weekly"),
    Monthly("Monthly"),
}

data class ChallengeProgress(
    val id: String,
    val title: String,
    val subtitle: String,
    val cadence: ChallengeCadence,
    val current: Float,
    val target: Float,
    val unit: String,
    val isHousehold: Boolean = false,
) {
    val fraction: Float get() = (current / target.coerceAtLeast(1f)).coerceIn(0f, 1f)
    val completed: Boolean get() = current >= target
}

data class CheckInSummary(
    val checkedInToday: Boolean,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val totalDays: Int,
    /** Last 7 days ending today (oldest -> today). */
    val last7DaysActive: List<Boolean>,
)

/**
 * Pure date-based engine computing daily check-in streaks and rotating
 * Daily, Weekly (individual + household), and Monthly challenges.
 */
object ChallengeEngine {

    fun computeCheckIns(
        checkIns: List<CheckInEntity>,
        today: LocalDate = LocalDate.now(),
    ): CheckInSummary {
        val days = checkIns.map { it.epochDay }.toSet()
        val todayEpoch = today.toEpochDay()
        val checkedToday = todayEpoch in days

        // Current streak allows continuing from yesterday if not yet checked in today
        var cursor = if (checkedToday) todayEpoch else todayEpoch - 1
        var streak = 0
        while (cursor in days) {
            streak++
            cursor--
        }

        // Longest historical streak
        var longest = 0
        var run = 0
        var prev: Long? = null
        for (d in days.sorted()) {
            run = if (prev != null && d == prev + 1) run + 1 else 1
            if (run > longest) longest = run
            prev = d
        }

        val last7 = (6 downTo 0).map { offset -> (todayEpoch - offset) in days }
        return CheckInSummary(
            checkedInToday = checkedToday,
            currentStreakDays = streak,
            longestStreakDays = longest,
            totalDays = days.size,
            last7DaysActive = last7,
        )
    }

    fun evaluateChallenges(
        profileWorkouts: List<WorkoutEntity>,
        allHouseholdWorkouts: List<WorkoutEntity>,
        today: LocalDate = LocalDate.now(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): List<ChallengeProgress> {
        val todayWorkouts = profileWorkouts.filter { toLocalDate(it.completedAtMs, zone) == today }
        val weekField = WeekFields.of(Locale.US)
        val curWeek = today.get(weekField.weekOfWeekBasedYear())
        val curWeekYear = today.get(weekField.weekBasedYear())

        val weekWorkouts = profileWorkouts.filter {
            val d = toLocalDate(it.completedAtMs, zone)
            d.get(weekField.weekOfWeekBasedYear()) == curWeek && d.get(weekField.weekBasedYear()) == curWeekYear
        }
        val householdWeekWorkouts = allHouseholdWorkouts.filter {
            val d = toLocalDate(it.completedAtMs, zone)
            d.get(weekField.weekOfWeekBasedYear()) == curWeek && d.get(weekField.weekBasedYear()) == curWeekYear
        }
        val monthWorkouts = profileWorkouts.filter {
            val d = toLocalDate(it.completedAtMs, zone)
            d.year == today.year && d.month == today.month
        }

        // Deterministic daily rotation by day-of-year so challenges feel fresh every day
        val dailyMetersTarget = listOf(1200f, 1500f, 2000f, 2500f)[today.dayOfYear % 4]
        val dailyMeters = todayWorkouts.sumOf { it.distanceMeters.toDouble() }.toFloat()
        val dailyCalories = todayWorkouts.sumOf { it.calories.toDouble() }.toFloat()
        val dailyStrokes = todayWorkouts.sumOf { it.strokes }.toFloat()

        val weekActiveDays = weekWorkouts.map { toLocalDate(it.completedAtMs, zone) }.toSet().size.toFloat()
        val householdWeekMeters = householdWeekWorkouts.sumOf { it.distanceMeters.toDouble() }.toFloat()
        val weekGhostsPassed = weekWorkouts.sumOf { it.beatGhostCount }.toFloat()

        val monthMeters = monthWorkouts.sumOf { it.distanceMeters.toDouble() }.toFloat()
        val monthDistinctWaterways = monthWorkouts.map { it.waterwayId }.toSet().size.toFloat()
        val monthDays = monthWorkouts.map { toLocalDate(it.completedAtMs, zone) }.toSet().size.toFloat()

        return listOf(
            // Daily
            ChallengeProgress(
                id = "daily_meters_${today}",
                title = "Daily Distance",
                subtitle = "Row ${dailyMetersTarget.toInt()}m today",
                cadence = ChallengeCadence.Daily,
                current = dailyMeters,
                target = dailyMetersTarget,
                unit = "m",
            ),
            ChallengeProgress(
                id = "daily_strokes_${today}",
                title = "Daily Rhythm",
                subtitle = "Complete 120 strokes today",
                cadence = ChallengeCadence.Daily,
                current = dailyStrokes,
                target = 120f,
                unit = "strokes",
            ),
            ChallengeProgress(
                id = "daily_burn_${today}",
                title = "Daily Burn",
                subtitle = "Burn 100 kcal in today's rows",
                cadence = ChallengeCadence.Daily,
                current = dailyCalories,
                target = 100f,
                unit = "kcal",
            ),
            // Weekly
            ChallengeProgress(
                id = "weekly_family_meters_${curWeekYear}_$curWeek",
                title = "Family Weekly Goal",
                subtitle = "Row 20,000m together as a household",
                cadence = ChallengeCadence.Weekly,
                current = householdWeekMeters,
                target = 20_000f,
                unit = "m",
                isHousehold = true,
            ),
            ChallengeProgress(
                id = "weekly_showup_${curWeekYear}_$curWeek",
                title = "Show-Up Week",
                subtitle = "Row on 4 different days this week",
                cadence = ChallengeCadence.Weekly,
                current = weekActiveDays,
                target = 4f,
                unit = "days",
            ),
            ChallengeProgress(
                id = "weekly_ghost_${curWeekYear}_$curWeek",
                title = "Family Regatta",
                subtitle = "Pass 2 family ghost boats this week",
                cadence = ChallengeCadence.Weekly,
                current = weekGhostsPassed,
                target = 2f,
                unit = "ghosts",
            ),
            // Monthly
            ChallengeProgress(
                id = "monthly_meters_${today.year}_${today.monthValue}",
                title = "Monthly Distance",
                subtitle = "Reach 40,000m this month",
                cadence = ChallengeCadence.Monthly,
                current = monthMeters,
                target = 40_000f,
                unit = "m",
            ),
            ChallengeProgress(
                id = "monthly_explorer_${today.year}_${today.monthValue}",
                title = "Waterway Explorer",
                subtitle = "Row at least 2 different waterways this month",
                cadence = ChallengeCadence.Monthly,
                current = monthDistinctWaterways,
                target = 2f,
                unit = "rivers",
            ),
            ChallengeProgress(
                id = "monthly_consistency_${today.year}_${today.monthValue}",
                title = "Monthly Consistency",
                subtitle = "Log 12 active rowing days this month",
                cadence = ChallengeCadence.Monthly,
                current = monthDays,
                target = 12f,
                unit = "days",
            ),
        )
    }

    private fun toLocalDate(epochMs: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
}
