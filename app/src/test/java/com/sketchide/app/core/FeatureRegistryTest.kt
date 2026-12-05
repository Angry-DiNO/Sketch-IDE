package com.sketchide.app.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureRegistryTest {

    @Test
    fun featureIdsAreUnique() {
        val ids = FeatureRegistry.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test
    fun phasesAreWithinPlannedRange() {
        assertTrue(FeatureRegistry.all.all { it.phase in 1..8 })
    }

    @Test
    fun everyQuickActionExists() {
        FeatureRegistry.quickActionIds.forEach { assertNotNull("Missing feature $it", FeatureRegistry.byId(it)) }
        assertEquals(FeatureRegistry.quickActionIds.size, FeatureRegistry.quickActions.size)
    }

    @Test
    fun onlySettingsIsAvailableInPhaseOne() {
        val available = FeatureRegistry.all.filter { it.status == FeatureStatus.AVAILABLE }.map { it.id }
        assertEquals(listOf("settings"), available)
    }
}
