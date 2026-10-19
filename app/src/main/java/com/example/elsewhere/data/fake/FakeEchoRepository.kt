package com.example.elsewhere.data.fake

import com.example.elsewhere.data.EchoRepository
import com.example.elsewhere.domain.model.Audience
import com.example.elsewhere.domain.model.Echo
import com.example.elsewhere.domain.model.EchoDraft
import com.example.elsewhere.domain.model.EchoRadius
import com.example.elsewhere.domain.model.GeoPoint
import com.example.elsewhere.domain.model.Spot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** In-memory stand-in for the Echo backend and geofence unlocks. All content is sample data. */
@Singleton
class FakeEchoRepository @Inject constructor() : EchoRepository {

    private data class SpotSeed(val id: String, val name: String?, val location: GeoPoint)

    private data class StoredEcho(val echo: Echo, val unlocked: Boolean)

    private val spotSeeds = MutableStateFlow(SampleData.spots)
    private val stored = MutableStateFlow(SampleData.echoes.map { StoredEcho(it, unlocked = false) })

    override val spots: Flow<List<Spot>> = combine(spotSeeds, stored) { seeds, echoes ->
        seeds.mapNotNull { seed ->
            val here = echoes.filter { it.echo.spotId == seed.id && !it.echo.isMine }
            if (here.isEmpty()) return@mapNotNull null
            Spot(
                id = seed.id,
                name = seed.name,
                location = seed.location,
                sealedCount = here.count { !it.unlocked },
                unlockedCount = here.count { it.unlocked },
            )
        }
    }

    override val unlockedEchoes: Flow<List<Echo>> = stored.map { list ->
        list.filter { it.unlocked && !it.echo.isMine }.map { it.echo }
    }

    override val myEchoes: Flow<List<Echo>> = stored.map { list ->
        list.filter { it.echo.isMine }.map { it.echo }.sortedByDescending { it.createdAtMillis }
    }

    override fun spot(spotId: String): Flow<Spot?> = spots.map { list -> list.find { it.id == spotId } }

    override fun echoesAt(spotId: String): Flow<List<Echo>> = stored.map { list ->
        list.filter { it.echo.spotId == spotId && it.unlocked && !it.echo.isMine }.map { it.echo }
    }

    override suspend fun unlockSpot(spotId: String) {
        stored.update { list ->
            list.map { if (it.echo.spotId == spotId) it.copy(unlocked = true) else it }
        }
    }

    override suspend fun post(draft: EchoDraft): Echo {
        require(draft.canPost) { "Echo needs text or a photo" }
        // Until GPS is wired up, new Echoes are placed at a fixed sample point.
        val spotId = "spot-${UUID.randomUUID()}"
        val spotName = draft.spotName.trim().ifEmpty { null }
        spotSeeds.update { it + SpotSeed(spotId, spotName, SampleData.currentLocation) }
        val echo = Echo(
            id = UUID.randomUUID().toString(),
            spotId = spotId,
            spotName = spotName,
            text = draft.text.trim().ifEmpty { null },
            photoUri = draft.photoUri,
            radius = draft.radius,
            audience = draft.audience,
            createdAtMillis = System.currentTimeMillis(),
            resonateCount = 0,
            resonatedByMe = false,
            savedByMe = false,
            isMine = true,
        )
        stored.update { it + StoredEcho(echo, unlocked = true) }
        return echo
    }

    override suspend fun toggleResonate(echoId: String) = updateEcho(echoId) {
        val resonated = !it.resonatedByMe
        it.copy(resonatedByMe = resonated, resonateCount = it.resonateCount + if (resonated) 1 else -1)
    }

    override suspend fun toggleSave(echoId: String) = updateEcho(echoId) { it.copy(savedByMe = !it.savedByMe) }

    override suspend fun report(echoId: String) {
        // The real backend hides content after 3 reports; locally we hide it straight away.
        stored.update { list -> list.filterNot { it.echo.id == echoId } }
    }

    override suspend fun delete(echoId: String) {
        stored.update { list -> list.filterNot { it.echo.id == echoId && it.echo.isMine } }
    }

    private fun updateEcho(echoId: String, transform: (Echo) -> Echo) {
        stored.update { list ->
            list.map { if (it.echo.id == echoId) it.copy(echo = transform(it.echo)) else it }
        }
    }

    private object SampleData {
        val currentLocation = GeoPoint(28.5450, 77.1926)

        val spots = listOf(
            SpotSeed("spot-library", "Library steps", GeoPoint(28.5462, 77.1910)),
            SpotSeed("spot-canteen", "Canteen back gate", GeoPoint(28.5441, 77.1948)),
            SpotSeed("spot-lawn", null, GeoPoint(28.5428, 77.1902)),
            SpotSeed("spot-hostel-road", null, GeoPoint(28.5471, 77.1956)),
        )

        private const val DAY = 24 * 60 * 60 * 1000L
        private val now = System.currentTimeMillis()

        private fun sample(
            id: String,
            spot: String,
            spotName: String?,
            text: String?,
            photo: String? = null,
            resonates: Int,
            daysAgo: Int,
        ) = Echo(
            id = id,
            spotId = spot,
            spotName = spotName,
            text = text,
            photoUri = photo,
            radius = EchoRadius.Default,
            audience = Audience.Everyone,
            createdAtMillis = now - daysAgo * DAY,
            resonateCount = resonates,
            resonatedByMe = false,
            savedByMe = false,
            isMine = false,
        )

        val echoes = listOf(
            sample(
                "e1", "spot-library", "Library steps",
                "Sat here every evening of final year. The third step stays warm long after sunset.",
                photo = "sample:dusk", resonates = 42, daysAgo = 120,
            ),
            sample(
                "e2", "spot-library", "Library steps",
                "If the reading room is full, the periodicals section upstairs is always empty after 6.",
                resonates = 17, daysAgo = 30,
            ),
            sample("e3", "spot-library", "Library steps", null, photo = "sample:steps", resonates = 8, daysAgo = 4),
            sample(
                "e4", "spot-canteen", "Canteen back gate",
                "Ask for the masala chai with less sugar. Uncle makes it fresh.",
                resonates = 55, daysAgo = 200,
            ),
            sample(
                "e5", "spot-canteen", "Canteen back gate",
                "Met my best friend in this queue in first year.",
                resonates = 23, daysAgo = 60,
            ),
            sample(
                "e6", "spot-lawn", null,
                "Whoever planted the gulmohar here: thank you.",
                resonates = 31, daysAgo = 90,
            ),
            sample(
                "e7", "spot-hostel-road", null,
                "Streetlight near the gate is out. Walk with a friend after 11.",
                resonates = 12, daysAgo = 2,
            ),
        )
    }
}
