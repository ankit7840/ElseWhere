package com.example.elsewhere.ui.navigation

import kotlinx.serialization.Serializable

@Serializable
data object WelcomeRoute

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
