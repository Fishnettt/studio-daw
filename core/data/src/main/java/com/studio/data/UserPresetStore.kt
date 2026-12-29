package com.studio.data

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import com.studio.data.model.TrackPreset
import com.studio.data.model.deleteUserPreset
import com.studio.data.model.upsertUserPreset
import java.io.File

@JsonClass(generateAdapter = false)
private data class UserPresetFile(val presets: List<TrackPreset> = emptyList())

/**
 * Local-only storage for user channel-strip presets: one small JSON file next
 * to the projects folder. A missing or unreadable file behaves like an empty
 * list so a corrupt preset file can never block the mixer.
 */
class UserPresetStore(private val file: File) {
    private val adapter = Moshi.Builder()
        .add(KotlinJsonAdapterFactory())
        .build()
        .adapter(UserPresetFile::class.java)

    @Synchronized
    fun list(): List<TrackPreset> {
        if (!file.exists()) return emptyList()
        return try {
            adapter.fromJson(file.readText())?.presets ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Synchronized
    fun save(preset: TrackPreset): List<TrackPreset> {
        val next = upsertUserPreset(list(), preset)
        write(next)
        return next
    }

    @Synchronized
    fun delete(name: String): List<TrackPreset> {
        val next = deleteUserPreset(list(), name)
        write(next)
        return next
    }

    private fun write(presets: List<TrackPreset>) {
        file.parentFile?.mkdirs()
        val json = adapter.toJson(UserPresetFile(presets))
        val tmp = File(file.parentFile, file.name + ".tmp")
        try {
            tmp.writeText(json)
            if (file.exists()) file.delete()
            if (!tmp.renameTo(file)) {
                file.writeText(json)
                tmp.delete()
            }
        } catch (e: Exception) {
            tmp.delete()
        }
    }
}
