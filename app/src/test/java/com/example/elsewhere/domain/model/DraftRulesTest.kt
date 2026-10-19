package com.example.elsewhere.domain.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftRulesTest {

    @Test
    fun `echo needs text or a photo`() {
        assertFalse(EchoDraft().canPost)
        assertFalse(EchoDraft(text = "   ").canPost)
        assertTrue(EchoDraft(text = "Hello").canPost)
        assertTrue(EchoDraft(photoUri = "content://photo").canPost)
        assertTrue(EchoDraft(text = "Hello", photoUri = "content://photo").canPost)
    }

    @Test
    fun `echo rejects text and spot names over the limits`() {
        assertFalse(EchoDraft(text = "a".repeat(EchoDraft.MAX_TEXT_LENGTH + 1)).canPost)
        assertTrue(EchoDraft(text = "a".repeat(EchoDraft.MAX_TEXT_LENGTH)).canPost)
        assertFalse(EchoDraft(text = "Hi", spotName = "a".repeat(EchoDraft.MAX_SPOT_NAME_LENGTH + 1)).canPost)
    }

    @Test
    fun `echo radius defaults to 50 m`() {
        assertTrue(EchoDraft().radius.meters == 50)
    }

    @Test
    fun `beacon needs a message within 280 characters and an allowed duration`() {
        assertFalse(BeaconDraft().canGoLive)
        assertTrue(BeaconDraft(text = "Free chai").canGoLive)
        assertFalse(BeaconDraft(text = "a".repeat(BeaconDraft.MAX_TEXT_LENGTH + 1)).canGoLive)
        assertFalse(BeaconDraft(text = "Free chai", durationMinutes = 300).canGoLive)
    }
}
