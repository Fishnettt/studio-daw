package com.studio.data.model

import com.squareup.moshi.JsonClass

const val MAX_MARKERS = 32
const val MAX_MARKER_NAME = 24

/** A named song section on the arrangement timeline (intro, verse, chorus...). */
@JsonClass(generateAdapter = false)
data class Marker(
    val id: String,
    val name: String,
    val positionMs: Long,
)

/** Trims, collapses spaces and falls back to [fallback] when the name is blank. */
fun cleanMarkerName(name: String, fallback: String = "Section"): String {
    val cleaned = name.trim().replace(Regex("\\s+"), " ").take(MAX_MARKER_NAME)
    return cleaned.ifBlank { fallback.trim().take(MAX_MARKER_NAME).ifBlank { "Section" } }
}

/** Next unused default section name ("Section 1", "Section 2", ...). */
fun nextMarkerName(markers: List<Marker>): String {
    val used = markers.map { it.name.trim().lowercase() }.toSet()
    var n = 1
    while (("section " + n).lowercase() in used) n++
    return "Section " + n
}

fun Project.sortedMarkers(): List<Marker> =
    markers.sortedWith(compareBy<Marker> { it.positionMs }.thenBy { it.name.lowercase() })

fun Project.markerById(id: String): Marker? = markers.firstOrNull { it.id == id }

fun Project.addMarker(id: String, name: String, positionMs: Long): Project {
    if (markers.size >= MAX_MARKERS || id.isBlank() || markers.any { it.id == id }) return this
    val fallback = "Section " + (markers.size + 1)
    return copy(
        markers = markers + Marker(
            id = id,
            name = cleanMarkerName(name, fallback),
            positionMs = positionMs.coerceAtLeast(0L),
        ),
    )
}

fun Project.renameMarker(id: String, name: String): Project {
    val marker = markerById(id) ?: return this
    val cleaned = cleanMarkerName(name, marker.name)
    if (cleaned == marker.name) return this
    return copy(markers = markers.map { if (it.id == id) it.copy(name = cleaned) else it })
}

fun Project.moveMarker(id: String, positionMs: Long): Project {
    val marker = markerById(id) ?: return this
    val position = positionMs.coerceAtLeast(0L)
    if (position == marker.positionMs) return this
    return copy(markers = markers.map { if (it.id == id) it.copy(positionMs = position) else it })
}

fun Project.removeMarker(id: String): Project {
    if (markers.none { it.id == id }) return this
    return copy(markers = markers.filterNot { it.id == id })
}
