package com.gymnote.app.data

import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    @Test
    fun originalCatalogHasStableDistinctIdsAndBilingualSearch() {
        assertEquals(80, Catalog.entries.size)
        assertEquals(Catalog.entries.size, Catalog.entries.map { it.sourceId }.distinct().size)
        assertTrue(Catalog.entries.all { it.nameKo.isNotBlank() && it.nameEn.isNotBlank() && it.primaryMuscle.isNotBlank() })
        val squat = Catalog.entries.single { it.id == "gymnote-back-squat" }
        assertTrue(Catalog.matches(squat, "바벨스쿼트"))
        assertTrue(Catalog.matches(squat, "BARBELL BACK squat"))
        assertTrue(Catalog.matches(squat, "백 스쿼트"))
        assertFalse(Catalog.matches(squat, "벤치"))
    }
}
