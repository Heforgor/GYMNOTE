package com.gymnote.app.data

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

internal data class ExerciseUsageRow(val exerciseId: String, val sessionCount: Int, val lastUsedAt: Long)

data class CsvSourceCount(val source: String, val sets: Int)

data class CompletedSet(@Embedded val set: WorkoutSet, val parentWorkoutId: String)
data class RecentExerciseRecord(val date: String, val gym: String?, val weightMg: Long?, val sets: Int, val reps: Long)

internal data class WorkoutDetailExercise(
    @Embedded val exercise: WorkoutExercise,
    @Relation(parentColumn = "id", entityColumn = "instanceId")
    val sets: List<WorkoutSet>,
)

internal data class WorkoutDetailRecord(
    @Embedded val workout: Workout,
    @Relation(parentColumn = "id", entityColumn = "workoutId", entity = WorkoutExercise::class)
    val exercises: List<WorkoutDetailExercise>,
)

@Dao
abstract class GymDao {
    @Query("SELECT * FROM Exercise ORDER BY nameKo, id")
    abstract fun exercises(): Flow<List<Exercise>>
    @Query("SELECT * FROM Workout ORDER BY date DESC, createdAt DESC, id")
    abstract fun workouts(): Flow<List<Workout>>

    @Transaction
    @Query("SELECT * FROM Workout WHERE id = :id AND status = 'FINISHED' AND deletedAt IS NULL")
    internal abstract fun observeWorkoutDetail(id: String): Flow<WorkoutDetailRecord?>

    @Transaction
    @Query("SELECT * FROM Workout WHERE status = 'FINISHED' AND deletedAt IS NULL")
    internal abstract fun observeFinishedWorkoutDetails(): Flow<List<WorkoutDetailRecord>>

    @Query("SELECT * FROM WorkoutExercise ORDER BY workoutId, position, id")
    abstract fun instances(): Flow<List<WorkoutExercise>>
    @Query("SELECT * FROM WorkoutSet ORDER BY instanceId, position, id")
    abstract fun sets(): Flow<List<WorkoutSet>>

    @Query("""
        SELECT i.exerciseId, COUNT(DISTINCT i.workoutId) AS sessionCount,
            MAX(COALESCE(w.endedAt, w.createdAt)) AS lastUsedAt
        FROM WorkoutExercise i JOIN Workout w ON w.id = i.workoutId
        WHERE w.status = 'FINISHED' AND w.deletedAt IS NULL
            AND EXISTS (SELECT 1 FROM WorkoutSet s WHERE s.instanceId = i.id AND s.done = 1)
        GROUP BY i.exerciseId
    """)
    internal abstract fun catalogExerciseUsage(): Flow<List<ExerciseUsageRow>>
    @Query("SELECT * FROM BodyRecord ORDER BY date DESC, createdAt DESC, id")
    abstract fun bodies(): Flow<List<BodyRecord>>
    @Query("SELECT * FROM BodyRecord WHERE deletedAt IS NULL AND weightKg > 0")
    abstract fun weightHistory(): Flow<List<BodyRecord>>

    @Query("""SELECT weightKg FROM BodyRecord
        WHERE date <= :date AND deletedAt IS NULL AND weightKg > 0 AND weightKg <= 1.7976931348623157e308
        ORDER BY date DESC, createdAt DESC, id LIMIT 1""")
    abstract suspend fun latestWorkoutWeight(date: String): Double?
    @Query("SELECT * FROM BodyRecord WHERE deletedAt IS NULL AND date<=:date ORDER BY date DESC, createdAt DESC, id LIMIT 1")
    abstract fun latestBody(date: String): Flow<BodyRecord?>
    @Query("SELECT * FROM Note ORDER BY pinned DESC, createdAt DESC, id")
    abstract fun notes(): Flow<List<Note>>
    @Query("SELECT * FROM Note WHERE exerciseId=:id AND deletedAt IS NULL ORDER BY pinned DESC, createdAt DESC, id")
    abstract fun exerciseNotes(id: String): Flow<List<Note>>
    @Query("SELECT * FROM Goal ORDER BY endDate, id")
    abstract fun goals(): Flow<List<Goal>>
    @Query("SELECT * FROM Gym ORDER BY isDefault DESC, name, id")
    abstract fun gyms(): Flow<List<Gym>>
    @Query("SELECT * FROM Setting WHERE `key` NOT GLOB 'csv:match:set:*' AND `key` NOT GLOB 'overloadPlan:*' ORDER BY `key`")
    abstract fun settings(): Flow<List<Setting>>
    @Query("SELECT * FROM Setting WHERE `key` GLOB 'overloadPlan:*' ORDER BY `key`")
    abstract fun growthGoalSnapshots(): Flow<List<Setting>>
    @Query("SELECT * FROM CalcResult ORDER BY createdAt DESC, id")
    abstract fun calculations(): Flow<List<CalcResult>>

    @Query("SELECT * FROM Workout WHERE id=:id")
    abstract suspend fun workout(id: String): Workout?
    @Query("SELECT * FROM Exercise WHERE id=:id")
    abstract suspend fun exercise(id: String): Exercise?
    @Query("SELECT * FROM WorkoutExercise WHERE id=:id")
    abstract suspend fun instance(id: String): WorkoutExercise?
    @Query("SELECT * FROM WorkoutSet WHERE id=:id")
    abstract suspend fun set(id: String): WorkoutSet?
    @Query("SELECT * FROM WorkoutExercise WHERE workoutId=:workoutId ORDER BY position, id")
    abstract suspend fun items(workoutId: String): List<WorkoutExercise>
    @Query("SELECT * FROM WorkoutSet WHERE instanceId=:instanceId ORDER BY position, id")
    abstract suspend fun rows(instanceId: String): List<WorkoutSet>
    @Query("SELECT * FROM Workout WHERE activeSlot=1 LIMIT 1")
    abstract suspend fun active(): Workout?
    @Query("SELECT * FROM Workout WHERE activeSlot=1 LIMIT 1")
    abstract fun activeWorkout(): Flow<Workout?>

    @Query("""
        SELECT e.nameKo, e.nameEn,
            (SELECT COUNT(*) FROM WorkoutSet s WHERE s.instanceId = e.id AND s.done = 1) AS completed,
            (SELECT COUNT(*) FROM WorkoutSet s WHERE s.instanceId = e.id) AS total
        FROM Workout w JOIN WorkoutExercise e ON e.id = COALESCE(w.activeInstanceId,
            (SELECT id FROM WorkoutExercise WHERE workoutId = w.id ORDER BY position, id LIMIT 1))
        WHERE w.activeSlot = 1 AND e.workoutId = w.id
    """)
    abstract fun sessionProgress(): Flow<SessionProgress?>
    @Query("SELECT MAX(COALESCE(endedAt, updatedAt)) FROM Workout WHERE status='FINISHED' AND deletedAt IS NULL")
    abstract fun latestFinished(): Flow<Long?>
    @Query("SELECT * FROM Gym WHERE isDefault=1 ORDER BY id LIMIT 1")
    abstract suspend fun defaultGym(): Gym?
    @Query("SELECT * FROM Gym WHERE id=:id")
    abstract suspend fun gym(id: String): Gym?
    @Query("SELECT value FROM Setting WHERE `key`=:key")
    abstract suspend fun setting(key: String): String?
    @Query("SELECT value FROM Setting WHERE `key`=:key")
    abstract fun settingValue(key: String): Flow<String?>
    @Query("SELECT * FROM Setting WHERE `key` IN (:keys)")
    abstract suspend fun progressionSettings(keys: List<String>): List<Setting>

    @Query("""SELECT s.* FROM WorkoutSet s
        JOIN Setting origin ON origin.`key` = 'csv:match:set:' || s.id
        JOIN WorkoutExercise i ON i.id = s.instanceId JOIN Workout w ON w.id = i.workoutId
        WHERE origin.value = :source AND w.status = 'FINISHED'""")
    abstract suspend fun csvSourceSets(source: String): List<WorkoutSet>

    @Query("""SELECT origin.value AS source, COUNT(*) AS sets FROM WorkoutSet s
        JOIN Setting origin ON origin.`key` = 'csv:match:set:' || s.id
        JOIN WorkoutExercise i ON i.id = s.instanceId JOIN Workout w ON w.id = i.workoutId
        WHERE w.status = 'FINISHED' GROUP BY origin.value""")
    abstract fun csvSourceCounts(): Flow<List<CsvSourceCount>>

    @Query("SELECT * FROM Setting WHERE `key` GLOB 'csv:match:source:*' OR `key` GLOB 'csv:match:provisional:*' OR `key` GLOB 'csv:fleek:exercise:*' OR `key` GLOB 'csv:gymnote:exercise:*'")
    abstract fun csvMatchSettingsFlow(): Flow<List<Setting>>

    @Query("SELECT * FROM Setting WHERE `key` GLOB 'csv:match:source:*' OR `key` GLOB 'csv:fleek:exercise:*' OR `key` GLOB 'csv:gymnote:exercise:*'")
    abstract suspend fun csvMatchSettings(): List<Setting>

    @Upsert
    abstract suspend fun saveCsvOrigins(origins: List<Setting>)


    @Query("""SELECT i.* FROM WorkoutExercise i JOIN Workout w ON w.id=i.workoutId
        WHERE i.exerciseId=:exerciseId AND w.status='FINISHED' AND w.deletedAt IS NULL AND w.gymId IS :gymId
        AND i.weightMode=:weightMode AND EXISTS (SELECT 1 FROM WorkoutSet s WHERE s.instanceId=i.id AND s.done=1)
        ORDER BY w.date DESC, COALESCE(w.endedAt,w.createdAt) DESC, i.position DESC LIMIT 1""")
    abstract suspend fun previousInstance(exerciseId: String, gymId: String?, weightMode: String): WorkoutExercise?

    @Query("""SELECT i.* FROM WorkoutExercise i JOIN Workout w ON w.id=i.workoutId
        WHERE i.exerciseId=:exerciseId AND w.status='FINISHED' AND w.deletedAt IS NULL AND w.gymId IS NOT :gymId
        AND i.weightMode=:weightMode AND EXISTS (SELECT 1 FROM WorkoutSet s WHERE s.instanceId=i.id AND s.done=1)
        ORDER BY w.date DESC, COALESCE(w.endedAt,w.createdAt) DESC, i.position DESC LIMIT 1""")
    abstract suspend fun previousDifferentPlace(exerciseId: String, gymId: String?, weightMode: String): WorkoutExercise?

    @Query("""SELECT w.* FROM Workout w WHERE w.status='FINISHED' AND w.deletedAt IS NULL
        AND w.gymId IS :gymId AND w.date <= :through
        AND EXISTS (SELECT 1 FROM WorkoutExercise i WHERE i.workoutId=w.id AND i.exerciseId=:exerciseId AND i.weightMode=:mode)
        ORDER BY w.date DESC, COALESCE(w.endedAt,w.createdAt) DESC, w.id LIMIT 2""")
    abstract suspend fun recentProgressionWorkouts(exerciseId: String, mode: String, gymId: String?, through: String): List<Workout>

    @Query("""SELECT s.*, w.id AS parentWorkoutId FROM WorkoutSet s
        JOIN WorkoutExercise i ON s.instanceId=i.id JOIN Workout w ON i.workoutId=w.id
        WHERE i.exerciseId=:exerciseId AND i.weightMode=:mode AND s.done=1
        AND w.status='FINISHED' AND w.deletedAt IS NULL AND (:placeScoped=0 OR w.gymId IS :gymId)""")
    abstract suspend fun completedMovementSets(exerciseId: String, mode: String, gymId: String?, placeScoped: Boolean): List<CompletedSet>

    @Query("""SELECT w.date, g.name AS gym, MAX(s.weightMg) AS weightMg, COUNT(*) AS sets, SUM(COALESCE(s.reps, 0)) AS reps
        FROM WorkoutExercise i JOIN Workout w ON w.id=i.workoutId JOIN WorkoutSet s ON s.instanceId=i.id
        LEFT JOIN Gym g ON g.id=w.gymId
        WHERE i.exerciseId=:exerciseId AND i.weightMode=:mode AND w.date<=:through
          AND w.status='FINISHED' AND w.deletedAt IS NULL AND s.done=1
          AND (:warmup OR s.type!='웜업') AND (:drop OR s.type!='드랍')
        GROUP BY w.id ORDER BY w.date DESC, COALESCE(w.endedAt, w.createdAt) DESC, w.id LIMIT 3""")
    abstract suspend fun recentExercise(exerciseId: String, mode: String, through: String, warmup: Boolean,
        drop: Boolean): List<RecentExerciseRecord>

    @Query("""SELECT COALESCE(MAX(total), 0.0) FROM (
        SELECT SUM(CAST(s.weightMg AS REAL) * s.reps / 1000000.0) AS total
        FROM Workout w JOIN WorkoutExercise i ON i.workoutId=w.id JOIN WorkoutSet s ON s.instanceId=i.id
        WHERE w.status='FINISHED' AND w.deletedAt IS NULL AND w.date<:date
          AND (:placeScoped=0 OR w.gymId IS :gymId) AND s.done=1
          AND (:warmup OR s.type!='웜업') AND (:drop OR s.type!='드랍')
        GROUP BY w.date)""")
    abstract suspend fun historicalDailyVolume(date: String, gymId: String?, placeScoped: Boolean,
        warmup: Boolean, drop: Boolean): Double

    @Query("""SELECT COALESCE(SUM(CAST(s.weightMg AS REAL) * s.reps / 1000000.0), 0.0)
        FROM Workout w JOIN WorkoutExercise i ON i.workoutId=w.id JOIN WorkoutSet s ON s.instanceId=i.id
        WHERE w.date=:date AND w.deletedAt IS NULL AND w.status='FINISHED'
          AND (:placeScoped=0 OR w.gymId IS :gymId) AND s.done=1
          AND (:warmup OR s.type!='웜업') AND (:drop OR s.type!='드랍')""")
    abstract suspend fun finishedDailyVolume(date: String, gymId: String?, placeScoped: Boolean,
        warmup: Boolean, drop: Boolean): Double

    @Query("""SELECT COALESCE(SUM(CAST(s.weightMg AS REAL) * s.reps / 1000000.0), 0.0)
        FROM WorkoutExercise i JOIN WorkoutSet s ON s.instanceId=i.id
        WHERE i.workoutId=:workoutId AND s.done=1
          AND (:warmup OR s.type!='웜업') AND (:drop OR s.type!='드랍')""")
    abstract suspend fun workoutVolume(workoutId: String, warmup: Boolean, drop: Boolean): Double

    @Query("""SELECT COUNT(*) FROM WorkoutSet s JOIN WorkoutExercise i ON i.id=s.instanceId
        WHERE i.workoutId=:workoutId AND s.done=0""")
    abstract suspend fun remainingSets(workoutId: String): Int
    @Query("""SELECT MAX(s.completedAt) FROM WorkoutSet s JOIN WorkoutExercise i ON i.id=s.instanceId
        WHERE i.workoutId=:workoutId AND s.done=1""")
    abstract suspend fun latestCompletion(workoutId: String): Long?

    @Upsert abstract suspend fun save(row: Exercise)
    @Insert protected abstract suspend fun insertWorkout(row: Workout)
    @Update protected abstract suspend fun updateWorkout(row: Workout)

    @Transaction
    open suspend fun save(row: Workout) {
        val normalized = row.copy(activeSlot = sessionSlot(row.status))
        if (workout(row.id) == null) insertWorkout(normalized) else updateWorkout(normalized)
    }
    @Upsert abstract suspend fun save(row: WorkoutExercise)
    @Upsert abstract suspend fun save(row: WorkoutSet)
    @Upsert abstract suspend fun save(row: BodyRecord)
    @Upsert abstract suspend fun save(row: Goal)
    @Upsert abstract suspend fun save(row: Note)
    @Upsert abstract suspend fun save(row: Gym)
    @Upsert abstract suspend fun save(row: Setting)
    @Upsert abstract suspend fun save(row: CalcResult)
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun seedCatalog(rows: List<Exercise>)

    @Query("SELECT COUNT(*) FROM Exercise WHERE sourceId LIKE :prefix AND custom = 0")
    abstract suspend fun catalogCount(prefix: String): Int

    @Query("""
        UPDATE Exercise SET nameKo = :nameKo, aliases = :aliases
        WHERE id = :id AND sourceId = :sourceId AND custom = 0
          AND (nameKo != :nameKo OR aliases != :aliases)
    """)
    abstract suspend fun updateCatalogLabels(id: String, sourceId: String, nameKo: String, aliases: String)

    @Query("""UPDATE Exercise SET category = :category, equipment = :equipment, primaryMuscle = :primary,
        secondaryMuscle = :secondary, weightMode = :mode WHERE id = :id AND sourceId = :sourceId AND custom = 0""")
    abstract suspend fun updateReviewedExercise(id: String, sourceId: String, category: String, equipment: String,
        primary: String, secondary: String, mode: String)


    @Query("""
        SELECT COUNT(DISTINCT w.id) FROM WorkoutExercise i JOIN Workout w ON w.id = i.workoutId
        WHERE i.exerciseId = :source AND w.status = 'FINISHED' AND w.deletedAt IS NULL
    """)
    abstract suspend fun countMergeWorkouts(source: String): Int

    @Query("SELECT * FROM Setting WHERE `key` GLOB 'exercise-merge:parent:*'")
    abstract fun exerciseMergeParents(): Flow<List<Setting>>

    @Query("SELECT * FROM Setting WHERE `key` GLOB 'exercise-merge:*'")
    abstract suspend fun mergeSettingsSnapshot(): List<Setting>

    @Query("SELECT * FROM Setting WHERE `key` GLOB 'exercise-merge:media:*'")
    abstract fun mergedExerciseMedia(): Flow<List<Setting>>

    @Query("SELECT * FROM WorkoutExercise WHERE exerciseId = :id")
    abstract suspend fun mergeInstances(id: String): List<WorkoutExercise>

    @Query("SELECT id FROM Note WHERE exerciseId = :id")
    abstract suspend fun mergeNoteIds(id: String): List<String>

    @Query("SELECT id FROM Goal WHERE metric = '종목 중량' AND scope = :id")
    abstract suspend fun mergeGoalIds(id: String): List<String>

    @Query("""SELECT `key` FROM Setting WHERE value = :id
        AND (`key` GLOB 'csv:fleek:exercise:*' OR `key` GLOB 'csv:gymnote:exercise:*')""")
    abstract suspend fun mergeMappingKeys(id: String): List<String>

    @Query("UPDATE Note SET exerciseId = :target WHERE id = :id AND exerciseId = :current")
    abstract suspend fun moveMergedNote(id: String, current: String, target: String)

    @Query("UPDATE Goal SET scope = :target WHERE id = :id AND metric = '종목 중량' AND scope = :current")
    abstract suspend fun moveMergedGoal(id: String, current: String, target: String)

    @Query("UPDATE Setting SET value = :target WHERE `key` = :key AND value = :current")
    abstract suspend fun moveMergedMapping(key: String, current: String, target: String)

    @Query("DELETE FROM Setting WHERE `key` = :key AND `key` GLOB 'voice:*'")
    abstract suspend fun deleteVoiceSetting(key: String)

    @Query("DELETE FROM Setting WHERE `key` = :key AND `key` GLOB 'exercise-merge:*'")
    abstract suspend fun deleteMergeSetting(key: String)

    @Query("DELETE FROM Setting WHERE `key` = :key AND `key` GLOB 'overloadPlan:*'")
    abstract suspend fun deleteProgressionPlan(key: String)

    @Query("""
        UPDATE WorkoutExercise SET exerciseId = :target, nameKo = :nameKo, nameEn = :nameEn,
        primaryMuscle = :primary, secondaryMuscle = :secondary, equipment = :equipment, weightMode = :mode
        WHERE exerciseId = :source
    """)
    abstract suspend fun mergeExerciseInstances(
        source: String, target: String, nameKo: String, nameEn: String,
        primary: String, secondary: String, equipment: String, mode: String,
    )

    @Query("UPDATE Note SET exerciseId = :target WHERE exerciseId = :source")
    abstract suspend fun mergeExerciseNotes(source: String, target: String)

    @Query("UPDATE Setting SET value = :target WHERE (`key` GLOB 'csv:fleek:exercise:*' OR `key` GLOB 'csv:gymnote:exercise:*') AND value = :source")
    abstract suspend fun mergeCsvExerciseMappings(source: String, target: String)

    @Query("UPDATE Goal SET scope = :target WHERE metric = '종목 중량' AND scope = :source")
    abstract suspend fun mergeExerciseGoals(source: String, target: String)

    @Query("UPDATE WorkoutExercise SET exerciseId = :target WHERE exerciseId = :source")
    abstract suspend fun repointCatalogInstances(source: String, target: String)

    @Query("""UPDATE Setting SET value = :target WHERE value = :source
        AND (`key` = 'statsLastExercise' OR `key` GLOB 'exercise-merge:parent:*')""")
    abstract suspend fun repointCatalogSettings(source: String, target: String)

    @Query("UPDATE Exercise SET favorite = NOT favorite, updatedAt = :now WHERE id = :id AND deletedAt IS NULL")
    abstract suspend fun toggleFavorite(id: String, now: Long)

    @Query("UPDATE Exercise SET deletedAt = :now, updatedAt = :now WHERE id = :id AND custom AND deletedAt IS NULL")
    abstract suspend fun archiveCustomExercise(id: String, now: Long)

    @Query("UPDATE Workout SET deletedAt = NULL, updatedAt = :now WHERE id = :id AND deletedAt = :stamp AND status IN ('FINISHED','ROUTINE')")
    abstract suspend fun restoreWorkout(id: String, stamp: Long, now: Long): Int
    @Query("""UPDATE Exercise SET deletedAt = NULL, updatedAt = :now WHERE id = :id AND deletedAt = :stamp AND custom
        AND NOT EXISTS (SELECT 1 FROM Setting WHERE `key` = 'exercise-merge:parent:' || :id)""")
    abstract suspend fun restoreExercise(id: String, stamp: Long, now: Long): Int
    @Query("UPDATE Note SET deletedAt = NULL WHERE id = :id AND deletedAt = :stamp")
    abstract suspend fun restoreNote(id: String, stamp: Long): Int
    @Query("UPDATE BodyRecord SET deletedAt = NULL WHERE id = :id AND deletedAt = :stamp")
    abstract suspend fun restoreBody(id: String, stamp: Long): Int
    @Query("DELETE FROM Workout WHERE id = :id AND deletedAt = :stamp AND status IN ('FINISHED','ROUTINE')")
    abstract suspend fun purgeWorkout(id: String, stamp: Long)
    @Query("DELETE FROM Note WHERE id = :id AND deletedAt = :stamp")
    abstract suspend fun purgeNote(id: String, stamp: Long)
    @Query("DELETE FROM BodyRecord WHERE id = :id AND deletedAt = :stamp")
    abstract suspend fun purgeBody(id: String, stamp: Long)

    @Query("UPDATE Goal SET achievedAt = :now WHERE id = :id AND achievedAt IS NULL")
    abstract suspend fun markGoalAchieved(id: String, now: Long): Int
    @Query("UPDATE Gym SET isDefault = 0 WHERE isDefault = 1")
    abstract suspend fun clearDefaultGym()
    @Query("UPDATE Workout SET revision = revision + 1, updatedAt = :now WHERE id = :id AND status = 'ROUTINE'")
    abstract suspend fun reviseRoutine(id: String, now: Long)

    @Query("DELETE FROM WorkoutSet WHERE id=:id")
    abstract suspend fun deleteSet(id: String)
    @Query("DELETE FROM WorkoutExercise WHERE id=:id")
    abstract suspend fun deleteInstance(id: String)
    @Query("DELETE FROM Goal WHERE id=:id")
    abstract suspend fun deleteGoal(id: String)
}
