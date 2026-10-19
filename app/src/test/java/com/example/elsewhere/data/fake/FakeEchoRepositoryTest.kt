package com.example.elsewhere.data.fake

import com.example.elsewhere.domain.model.EchoDraft
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeEchoRepositoryTest {

    private val repository = FakeEchoRepository()

    @Test
    fun `spot content stays sealed until the user arrives`() = runTest {
        val spot = repository.spots.first().first()
        assertTrue(spot.sealedCount > 0)
        assertTrue(repository.echoesAt(spot.id).first().isEmpty())

        repository.unlockSpot(spot.id)

        val unlocked = repository.spots.first().first { it.id == spot.id }
        assertEquals(0, unlocked.sealedCount)
        assertEquals(spot.sealedCount, repository.echoesAt(spot.id).first().size)
    }

    @Test
    fun `blank spot name is stored as no name`() = runTest {
        val echo = repository.post(EchoDraft(text = "Hello", spotName = "  "))
        assertNull(echo.spotName)
        assertEquals(listOf(echo), repository.myEchoes.first())
    }

    @Test
    fun `resonate toggles and counts`() = runTest {
        val spot = repository.spots.first().first()
        repository.unlockSpot(spot.id)
        val echo = repository.echoesAt(spot.id).first().first()

        repository.toggleResonate(echo.id)
        val resonated = repository.echoesAt(spot.id).first().first { it.id == echo.id }
        assertTrue(resonated.resonatedByMe)
        assertEquals(echo.resonateCount + 1, resonated.resonateCount)

        repository.toggleResonate(echo.id)
        assertEquals(echo.resonateCount, repository.echoesAt(spot.id).first().first { it.id == echo.id }.resonateCount)
    }
}
