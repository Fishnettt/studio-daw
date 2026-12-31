package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.AutomationPoint
import com.studio.data.model.Bus
import com.studio.data.model.COMP_ATTACK_DEFAULT_MS
import com.studio.data.model.COMP_KNEE_DEFAULT_DB
import com.studio.data.model.COMP_MAKEUP_DEFAULT_DB
import com.studio.data.model.COMP_RELEASE_DEFAULT_MS
import com.studio.data.model.Project
import com.studio.data.model.automationEndMs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class BusFxTest {
    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter(Project::class.java)

    @Test fun legacyBusesDefaultToNoFx() {
        val p = adapter.fromJson(
            """{"id":"p","name":"Old","createdAt":1,"modifiedAt":2,"tracks":[],"buses":[{"id":"b1","name":"Drums","volume":0.8,"eqLowDb":2}]}""".trimIndent(),
        )!!
        val bus = p.buses.first()
        assertEquals(0f, bus.reverbSend)
        assertEquals(0f, bus.delaySend)
        assertFalse(bus.compEnabled)
        assertEquals(-18f, bus.compThresholdDb)
        assertEquals(4f, bus.compRatio)
        assertEquals(COMP_ATTACK_DEFAULT_MS, bus.compAttackMs)
        assertEquals(COMP_RELEASE_DEFAULT_MS, bus.compReleaseMs)
        assertEquals(COMP_KNEE_DEFAULT_DB, bus.compKneeDb)
        assertEquals(COMP_MAKEUP_DEFAULT_DB, bus.compMakeupDb)
        assertEquals(emptyList<AutomationPoint>(), bus.automation)
        assertEquals(emptyList<AutomationPoint>(), bus.panAutomation)
        assertEquals(emptyList<AutomationPoint>(), bus.reverbAutomation)
        assertEquals(emptyList<AutomationPoint>(), bus.delayAutomation)
    }

    @Test fun busFxRoundTrips() {
        val bus = Bus(
            id = "b1", name = "Drums", reverbSend = 0.25f, delaySend = 0.4f,
            compEnabled = true, compThresholdDb = -24f, compRatio = 6f,
            compAttackMs = 2.5f, compReleaseMs = 300f, compKneeDb = 8f, compMakeupDb = 3.5f,
            automation = listOf(AutomationPoint(0L, 1f), AutomationPoint(2000L, 0.25f)),
            panAutomation = listOf(AutomationPoint(0L, -0.5f), AutomationPoint(4000L, 0.25f)),
            reverbAutomation = listOf(AutomationPoint(1000L, 0.1f)),
            delayAutomation = listOf(AutomationPoint(1500L, 0.8f)),
        )
        val p = Project(
            id = "p", name = "Mix", createdAt = 1, modifiedAt = 2, buses = listOf(bus),
        )
        val back = adapter.fromJson(adapter.toJson(p))!!
        assertEquals(bus, back.buses.first())
        assertEquals(p, back)
    }

    @Test fun busAutomationExtendsProjectAutomationEnd() {
        val p = Project(
            id = "p", name = "Mix", createdAt = 1, modifiedAt = 2,
            buses = listOf(
                Bus(
                    id = "b1", name = "Drums",
                    automation = listOf(AutomationPoint(500L, 1f), AutomationPoint(7000L, 0.5f)),
                    panAutomation = listOf(AutomationPoint(8000L, -0.5f)),
                    reverbAutomation = listOf(AutomationPoint(6000L, 0.2f)),
                    delayAutomation = listOf(AutomationPoint(9000L, 0.5f)),
                ),
            ),
            masterAutomation = listOf(AutomationPoint(1000L, 1f)),
        )
        assertEquals(9000L, p.automationEndMs())
    }
}
