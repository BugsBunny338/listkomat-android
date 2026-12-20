package cz.flipcom.listkomat

import cz.flipcom.listkomat.model.RatingPrompt
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** iOS parity (RatingPromptTests.swift): asked once, after the third sent ticket. */
class RatingPromptTest {

    private class MemoryCounter : RatingPrompt.Counter {
        override var sentTickets = 0
    }

    @Test
    fun `first two sent tickets do not ask`() {
        val prompt = RatingPrompt(MemoryCounter())
        assertFalse(prompt.recordSentTicket())
        assertFalse(prompt.recordSentTicket())
    }

    @Test
    fun `third sent ticket asks`() {
        val prompt = RatingPrompt(MemoryCounter())
        prompt.recordSentTicket()
        prompt.recordSentTicket()
        assertTrue(prompt.recordSentTicket())
    }

    @Test
    fun `asks only once`() {
        val prompt = RatingPrompt(MemoryCounter())
        repeat(3) { prompt.recordSentTicket() }
        repeat(27) { assertFalse(prompt.recordSentTicket()) }
    }

    @Test
    fun `count lives in the counter, so it survives a new instance`() {
        val counter = MemoryCounter()
        RatingPrompt(counter).recordSentTicket()
        RatingPrompt(counter).recordSentTicket()
        assertTrue(RatingPrompt(counter).recordSentTicket())
    }
}
