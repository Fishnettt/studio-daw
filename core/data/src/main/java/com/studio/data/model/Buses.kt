package com.studio.data.model

import com.squareup.moshi.JsonClass

/** A submix bus: group tracks into it, then shape them with one fader, pan and EQ. */
@JsonClass(generateAdapter = false)
data class Bus(
    val id: String,
    val name: String = "Bus",
    val volume: Float = 1f,
    val pan: Float = 0f,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val eqLowDb: Float = 0f,
    val eqMidDb: Float = 0f,
    val eqHighDb: Float = 0f,
)

const val MAX_BUSES = 4
const val MAX_BUS_NAME = 20

fun cleanBusName(raw: String): String = raw.trim().take(MAX_BUS_NAME)

/** Picks the next free default name ("Bus 1", "Bus 2", ...). */
fun defaultBusName(existing: List<Bus>): String {
    for (n in 1..99) {
        val candidate = "Bus $n"
        if (existing.none { it.name.equals(candidate, ignoreCase = true) }) return candidate
    }
    return "Bus"
}

/** 0-based bus index for this track, or -1 when it goes straight to Master. */
fun Project.busIndexFor(track: Track): Int {
    val id = track.busId ?: return -1
    return buses.indexOfFirst { it.id == id }
}

/** Routes a track to a bus id (null = Master). Unknown ids and bad indices are ignored. */
fun Project.withTrackBus(trackIndex: Int, busId: String?): Project {
    val track = tracks.getOrNull(trackIndex) ?: return this
    if (busId != null && buses.none { it.id == busId }) return this
    if (track.busId == busId) return this
    return copy(
        tracks = tracks.mapIndexed { i, t ->
            if (i == trackIndex) t.copy(busId = busId) else t
        },
    )
}

/** Adds a bus unless the limit is reached or the id already exists. */
fun Project.addBus(bus: Bus): Project {
    if (buses.size >= MAX_BUSES || buses.any { it.id == bus.id }) return this
    return copy(buses = buses + bus)
}

/** Renames a bus by index; blank names are ignored and long names are capped. */
fun Project.renameBus(index: Int, rawName: String): Project {
    if (index !in buses.indices) return this
    val clean = cleanBusName(rawName)
    if (clean.isEmpty()) return this
    return copy(
        buses = buses.mapIndexed { i, bus ->
            if (i == index) bus.copy(name = clean) else bus
        },
    )
}

/** Index of the bus the beat is routed to, or -1 when the beat goes straight to Master. */
fun Project.busIndexForBeat(): Int {
    val id = beat.busId ?: return -1
    return buses.indexOfFirst { it.id == id }
}

/** Routes the beat to [busId], or to Master when null; unknown ids are ignored. */
fun Project.withBeatBus(busId: String?): Project {
    if (busId != null && buses.none { it.id == busId }) return this
    if (beat.busId == busId) return this
    return copy(beat = beat.copy(busId = busId))
}

/** Removes a bus and sends its tracks and beat back to Master; other routing is untouched. */
fun Project.removeBusAt(index: Int): Project {
    if (index !in buses.indices) return this
    val removed = buses[index]
    return copy(
        buses = buses.filterIndexed { i, _ -> i != index },
        tracks = tracks.map { if (it.busId == removed.id) it.copy(busId = null) else it },
        beat = if (beat.busId == removed.id) beat.copy(busId = null) else beat,
    )
}

/** Applies a transform to the bus with this id, if it exists. */
fun Project.updateBus(busId: String, transform: (Bus) -> Bus): Project {
    if (buses.none { it.id == busId }) return this
    return copy(buses = buses.map { if (it.id == busId) transform(it) else it })
}
