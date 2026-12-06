package com.gymnote.app.data

import androidx.room.withTransaction

// Verified against the source's equipment, setup, mechanics and target metadata.
internal val catalogDuplicateSources = mapOf(
    "gymnote-bench-press" to "exercises-dataset:0025",
    "gymnote-barbell-row" to "exercises-dataset:0027",
    "gymnote-deadlift" to "exercises-dataset:0032",
    "gymnote-front-squat" to "exercises-dataset:0042",
    "gymnote-back-squat" to "exercises-dataset:0043",
    "gymnote-incline-bench" to "exercises-dataset:0047",
    "gymnote-lat-pulldown" to "exercises-dataset:0150",
    "gymnote-dumbbell-bench" to "exercises-dataset:0289",
    "gymnote-dumbbell-row" to "exercises-dataset:0292",
    "gymnote-dumbbell-fly" to "exercises-dataset:0308",
    "gymnote-lateral-raise" to "exercises-dataset:0334",
    "gymnote-leg-extension" to "exercises-dataset:0585",
    "gymnote-lying-leg-curl" to "exercises-dataset:0586",
    "gymnote-seated-leg-curl" to "exercises-dataset:0599",
    "gymnote-machine-shoulder-press" to "exercises-dataset:0603",
    "gymnote-pull-up" to "exercises-dataset:0652",
    "gymnote-push-up" to "exercises-dataset:0662",
    "gymnote-cable-curl" to "exercises-dataset:0868",
    "gymnote-chin-up" to "exercises-dataset:1326",
    "gymnote-barbell-curl" to "exercises-dataset:0031",
    "gymnote-cable-lateral-raise" to "exercises-dataset:0178",
    "gymnote-front-raise" to "exercises-dataset:0310",
    "gymnote-triceps-kickback" to "exercises-dataset:0333",
    "gymnote-dumbbell-lunge" to "exercises-dataset:0336",
    "gymnote-rear-delt-fly" to "exercises-dataset:0383",
    "gymnote-shrug" to "exercises-dataset:0406",
    "gymnote-step-up" to "exercises-dataset:0431",
    "gymnote-hanging-leg-raise" to "exercises-dataset:0472",
    "gymnote-kettlebell-swing" to "exercises-dataset:0549",
    "gymnote-smith-squat" to "exercises-dataset:0770",
    "gymnote-ab-wheel" to "exercises-dataset:0857",
    "gymnote-cable-row" to "exercises-dataset:0861",
    "gymnote-reverse-crunch" to "exercises-dataset:0872",
    "gymnote-dumbbell-rdl" to "exercises-dataset:1459",
    "exercises-dataset:2189" to "exercises-dataset:2188",
    "exercises-dataset:1371" to "exercises-dataset:0088",
    "exercises-dataset:1731" to "exercises-dataset:0296",
    "exercises-dataset:1680" to "exercises-dataset:0422",
    "exercises-dataset:1628" to "exercises-dataset:0454",
    "exercises-dataset:0577" to "exercises-dataset:0576",
    "exercises-dataset:0656" to "exercises-dataset:0655",
    "exercises-dataset:1394" to "exercises-dataset:0763",
)

internal fun canonicalExerciseId(id: String): String = catalogDuplicateSources[id] ?: id

internal suspend fun GymDatabase.reconcileCatalogDuplicates() = withTransaction {
    val dao = dao()
    for ((oldId, canonicalId) in catalogDuplicateSources) {
        val source = dao.exercise(oldId)?.takeIf { !it.custom && it.deletedAt == null } ?: continue
        val target = dao.exercise(canonicalId) ?: if (oldId.startsWith("gymnote-")) continue else source.copy(
            id = canonicalId, sourceId = canonicalId, favorite = false,
        ).also { dao.save(it) }
        if (target.custom || target.deletedAt != null) continue
        dao.repointCatalogInstances(oldId, canonicalId)
        dao.mergeExerciseNotes(oldId, canonicalId)
        dao.mergeExerciseGoals(oldId, canonicalId)
        dao.mergeCsvExerciseMappings(oldId, canonicalId)
        dao.repointCatalogSettings(oldId, canonicalId)
        if (source.favorite && !target.favorite) dao.save(target.copy(favorite = true))
        dao.save(source.copy(favorite = false, deletedAt = System.currentTimeMillis()))
    }
}
