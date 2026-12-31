package app.crewrower.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val colorHex: String = "#22D3EE",
    val avatarEmoji: String = "🚣",
    val hrMac: String? = null,
    val preferredResistance: Int = 104,
    val equippedBoatId: String = "classic_cedar",
    val equippedJerseyId: String = "crew_cobalt",
    val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "workouts",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("profileId"), Index("waterwayId"), Index("completedAtMs")],
)
data class WorkoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val profileId: Long,
    val waterwayId: String,
    val waterwayName: String,
    val raceMode: String = "GHOST_RACE",
    val distanceMeters: Float,
    val elapsedSec: Int,
    val avgWatts: Float,
    val peakWatts: Float,
    val avgSplitSecPer500: Float,
    val avgSpm: Float,
    val calories: Float,
    val strokes: Int,
    val finishedCourse: Boolean,
    val beatGhostCount: Int = 0,
    /** Compact `sec:meters;sec:meters` checkpoints for 3D ghost boat playback. */
    val ghostTimelineCsv: String = "",
    val completedAtMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "check_ins",
    primaryKeys = ["profileId", "epochDay"],
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class CheckInEntity(
    val profileId: Long,
    val epochDay: Long,
    val checkedInAtMs: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "earned_trophies",
    primaryKeys = ["profileId", "trophyId"],
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profileId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class EarnedTrophyEntity(
    val profileId: Long,
    val trophyId: String,
    val earnedAtMs: Long = System.currentTimeMillis(),
)
