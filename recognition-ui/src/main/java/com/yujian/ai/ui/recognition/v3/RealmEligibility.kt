package com.yujian.ai.ui.recognition.v3

/** Historical review signals remain diagnostic only. Neither signal can authorize unsafe pixels. */
internal data class RealmEligibility(val verified: Boolean, val complete: Boolean, val archiveAllowed: Boolean) {
    val display get() = verified
    val legacy get() = complete && archiveAllowed
}
