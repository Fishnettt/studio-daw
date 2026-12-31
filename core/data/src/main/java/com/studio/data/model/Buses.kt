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
    val reverbSend: Float = 0f,
    val delaySend: Float = 0f,
    val compEnabled: Boolean = false,
    val compThresholdDb: Float = -18f,
    val compRatio: Float = 4f,
    val compAttackMs: Float = COMP_ATTACK_DEFAULT_MS,
    val compReleaseMs: Float = COMP_RELEASE_DEFAULT_MS,
    val compKneeDb: Float = COMP_KNEE_DEFAULT_DB,
    val compMakeupDb: Float = COMP_MAKEUP_DEFAULT_DB,
    /** Fader-ride volume automation (0..1.5); empty = the bus fader value. */
    val automation: List<AutomationPoint> = emptyList(),
    /** Pan automation (-1..1); empty = the bus pan value. */
    val panAutomation: List<AutomationPoint> = emptyList(),
    /** Reverb-send automation (0..1); empty = the bus reverb send. */
    val reverbAutomation: List<AutomationPoint> = emptyList(),
    /** Delay-send automation (0..1); empty = the bus delay send. */
    val delayAutomation: List<AutomationPoint> = emptyList(),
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

/** Resolved per-drum output route: -1 follows the Beat strip/bus, 0 = direct Master, 1.. = bus index + 1. */
fun Project.busIndexForBeatSound(sound: Int): Int {
    val route = beat.soundBusRoute(sound)
    if (route.isEmpty()) return -1
    if (route == SOUND_BUS_MASTER) return 0
    val idx = buses.indexOfFirst { it.id == route }
    return if (idx >= 0) idx + 1 else 0
}

/** Routes one drum: "" follows the Beat strip, SOUND_BUS_MASTER = direct Master, else an existing bus id. */
fun Project.withBeatSoundBus(sound: Int, route: String): Project {
    if (sound !in 0 until BEAT_SOUNDS) return this
    val clean = when {
        route.isEmpty() -> SOUND_BUS_FOLLOW
        route == SOUND_BUS_MASTER -> SOUND_BUS_MASTER
        buses.any { it.id == route } -> route
        else -> return this
    }
    if (beat.soundBusRoute(sound) == clean) return this
    return copy(beat = beat.withSoundBusRoute(sound, clean))
}

/** Removes a bus and sends its tracks, beat and per-drum routes back to Master/follow; other routing is untouched. */
fun Project.removeBusAt(index: Int): Project {
    if (index !in buses.indices) return this
    val removed = buses[index]
    val updatedBeat = beat.copy(
        busId = if (beat.busId == removed.id) null else beat.busId,
        soundBusIds = if (beat.soundBusIds.any { it == removed.id }) {
            List(BEAT_SOUNDS) { snd ->
                if (beat.soundBusRoute(snd) == removed.id) SOUND_BUS_FOLLOW
                else beat.soundBusRoute(snd)
            }
        } else {
            beat.soundBusIds
        },
    )
    return copy(
        buses = buses.filterIndexed { i, _ -> i != index },
        tracks = tracks.map { if (it.busId == removed.id) it.copy(busId = null) else it },
        beat = updatedBeat,
    )
}

/** Applies a transform to the bus with this id, if it exists. */
fun Project.updateBus(busId: String, transform: (Bus) -> Bus): Project {
    if (buses.none { it.id == busId }) return this
    return copy(buses = buses.map { if (it.id == busId) transform(it) else it })
}
