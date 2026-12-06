package com.gymnote.app.training

import androidx.room.withTransaction
import com.gymnote.app.data.GymDatabase
import com.gymnote.app.data.Setting
import com.gymnote.app.data.WorkoutExercise
import org.json.JSONArray
import java.util.UUID

private const val EDGE_PREFIX = "exercise-merge:parent:"
private const val REFERENCE_PREFIX = "exercise-merge:ref:"

internal fun exerciseMergeParents(settings: List<Setting>): Map<String, String> =
    settings.filter { it.key.startsWith(EDGE_PREFIX) }.associate {
        it.key.removePrefix(EDGE_PREFIX) to it.value
    }

internal fun mergeRoot(exerciseId: String, parents: Map<String, String>): String {
    val visited = mutableSetOf<String>()
    var id = exerciseId
    while (visited.add(id)) {
        id = parents[id] ?: return id
    }
    error("병합 이력에 순환 연결이 있습니다.")
}

internal fun mergeBranch(exerciseId: String, parents: Map<String, String>): Set<String> {
    val children = parents.entries.groupBy({ it.value }, { it.key })
    val ids = linkedSetOf(exerciseId)
    val queue = ArrayDeque(ids)
    while (queue.isNotEmpty()) {
        for (child in children[queue.removeFirst()].orEmpty()) {
            check(ids.add(child)) { "병합 이력에 순환 연결이 있습니다." }
            queue.addLast(child)
        }
    }
    return ids
}

internal class ExerciseMerges(private val db: GymDatabase) {
    private val dao = db.dao()

    suspend fun merge(sourceId: String, targetId: String, media: List<Setting> = emptyList()): Int = db.withTransaction {
        require(sourceId != targetId) { "같은 운동끼리는 병합할 수 없습니다." }
        val settings = dao.mergeSettingsSnapshot()
        val parents = exerciseMergeParents(settings)
        check(sourceId !in parents && targetId !in parents) { "이미 병합된 운동입니다." }
        val source = requireNotNull(dao.exercise(sourceId)?.takeIf { it.custom && it.deletedAt == null }) {
            "병합할 커스텀 운동을 찾을 수 없습니다."
        }
        val target = requireNotNull(dao.exercise(targetId)?.takeIf { it.deletedAt == null }) {
            "연결할 기존 운동을 찾을 수 없습니다."
        }
        val count = dao.countMergeWorkouts(sourceId)
        val now = System.currentTimeMillis()
        val owners = references(settings).associateBy { it.kind to it.id }

        // Descendant references already have an owner and follow their branch through this merge.
        suspend fun own(kind: String, id: String, snapshot: List<String> = emptyList()) {
            val previous = owners[kind to id]
            if (previous != null && mergeRoot(previous.owner, parents) == sourceId) return
            val key = UUID.nameUUIDFromBytes("$kind:$id".toByteArray()).toString()
            val data = JSONArray(listOf(sourceId, kind, id) + snapshot)
            dao.save(Setting(REFERENCE_PREFIX + key, data.toString()))
        }

        for (item in dao.mergeInstances(sourceId)) {
            own("instance", item.id, listOf(item.nameKo, item.nameEn, item.primaryMuscle,
                item.secondaryMuscle, item.equipment, item.weightMode))
        }
        for (id in dao.mergeNoteIds(sourceId)) own("note", id)
        for (id in dao.mergeGoalIds(sourceId)) own("goal", id)
        for (key in dao.mergeMappingKeys(sourceId)) own("mapping", key)
        for (attachment in media) dao.save(attachment)
        dao.save(Setting(EDGE_PREFIX + sourceId, targetId))
        dao.mergeExerciseInstances(source.id, target.id, target.nameKo, target.nameEn,
            target.primaryMuscle, target.secondaryMuscle, target.equipment, target.weightMode)
        dao.mergeExerciseNotes(source.id, target.id)
        dao.mergeExerciseGoals(source.id, target.id)
        dao.mergeCsvExerciseMappings(source.id, target.id)
        if (source.favorite && !target.favorite) dao.toggleFavorite(target.id, now)
        dao.archiveCustomExercise(source.id, now)
        count
    }

    suspend fun split(sourceId: String, targetId: String) = db.withTransaction {
        val settings = dao.mergeSettingsSnapshot()
        val parents = exerciseMergeParents(settings)
        check(sourceId in parents && mergeRoot(sourceId, parents) == targetId) {
            "이미 분리되었거나 병합 대상이 바뀌었습니다."
        }
        val source = requireNotNull(dao.exercise(sourceId)?.takeIf { it.custom && it.deletedAt != null }) {
            "원래 운동 정보가 없어 분리할 수 없습니다."
        }
        val branch = mergeBranch(sourceId, parents)
        for (ref in references(settings)) {
            if (ref.owner !in branch) continue
            when (ref.kind) {
                "instance" -> dao.instance(ref.id)?.takeIf { it.exerciseId == targetId }?.let { item ->
                    dao.save(if (ref.owner == sourceId) ref.restore(item, sourceId) else item.copy(
                        exerciseId = sourceId, nameKo = source.nameKo, nameEn = source.nameEn,
                        primaryMuscle = source.primaryMuscle, secondaryMuscle = source.secondaryMuscle,
                        equipment = source.equipment, weightMode = source.weightMode,
                    ))
                }
                "note" -> dao.moveMergedNote(ref.id, targetId, sourceId)
                "goal" -> dao.moveMergedGoal(ref.id, targetId, sourceId)
                "mapping" -> dao.moveMergedMapping(ref.id, targetId, sourceId)
            }
            if (ref.owner == sourceId) dao.deleteMergeSetting(ref.key)
        }
        dao.deleteMergeSetting(EDGE_PREFIX + sourceId)
        check(dao.restoreExercise(sourceId, requireNotNull(source.deletedAt), System.currentTimeMillis()) == 1)
        for (key in mergedExerciseMediaKeys(sourceId)) dao.deleteMergeSetting(key)
    }

    suspend fun archive(id: String) = db.withTransaction {
        val parents = exerciseMergeParents(dao.mergeSettingsSnapshot())
        check(id !in parents.values) { "병합된 운동을 분리한 후 삭제할 수 있습니다." }
        dao.archiveCustomExercise(id, System.currentTimeMillis())
    }

    private fun references(settings: List<Setting>): List<Reference> =
        settings.filter { it.key.startsWith(REFERENCE_PREFIX) }.map { Reference(it) }

    private class Reference(row: Setting) {
        val key = row.key
        private val data = JSONArray(row.value)
        val owner: String = data.getString(0)
        val kind: String = data.getString(1)
        val id: String = data.getString(2)

        fun restore(item: WorkoutExercise, exerciseId: String) = item.copy(
            exerciseId = exerciseId, nameKo = data.getString(3), nameEn = data.getString(4),
            primaryMuscle = data.getString(5), secondaryMuscle = data.getString(6),
            equipment = data.getString(7), weightMode = data.getString(8),
        )
    }
}
