package com.example.elsewhere.data

import com.example.elsewhere.domain.model.Echo
import com.example.elsewhere.domain.model.EchoDraft
import com.example.elsewhere.domain.model.Spot
import kotlinx.coroutines.flow.Flow

interface EchoRepository {
    /** Spots near the user, with sealed counts only (ECH-6). */
    val spots: Flow<List<Spot>>

    /** Echoes the user has unlocked by visiting, excluding their own. */
    val unlockedEchoes: Flow<List<Echo>>

    /** Echoes the user left. */
    val myEchoes: Flow<List<Echo>>

    fun spot(spotId: String): Flow<Spot?>

    /** Unlocked Echoes at one Spot; empty while the Spot is still sealed. */
    fun echoesAt(spotId: String): Flow<List<Echo>>

    /** Called when the user enters a Spot's unlock radius (ECH-7). */
    suspend fun unlockSpot(spotId: String)

    suspend fun post(draft: EchoDraft): Echo

    suspend fun toggleResonate(echoId: String)

    suspend fun toggleSave(echoId: String)

    suspend fun report(echoId: String)

    suspend fun delete(echoId: String)
}
