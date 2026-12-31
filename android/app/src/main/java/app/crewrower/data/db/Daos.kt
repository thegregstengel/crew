package app.crewrower.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY id ASC")
    fun observeAll(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles ORDER BY id ASC")
    suspend fun getAll(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun getById(id: Long): ProfileEntity?

    @Query("SELECT * FROM profiles WHERE LOWER(name) = LOWER(:name) LIMIT 1")
    suspend fun getByName(name: String): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(profile: ProfileEntity): Long

    @Update
    suspend fun update(profile: ProfileEntity)

    @Delete
    suspend fun delete(profile: ProfileEntity)
}

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM workouts ORDER BY completedAtMs DESC")
    fun observeAll(): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts WHERE profileId = :profileId ORDER BY completedAtMs DESC")
    suspend fun getForProfile(profileId: Long): List<WorkoutEntity>

    @Query("SELECT * FROM workouts WHERE waterwayId = :waterwayId ORDER BY completedAtMs DESC")
    suspend fun getForWaterway(waterwayId: String): List<WorkoutEntity>

    @Query("SELECT * FROM workouts ORDER BY completedAtMs DESC")
    suspend fun getAll(): List<WorkoutEntity>

    @Insert
    suspend fun insert(workout: WorkoutEntity): Long
}

@Dao
interface CheckInDao {
    @Query("SELECT * FROM check_ins WHERE profileId = :profileId ORDER BY epochDay DESC")
    fun observeForProfile(profileId: Long): Flow<List<CheckInEntity>>

    @Query("SELECT * FROM check_ins WHERE profileId = :profileId ORDER BY epochDay DESC")
    suspend fun getForProfile(profileId: Long): List<CheckInEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(checkIn: CheckInEntity)
}

@Dao
interface TrophyDao {
    @Query("SELECT * FROM earned_trophies WHERE profileId = :profileId ORDER BY earnedAtMs DESC")
    fun observeForProfile(profileId: Long): Flow<List<EarnedTrophyEntity>>

    @Query("SELECT * FROM earned_trophies WHERE profileId = :profileId")
    suspend fun getForProfile(profileId: Long): List<EarnedTrophyEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(trophies: List<EarnedTrophyEntity>)
}
