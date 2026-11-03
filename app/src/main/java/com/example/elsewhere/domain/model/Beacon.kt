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
    /** Private chats with people who replied, newest activity first. */
    val chats: List<BeaconChat> = emptyList(),
)

/** One line in a private Beacon chat. [fromMe] is relative to the phone showing it. */
data class ChatMessage(
    /** The owner's number for the line; 0 while it is still pending. */
    val seq: Int,
    val text: String,
    val fromMe: Boolean,
    /** Set while the line is saved on this phone, waiting to reach the Beacon owner. */
    val pendingId: Int? = null,
) {
    val isPending: Boolean get() = pendingId != null

    /** Unique list key; pending and delivered lines are numbered separately. */
    val key: String get() = if (pendingId != null) "pending-$pendingId" else "seq-$seq"

    companion object {
        // 150 UTF-16 units are at most 450 bytes of UTF-8, so a reply fits one 512-byte value.
        const val MAX_TEXT_LENGTH = 150
    }
}

/** The Beacon owner's side of a private chat with one anonymous replier. */
data class BeaconChat(
    val guestId: String,
    /** "Guest 1", "Guest 2"… in the order they first replied. */
    val label: String,
    val messages: List<ChatMessage>,
    val unread: Int,
    /** When the replier's connection dropped for good; null while they're within range. */
    val outOfRangeSinceMillis: Long? = null,
) {
    val inRange: Boolean get() = outOfRangeSinceMillis == null
}

enum class ChatStatus {
    Connecting,
    Connected,
    OutOfRange,

    /** Left by the replier, or given up after the Beacon was out of range for a while. */
    Closed,
}

/** Something the other person in a chat did, used for notifications. */
sealed interface ChatEvent {

    /** For the owner: a replier wrote on the live Beacon. */
    data class FromGuest(val guestId: String, val label: String, val text: String) : ChatEvent

    /** For a replier: the owner of a nearby Beacon answered. */
    data class FromOwner(val beaconId: String, val text: String) : ChatEvent

    /** For the owner: a replier went out of range (or closed the chat), or came back. */
    data class GuestRange(val guestId: String, val label: String, val inRange: Boolean) : ChatEvent

    /** For a replier: the Beacon owner went out of range (or the Beacon ended), or came back. */
    data class OwnerRange(val beaconId: String, val inRange: Boolean) : ChatEvent
}

/** A replier's side of their private chat with a nearby Beacon's owner. */
data class ReplyChat(
    val status: ChatStatus = ChatStatus.Connecting,
    val messages: List<ChatMessage> = emptyList(),
    /** When the link to the owner dropped for good; null while connected or never connected. */
    val ownerOutOfRangeSinceMillis: Long? = null,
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
