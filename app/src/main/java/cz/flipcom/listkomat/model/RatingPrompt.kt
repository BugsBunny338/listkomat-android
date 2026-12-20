package cz.flipcom.listkomat.model

/**
 * When to ask for a Google Play rating: once, right after the third ticket the
 * user confirmed as sent. Three purchases means the app has worked for them,
 * and ratings are what lift the app in Play search. iOS asks at the same
 * moment (RatingPrompt.swift). Play decides whether the review card really
 * shows (it has its own quota), so asking only once keeps us clear of nagging.
 */
class RatingPrompt(private val counter: Counter) {

    /** The persisted number of sent tickets. */
    interface Counter {
        var sentTickets: Int
    }

    /** Counts one sent ticket; true when this is the send to ask after. */
    fun recordSentTicket(): Boolean {
        val count = counter.sentTickets + 1
        counter.sentTickets = count
        return count == ASK_AFTER_SENT_TICKETS
    }

    companion object {
        const val ASK_AFTER_SENT_TICKETS = 3
    }
}
