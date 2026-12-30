package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.Project
import org.junit.Assert.assertEquals
import org.junit.Test

class LimiterTest {
    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter(Project::class.java)

    @Test fun defaultsMatchHistoricalLimiterAndRoundTrip() {
        val p = Project(id = "p", name = "Mix", createdAt = 1, modifiedAt = 2)
        assertEquals(true, p.limiterEnabled)
        assertEquals(-0.5f, p.limiterCeilingDb)
        assertEquals(70f, p.limiterReleaseMs)
        val changed = p.copy(limiterCeilingDb = -3f, limiterReleaseMs = 250f)
        val json = adapter.toJson(changed)
        val back = adapter.fromJson(json)!!
        assertEquals(-3f, back.limiterCeilingDb)
        assertEquals(250f, back.limiterReleaseMs)
        assertEquals(changed, back)
    }

    @Test fun legacyProjectsUseDefaultLimiterSettings() {
        val legacy = adapter.fromJson(
            """{"id":"p","name":"Old","createdAt":1,"modifiedAt":2,"tracks":[]}""".trimIndent(),
        )!!
        assertEquals(-0.5f, legacy.limiterCeilingDb)
        assertEquals(70f, legacy.limiterReleaseMs)
    }
}
