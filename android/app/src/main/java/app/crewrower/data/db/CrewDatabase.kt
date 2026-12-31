package app.crewrower.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        ProfileEntity::class,
        WorkoutEntity::class,
        CheckInEntity::class,
        EarnedTrophyEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class CrewDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun workoutDao(): WorkoutDao
    abstract fun checkInDao(): CheckInDao
    abstract fun trophyDao(): TrophyDao

    companion object {
        @Volatile
        private var INSTANCE: CrewDatabase? = null

        fun get(context: Context): CrewDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    CrewDatabase::class.java,
                    "crew.db",
                ).build().also { INSTANCE = it }
            }
    }
}
