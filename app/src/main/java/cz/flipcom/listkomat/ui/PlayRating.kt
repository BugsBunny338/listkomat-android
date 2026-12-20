package cz.flipcom.listkomat.ui

import android.app.Activity
import com.google.android.play.core.review.ReviewManagerFactory

/**
 * Google Play's in-app review card (iOS: StoreKit's requestReview). The
 * rating goes to the Play Store under Google's terms; the app never sees it,
 * nor whether the card showed. Outside a Play install, or over Play's quota,
 * the flow completes without showing anything, which is fine: nothing to tell
 * the user either way.
 */
object PlayRating {
    fun request(activity: Activity) {
        val manager = ReviewManagerFactory.create(activity)
        manager.requestReviewFlow().addOnCompleteListener { task ->
            if (task.isSuccessful && !activity.isFinishing && !activity.isDestroyed) {
                manager.launchReviewFlow(activity, task.result)
            }
        }
    }
}
