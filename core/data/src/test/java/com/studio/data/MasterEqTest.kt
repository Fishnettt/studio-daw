package com.studio.data

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.Project
import org.junit.Assert.assertEquals
import org.junit.Test

class MasterEqTest {
    private val adapter = Moshi.Builder().add(KotlinJsonAdapterFactory()).build()
        .adapter(Project::class.java)

    @Test fun defaultsFlatAndRoundTrips() {
        val p = Project(id = "p", name = "Mix", createdAt = 1, modifiedAt = 2)
        assertEquals(0f, p.masterEqLowDb)
        assertEquals(0f, p.masterEqMidDb)
        assertEquals(0f, p.masterEqHighDb)
        val eq = p.copy(masterEqLowDb = 2.5f, masterEqMidDb = -1.5f, masterEqHighDb = 3f)
        assertEquals(eq, adapter.fromJson(adapter.toJson(eq)))
    }

    @Test fun legacyProjectsDefaultToFlatMasterEq() {
        val legacy = adapter.fromJson(
            """{"id":"p","name":"Old","createdAt":1,"modifiedAt":2,"tracks":[]}""".trimIndent(),
        )!!
        assertEquals(0f, legacy.masterEqLowDb)
        assertEquals(0f, legacy.masterEqMidDb)
        assertEquals(0f, legacy.masterEqHighDb)
    }
}
