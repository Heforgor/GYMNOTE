package com.gymnote.app.training

/**
 * Try the opening pose first. A composite opening covers substantial, different
 * silhouette regions from two later poses. In that case prefer the earliest
 * isolated pose that still fits the opening silhouette.
 */
internal fun exerciseStartPose(masks: List<BooleanArray>): Int? {
    if (masks.isEmpty()) return null
    val opening = masks.first()
    val size = opening.count { it }
    if (size == 0) return masks.indexOfFirst { mask -> mask.any { it } }.takeIf { it >= 0 }
    val tolerance = maxOf(4, size * 8 / 100)
    val distinctMotion = maxOf(6, size * 12 / 100)
    val candidates = masks.indices.drop(1).filter { index ->
        val pose = masks[index]
        val inside = opening.indices.count { opening[it] && pose[it] }
        val outside = pose.indices.count { pose[it] && !opening[it] }
        inside >= size / 3 && size - inside >= distinctMotion && outside <= tolerance
    }
    for (a in candidates) {
        for (b in candidates) {
            if (b <= a) continue
            val first = masks[a]
            val second = masks[b]
            if (opening.indices.count { opening[it] && !first[it] && !second[it] } > tolerance) continue
            val firstOnly = opening.indices.count { opening[it] && first[it] && !second[it] }
            val secondOnly = opening.indices.count { opening[it] && !first[it] && second[it] }
            if (minOf(firstOnly, secondOnly) >= distinctMotion) return a
        }
    }
    return 0
}
