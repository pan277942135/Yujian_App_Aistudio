package com.yujian.ai.privacy

enum class LocationIntent { RECENTER, COMMIT_CURRENT, AUTO, SETTINGS }

object LocationConsent {
    fun autoEligible(source: String?, mode: LocationAutoFillMode, current: String, edited: Boolean) =
        source == "camera" && mode == LocationAutoFillMode.ENABLED && current.isBlank() && !edited

    // Runtime permission never constitutes consent to enable the owner's preference.
    fun canAsk(action: LocationIntent, mode: LocationAutoFillMode, permission: LocationPermissionSnapshot) =
        action == LocationIntent.COMMIT_CURRENT && mode == LocationAutoFillMode.UNASKED &&
            permission.canLocateNow && permission.status == LocationPermissionStatus.GRANTED_PERSISTENT_OR_SESSION

    fun choice(enable: Boolean) = if (enable) LocationAutoFillMode.ENABLED else LocationAutoFillMode.DISABLED
}
