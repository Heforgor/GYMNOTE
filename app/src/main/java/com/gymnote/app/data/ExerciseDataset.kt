package com.gymnote.app.data

import android.content.Context
import androidx.room.withTransaction
import com.gymnote.app.transfer.relinkReviewedCsvExercises
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

internal val Exercise.isLegacyCatalog: Boolean get() = sourceId?.startsWith("gymnote:") == true
internal val Exercise.isCardio: Boolean get() = category == "유산소"

internal data class DatasetEntry(
    val sourceId: String,
    val exercise: Exercise,
    val category: String,
    val bodyPart: String,
    val equipment: String,
    val target: String,
    val muscleGroup: String,
    val secondaryMuscles: List<String>,
    val filterMuscles: String,
    val instructionsEn: String,
    val instructionsKo: String
)

internal object ExerciseDataset {
    const val SIZE = 1324
    private const val PREFIX = "exercises-dataset:"
    private const val LABEL_REVISION_KEY = "catalogLabelRevision"
    private const val LABEL_REVISION = "6"
    private var cached: Map<String, DatasetEntry>? = null

    suspend fun refreshOnLaunch(context: Context, db: GymDatabase) {
        if (db.dao().setting(LABEL_REVISION_KEY) != LABEL_REVISION) install(context, db)
        else db.reconcileCatalogDuplicates()
    }

    suspend fun install(context: Context, db: GymDatabase): Map<String, DatasetEntry> {
        val entries = withContext(Dispatchers.IO) { load(context) }
        db.withTransaction {
            val dao = db.dao()
            if (dao.catalogCount("gymnote:%") < Catalog.entries.size) dao.seedCatalog(Catalog.entries)
            if (dao.catalogCount("$PREFIX%") < SIZE) {
                dao.seedCatalog(entries.values.map { it.exercise }.filter { it.id.startsWith(PREFIX) })
            }
            val reviewed = reviewedExercises.map { entries.getValue(it.id).exercise }
            // Insert by stable ID even when an older installation already has the expected upstream count.
            dao.seedCatalog(reviewed)
            if (dao.setting(LABEL_REVISION_KEY) != LABEL_REVISION) {
                for (row in Catalog.entries.asSequence() + entries.values.asSequence().map { it.exercise }) {
                    dao.updateCatalogLabels(row.id, requireNotNull(row.sourceId), row.nameKo, row.aliases)
                }
                for (row in reviewed) {
                    dao.updateReviewedExercise(row.id, requireNotNull(row.sourceId), row.category, row.equipment,
                        row.primaryMuscle, row.secondaryMuscle, row.weightMode)
                }
                dao.save(Setting(LABEL_REVISION_KEY, LABEL_REVISION))
            }
            db.reconcileCatalogDuplicates()
            relinkReviewedCsvExercises(db)
        }
        return entries
    }

    @Synchronized
    private fun load(context: Context): Map<String, DatasetEntry> {
        cached?.let { return it }
        val contents = context.assets.open("catalog/exercises.json").bufferedReader().use { it.readText() }
        val rows = JSONArray(contents)
        val reviewed = JSONArray(context.assets.open("catalog/reviewed-exercises.json").bufferedReader().use { it.readText() })
        val focus = context.assets.open("catalog/muscle-focus.tsv").bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() && !it.startsWith('#') }.associate { line ->
                val (id, title, muscles) = line.split('|')
                id to (title to muscles)
            }
        }
        return buildMap {
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                val override = focus[row.getString("id")]
                check(override == null || override.first == row.getString("nameEn"))
                val record = parse(row, override?.second)
                check(put(record.exercise.id, record) == null)
            }
            check(size == SIZE)
            val reviewedIds = buildSet {
                for (index in 0 until reviewed.length()) {
                    val row = reviewed.getJSONObject(index)
                    val entry = parse(row, row.getString("targetKo"))
                    check(add(entry.exercise.id))
                    put(entry.exercise.id, entry)
                }
            }
            check(reviewedIds == reviewedExercises.mapTo(mutableSetOf()) { it.id })
            for ((alias, id) in reviewedExistingAliases) {
                val entry = getValue(id)
                val names = listOf(entry.exercise.aliases, alias).filter(String::isNotBlank).joinToString("; ")
                put(id, entry.copy(exercise = entry.exercise.copy(aliases = names)))
            }
        }.also { cached = it }
    }

    private fun parse(row: JSONObject, filterOverride: String?): DatasetEntry {
        val sourceId = row.getString("id")
        val category = row.getString("category")
        val bodyPart = row.getString("bodyPart")
        val equipment = row.getString("equipment")
        val target = row.getString("target")
        val secondary = row.strings("secondaryMuscles")
        val id = row.optString("registeredId").ifBlank { PREFIX + sourceId }
        val exercise = Exercise(
            id = id,
            sourceId = row.optString("sourceId").ifBlank { id },
            nameKo = row.getString("nameKo"),
            nameEn = row.getString("nameEn"),
            primaryMuscle = row.getString("targetKo"),
            secondaryMuscle = row.strings("secondaryMusclesKo").joinToString(","),
            equipment = row.getString("equipmentKo"),
            category = row.getString("categoryKo"),
            aliases = row.getString("aliases"),
            weightMode = row.optString("weightMode").ifBlank { when (equipment) {
                "body weight" -> "bodyweight"
                "assisted" -> "assisted"
                else -> "external"
            } },
            createdAt = 0
        )
        return DatasetEntry(sourceId, exercise, category, bodyPart, equipment, target,
            row.getString("muscleGroup"), secondary, filterOverride ?: exercise.primaryMuscle,
            row.getString("instructionsEn"), row.getString("instructionsKo"))
    }

    private fun JSONObject.strings(key: String): List<String> = getJSONArray(key).let { array ->
        List(array.length()) { array.getString(it) }
    }
}
