package com.example.elsewhere.domain.model

/** Bluetooth reach of a Beacon. Close (~5 m) and Max (~80 m) come after the MVP. */
enum class BeaconRange(val label: String, val approxMeters: Int) {
    Room("Room", 15),
    Venue("Venue", 40),
}

// The PRD does not list the categories yet; these are placeholders to confirm.
enum class BeaconCategory(val label: String) {
    Info("Info"),
    Help("Help"),
    Event("Event"),
    LostFound("Lost & found"),
    Hangout("Hangout"),
}

/** Rough closeness shown to receivers; never an exact distance or location. */
enum class Closeness(val label: String) {
    VeryClose("Very close"),
    Nearby("Nearby"),
    InThisArea("In this area"),
}

/** What the sender is setting up before going live (BCN-1). */
data class BeaconDraft(
    val text: String = "",
    val category: BeaconCategory = BeaconCategory.Info,
    val range: BeaconRange = BeaconRange.Room,
    val durationMinutes: Int = DEFAULT_DURATION_MINUTES,
) {
    val canGoLive: Boolean
        get() = text.isNotBlank() && text.length <= MAX_TEXT_LENGTH && durationMinutes in DURATION_OPTIONS_MINUTES

    companion object {
        const val MAX_TEXT_LENGTH = 280
        const val DEFAULT_DURATION_MINUTES = 60
        val DURATION_OPTIONS_MINUTES = listOf(15, 30, 60, 120, 240)
    }
}

/** The sender's own Beacon while it is broadcasting. */
data class LiveBeacon(
    val id: String,
    val text: String,
    val category: BeaconCategory,
    val range: BeaconRange,
    val startedAtMillis: Long,
    val endsAtMillis: Long,
    val views: Int,
    val waves: Int,
)

/** A Beacon another phone is broadcasting within range (BCN-2). */
data class NearbyBeacon(
    val id: String,
    val text: String,
    val category: BeaconCategory,
    val range: BeaconRange,
    val closeness: Closeness,
    val wavedByMe: Boolean,
    /** Smoothed signal strength in dBm; shown only in debug builds for range calibration. */
    val rssi: Int? = null,
)

/** A Beacon action failed in a way the user can fix or should know about. */
class BeaconException(message: String) : Exception(message)
