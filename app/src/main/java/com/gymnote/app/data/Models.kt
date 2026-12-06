package com.gymnote.app.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

internal val WorkoutExercise.isTimedHold: Boolean get() = exerciseId == "gymnote-plank"

internal fun WorkoutSet.holdMillis(now: Long? = null): Long? {
    val start = startedAt ?: return null
    val end = completedAt ?: now ?: return null
    return (end - start).coerceAtLeast(0)
}

internal fun newId(): String = UUID.randomUUID().toString()

@Entity(indices = [Index("nameKo"), Index("sourceId", unique = true)])
data class Exercise(
    @PrimaryKey val id: String = newId(),
    val nameKo: String,
    val nameEn: String = "",
    val primaryMuscle: String = "",
    val secondaryMuscle: String = "",
    val equipment: String = "",
    val category: String = "",
    val aliases: String = "",
    val custom: Boolean = false,
    val favorite: Boolean = false,
    val deletedAt: Long? = null,
    val sourceId: String? = null,
    val weightMode: String = "external",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt
)

@Entity(indices = [
    Index("date", "status", "deletedAt"), Index("routineId"), Index("gymId"),
    Index("gymId", "status", "deletedAt", "date"), Index("activeSlot", unique = true)
])
data class Workout(
    @PrimaryKey val id: String = newId(),
    val title: String,
    val status: String = "DRAFT",
    val date: String = LocalDate.now().toString(),
    val zoneId: String = ZoneId.systemDefault().id,
    val routineId: String? = null,
    val routineRevision: Int? = null,
    val revision: Int = 1,
    val gymId: String? = null,
    val startedAt: Long? = null,
    val endedAt: Long? = null,
    val elapsedMs: Long = 0,
    val activeSince: Long? = null,
    val timerEndsAt: Long? = null,
    val timerRemainingMs: Long? = null,
    val activeInstanceId: String? = null,
    val rating: Int? = null,
    val memo: String = "",
    val deletedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = createdAt,
    val activeSlot: Int? = sessionSlot(status),
    val timerSetId: String? = null,
    val resumeRest: Boolean = false,
    val activeMonotonicMs: Long? = null,
    val bootCount: Int? = null,
    val timerMonotonicMs: Long? = null,
    val estimatedKcal: Double? = null
)

internal fun sessionSlot(status: String): Int? = when (status) {
    "DRAFT", "ACTIVE", "PAUSED" -> 1
    "ROUTINE", "FINISHED", "DISCARDED" -> null
    else -> error("지원하지 않는 운동 상태입니다.")
}

@Entity(
    foreignKeys = [
        ForeignKey(entity = Workout::class, parentColumns = ["id"], childColumns = ["workoutId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = Exercise::class, parentColumns = ["id"], childColumns = ["exerciseId"], onDelete = ForeignKey.RESTRICT)
    ],
    indices = [Index("workoutId", "position"), Index("exerciseId", "workoutId")]
)
data class WorkoutExercise(
    @PrimaryKey val id: String = newId(),
    val workoutId: String,
    val exerciseId: String,
    val nameKo: String,
    val nameEn: String = "",
    val primaryMuscle: String = "",
    val secondaryMuscle: String = "",
    val equipment: String = "",
    val weightMode: String = "external",
    val position: Int = 0,
    val groupId: String? = null,
    val restSeconds: Int? = null
)

@Entity(
    foreignKeys = [ForeignKey(entity = WorkoutExercise::class, parentColumns = ["id"], childColumns = ["instanceId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("instanceId", "position")]
)
data class WorkoutSet(
    @PrimaryKey val id: String = newId(),
    val instanceId: String,
    val position: Int = 0,
    val weightMg: Long? = null,
    val reps: Int? = null,
    val done: Boolean = false,
    val type: String = "일반",
    val grip: String = "노멀",
    val rpe: Double? = null,
    val restSeconds: Int? = null,
    val completedAt: Long? = null,
    val originalUnit: String = "kg",
    val originalWeight: String? = null,
    val plannedWeightMg: Long? = null,
    val plannedReps: Int? = null,
    val completionIntervalMs: Long? = null,
    val startedAt: Long? = null,
    val actualRestMs: Long? = null
)

@Entity(indices = [Index("date")])
data class BodyRecord(
    @PrimaryKey val id: String = newId(),
    val date: String,
    val weightKg: Double? = null,
    val fatPercent: Double? = null,
    val muscleKg: Double? = null,
    val heightCm: Double? = null,
    val bmr: Double? = null,
    val photo: String? = null,
    val deletedAt: Long? = null,
    val zoneId: String = ZoneId.systemDefault().id,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity
data class Goal(
    @PrimaryKey val id: String = newId(),
    val metric: String,
    val target: Double,
    val startDate: String,
    val endDate: String,
    val scope: String = "",
    val achievedAt: Long? = null
)

@Entity(
    foreignKeys = [ForeignKey(entity = Exercise::class, parentColumns = ["id"], childColumns = ["exerciseId"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("exerciseId","pinned")]
)
data class Note(
    @PrimaryKey val id: String = newId(),
    val exerciseId: String,
    val text: String,
    val pinned: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val deletedAt: Long? = null,
    val attachment: String? = null
)

@Entity
data class Gym(
    @PrimaryKey val id: String = newId(),
    val name: String,
    val barMg: Long = 20_000_000L,
    val plates: String = "",
    val isDefault: Boolean = false
)

@Entity
data class Setting(@PrimaryKey val key: String, val value: String)

@Entity
data class CalcResult(
    @PrimaryKey val id: String = newId(),
    val type: String,
    val inputs: String,
    val outputs: String,
    val createdAt: Long = System.currentTimeMillis(),
    val formulaVersion: Int = 1
)
