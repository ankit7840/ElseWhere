package com.example.elsewhere.domain.model

data class GeoPoint(val latitude: Double, val longitude: Double)

/** Unlock radius an author picks for an Echo (ECH-3). */
enum class EchoRadius(val meters: Int) {
    M25(25),
    M50(50),
    M100(100),
    M250(250);

    companion object {
        val Default = M50
    }
}

/** Who can unlock an Echo (ECH-4). */
enum class Audience(val label: String) {
    Everyone("Everyone"),
    Friends("Friends"),
}

/**
 * A place that has collected Echoes. [name] is set only if a poster gave one (ECH-2).
 * Before arrival only [sealedCount] is known; content stays sealed (ECH-6).
 */
data class Spot(
    val id: String,
    val name: String?,
    val location: GeoPoint,
    val sealedCount: Int,
    val unlockedCount: Int,
)

/**
 * An anonymous thought left at a place. Has text, a photo, or both (ECH-1) and lasts
 * until its author deletes it.
 */
data class Echo(
    val id: String,
    val spotId: String,
    val spotName: String?,
    val text: String?,
    val photoUri: String?,
    val radius: EchoRadius,
    val audience: Audience,
    val createdAtMillis: Long,
    val resonateCount: Int,
    val resonatedByMe: Boolean,
    val savedByMe: Boolean,
    val isMine: Boolean,
)

/** What the composer is building; holds the posting rules from ECH-1 and ECH-2. */
data class EchoDraft(
    val text: String = "",
    val photoUri: String? = null,
    val spotName: String = "",
    val radius: EchoRadius = EchoRadius.Default,
    val audience: Audience = Audience.Everyone,
) {
    val hasContent: Boolean get() = text.isNotBlank() || photoUri != null

    val canPost: Boolean
        get() = hasContent && text.length <= MAX_TEXT_LENGTH && spotName.length <= MAX_SPOT_NAME_LENGTH

    companion object {
        const val MAX_TEXT_LENGTH = 500
        const val MAX_SPOT_NAME_LENGTH = 40
        const val MAX_PHOTO_BYTES = 1_000_000
    }
}
