package com.example.elsewhere.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object WelcomeRoute

@Serializable
data object SplashRoute

@Serializable
data object MapRoute

@Serializable
data class SpotEchoesRoute(val spotId: String)

@Serializable
data object NearbyRoute

@Serializable
data object CreateRoute

@Serializable
data object LiveBeaconRoute

@Serializable
data object FootprintRoute

/** A replier's private chat with the owner of a nearby Beacon. */
@Serializable
data class ReplyChatRoute(val beaconId: String)

/** The Beacon owner's private chat with one replier. */
@Serializable
data class OwnerChatRoute(val guestId: String)
