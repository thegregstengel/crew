package app.crewrower.data

import app.crewrower.data.db.CheckInEntity
import app.crewrower.data.db.CrewDatabase
import app.crewrower.data.db.EarnedTrophyEntity
import app.crewrower.data.db.ProfileEntity
import app.crewrower.data.db.WorkoutEntity
import app.crewrower.progression.ChallengeEngine
import app.crewrower.progression.ChallengeProgress
import app.crewrower.progression.CheckInSummary
import app.crewrower.progression.GhostRecorder
import app.crewrower.progression.PlayerStatsSummary
import app.crewrower.progression.TrophyCatalog
import app.crewrower.progression.TrophyDefinition
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

data class FamilyLeaderboardEntry(
    val profile: ProfileEntity,
    val bestWorkout: WorkoutEntity?,
    val totalWaterwayMeters: Float,
    val timeline: List<Pair<Int, Float>>,
)

data class SessionSaveResult(
    val workoutId: Long,
    val newlyEarnedTrophies: List<TrophyDefinition>,
    val isNewPersonalBest: Boolean,
)

class CrewRepository(private val db: CrewDatabase) {
    val profiles: Flow<List<ProfileEntity>> = db.profileDao().observeAll()
    val workouts: Flow<List<WorkoutEntity>> = db.workoutDao().observeAll()

    suspend fun ensureDefaultProfiles(): List<ProfileEntity> {
        val existing = db.profileDao().getAll()
        if (existing.isNotEmpty()) return existing
        val seeds = listOf(
            ProfileEntity(name = "Greg", colorHex = "#22D3EE", avatarEmoji = "🚣"),
            ProfileEntity(name = "Sarah", colorHex = "#F59E0B", avatarEmoji = "⚡"),
            ProfileEntity(name = "Jack", colorHex = "#EF4444", avatarEmoji = "🔥"),
            ProfileEntity(name = "Mom", colorHex = "#A855F7", avatarEmoji = "🌟"),
        )
        seeds.forEach { db.profileDao().insert(it) }
        return db.profileDao().getAll()
    }

    suspend fun addProfile(name: String, colorHex: String, emoji: String): ProfileEntity {
        val id = db.profileDao().insert(
            ProfileEntity(name = name.trim(), colorHex = colorHex, avatarEmoji = emoji),
        )
        return db.profileDao().getById(id)!!
    }

    suspend fun findOrCreateProfileByName(name: String): ProfileEntity {
        return db.profileDao().getByName(name) ?: addProfile(name, "#22D3EE", "🚣")
    }

    suspend fun updateProfile(profile: ProfileEntity) = db.profileDao().update(profile)

    suspend fun deleteProfile(profile: ProfileEntity) = db.profileDao().delete(profile)

    suspend fun checkInToday(profileId: Long, today: LocalDate = LocalDate.now()): CheckInSummary {
        db.checkInDao().insert(CheckInEntity(profileId = profileId, epochDay = today.toEpochDay()))
        return getCheckInSummary(profileId, today)
    }

    suspend fun getCheckInSummary(profileId: Long, today: LocalDate = LocalDate.now()): CheckInSummary =
        ChallengeEngine.computeCheckIns(db.checkInDao().getForProfile(profileId), today)

    suspend fun getStatsSummary(profileId: Long): PlayerStatsSummary {
        val workouts = db.workoutDao().getForProfile(profileId)
        val checkIns = getCheckInSummary(profileId)
        return PlayerStatsSummary.from(
            workouts = workouts,
            streakDays = checkIns.currentStreakDays,
            longestStreak = checkIns.longestStreakDays,
            totalCheckIns = checkIns.totalDays,
        )
    }

    suspend fun getEarnedTrophyIds(profileId: Long): Set<String> =
        db.trophyDao().getForProfile(profileId).map { it.trophyId }.toSet()

    suspend fun getChallenges(profileId: Long): List<ChallengeProgress> =
        ChallengeEngine.evaluateChallenges(
            profileWorkouts = db.workoutDao().getForProfile(profileId),
            allHouseholdWorkouts = db.workoutDao().getAll(),
        )

    /**
     * Family leaderboard for a specific waterway, ranked by fastest completed run
     * (or farthest distance if nobody has completed the full course yet).
     */
    suspend fun getWaterwayLeaderboard(waterwayId: String): List<FamilyLeaderboardEntry> {
        val allProfiles = db.profileDao().getAll()
        val runs = db.workoutDao().getForWaterway(waterwayId)
        val byProfile = runs.groupBy { it.profileId }

        return allProfiles.map { profile ->
            val pRuns = byProfile[profile.id].orEmpty()
            val best = pRuns.sortedWith(
                compareByDescending<WorkoutEntity> { it.finishedCourse }
                    .thenBy { if (it.finishedCourse) it.elapsedSec else Int.MAX_VALUE }
                    .thenByDescending { it.distanceMeters },
            ).firstOrNull()
            val totalM = pRuns.sumOf { it.distanceMeters.toDouble() }.toFloat()
            val timeline = best?.ghostTimelineCsv?.let(GhostRecorder::parse).orEmpty()
            FamilyLeaderboardEntry(profile, best, totalM, timeline)
        }.sortedWith(
            compareByDescending<FamilyLeaderboardEntry> { it.bestWorkout != null }
                .thenByDescending { it.bestWorkout?.finishedCourse == true }
                .thenBy { if (it.bestWorkout?.finishedCourse == true) it.bestWorkout.elapsedSec else Int.MAX_VALUE }
                .thenByDescending { it.bestWorkout?.distanceMeters ?: 0f },
        )
    }

    suspend fun saveWorkoutAndEvaluateRewards(workout: WorkoutEntity): SessionSaveResult {
        val priorRuns = db.workoutDao().getForWaterway(workout.waterwayId)
            .filter { it.profileId == workout.profileId }
        val priorBestFinishedSec = priorRuns.filter { it.finishedCourse }.minOfOrNull { it.elapsedSec }
        val priorBestDist = priorRuns.maxOfOrNull { it.distanceMeters } ?: 0f

        val isNewPb = when {
            workout.finishedCourse -> priorBestFinishedSec == null || workout.elapsedSec < priorBestFinishedSec
            else -> workout.distanceMeters > priorBestDist && workout.distanceMeters >= 200f
        }

        val id = db.workoutDao().insert(workout)
        db.checkInDao().insert(CheckInEntity(profileId = workout.profileId, epochDay = LocalDate.now().toEpochDay()))

        val stats = getStatsSummary(workout.profileId)
        val existingIds = getEarnedTrophyIds(workout.profileId)
        val earned = TrophyCatalog.newlyEarned(stats, existingIds)
        if (earned.isNotEmpty()) {
            db.trophyDao().insertAll(
                earned.map { EarnedTrophyEntity(profileId = workout.profileId, trophyId = it.id) },
            )
        }
        return SessionSaveResult(id, earned, isNewPb)
    }
}
