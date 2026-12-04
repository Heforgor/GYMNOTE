package com.gymnote.app.data

import android.content.Context
import androidx.room.withTransaction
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
    val instructionsEn: String,
    val instructionsKo: String
)

internal object ExerciseDataset {
    const val SIZE = 1324
    private const val PREFIX = "exercises-dataset:"
    private var cached: Map<String, DatasetEntry>? = null

    suspend fun install(context: Context, db: GymDatabase): Map<String, DatasetEntry> {
        val entries = withContext(Dispatchers.IO) { load(context) }
        db.withTransaction {
            val dao = db.dao()
            if (dao.catalogCount("gymnote:%") < Catalog.entries.size) dao.seedCatalog(Catalog.entries)
            if (dao.catalogCount("$PREFIX%") < entries.size) dao.seedCatalog(entries.values.map { it.exercise })
        }
        return entries
    }

    @Synchronized
    private fun load(context: Context): Map<String, DatasetEntry> {
        cached?.let { return it }
        val contents = context.assets.open("catalog/exercises.json").bufferedReader().use { it.readText() }
        val rows = JSONArray(contents)
        return buildMap {
            for (index in 0 until rows.length()) {
                val record = parse(rows.getJSONObject(index))
                check(put(record.exercise.id, record) == null)
            }
            check(size == SIZE)
        }.also { cached = it }
    }

    private fun parse(row: JSONObject): DatasetEntry {
        val sourceId = row.getString("id")
        val category = row.getString("category")
        val bodyPart = row.getString("bodyPart")
        val equipment = row.getString("equipment")
        val target = row.getString("target")
        val secondary = row.strings("secondaryMuscles")
        val id = PREFIX + sourceId
        val exercise = Exercise(
            id = id,
            sourceId = id,
            nameKo = row.getString("nameKo"),
            nameEn = row.getString("nameEn"),
            primaryMuscle = row.getString("targetKo"),
            secondaryMuscle = row.strings("secondaryMusclesKo").joinToString(","),
            equipment = row.getString("equipmentKo"),
            category = row.getString("categoryKo"),
            aliases = row.getString("aliases"),
            weightMode = when (equipment) {
                "body weight" -> "bodyweight"
                "assisted" -> "assisted"
                else -> "external"
            },
            createdAt = 0
        )
        return DatasetEntry(sourceId, exercise, category, bodyPart, equipment, target,
            row.getString("muscleGroup"), secondary, row.getString("instructionsEn"), row.getString("instructionsKo"))
    }

    private fun JSONObject.strings(key: String): List<String> = getJSONArray(key).let { array ->
        List(array.length()) { array.getString(it) }
    }
}
