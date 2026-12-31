package app.crewrower.catchbridge

import android.content.Context
import android.content.Intent

/**
 * Lightweight Android Intent bridge for external launcher / dashboard apps.
 *
 * Crew works fully standalone on any Android tablet. When launched by a companion
 * launcher with profile extras, Crew pre-selects the active family rower, HR strap,
 * and resistance, and broadcasts a workout summary Intent when a row finishes.
 */
object CatchBridge {
    const val EXTRA_PROFILE_NAME = "app.catchrower.extra.PROFILE_NAME"
    const val EXTRA_HR_MAC = "app.catchrower.extra.HR_MAC"
    const val EXTRA_RESISTANCE = "app.catchrower.extra.RESISTANCE"

    const val ACTION_WORKOUT_COMPLETED = "app.crewrower.crew.ACTION_WORKOUT_COMPLETED"
    const val EXTRA_WATERWAY_ID = "waterway_id"
    const val EXTRA_WATERWAY_NAME = "waterway_name"
    const val EXTRA_DISTANCE_METERS = "distance_meters"
    const val EXTRA_ELAPSED_SEC = "elapsed_sec"
    const val EXTRA_AVG_WATTS = "avg_watts"
    const val EXTRA_AVG_SPLIT = "avg_split_sec_per_500"
    const val EXTRA_CALORIES = "calories"
    const val EXTRA_STROKES = "strokes"

    data class LaunchContext(
        val profileName: String?,
        val hrMac: String?,
        val resistance: Int?,
    )

    fun parseLaunchIntent(intent: Intent?): LaunchContext {
        if (intent == null) return LaunchContext(null, null, null)
        return LaunchContext(
            profileName = intent.getStringExtra(EXTRA_PROFILE_NAME)?.trim()?.takeIf { it.isNotEmpty() },
            hrMac = intent.getStringExtra(EXTRA_HR_MAC)?.trim()?.takeIf { it.isNotEmpty() },
            resistance = if (intent.hasExtra(EXTRA_RESISTANCE)) {
                intent.getIntExtra(EXTRA_RESISTANCE, -1).takeIf { it > 0 }
            } else {
                null
            },
        )
    }

    fun broadcastWorkoutCompleted(
        context: Context,
        profileName: String,
        waterwayId: String,
        waterwayName: String,
        distanceMeters: Float,
        elapsedSec: Int,
        avgWatts: Float,
        avgSplitSecPer500: Float,
        calories: Float,
        strokes: Int,
    ) {
        val intent = Intent(ACTION_WORKOUT_COMPLETED).apply {
            putExtra(EXTRA_PROFILE_NAME, profileName)
            putExtra(EXTRA_WATERWAY_ID, waterwayId)
            putExtra(EXTRA_WATERWAY_NAME, waterwayName)
            putExtra(EXTRA_DISTANCE_METERS, distanceMeters)
            putExtra(EXTRA_ELAPSED_SEC, elapsedSec)
            putExtra(EXTRA_AVG_WATTS, avgWatts)
            putExtra(EXTRA_AVG_SPLIT, avgSplitSecPer500)
            putExtra(EXTRA_CALORIES, calories)
            putExtra(EXTRA_STROKES, strokes)
        }
        context.sendBroadcast(intent)
    }
}
