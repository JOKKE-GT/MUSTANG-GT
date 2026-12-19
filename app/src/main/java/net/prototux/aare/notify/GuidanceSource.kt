package net.prototux.aare.notify

internal const val WAZE_PACKAGE = "com.waze"

/**
 * Discovery of a car service is not proof Waze is guiding on this host. Prefer the
 * native trip, including one in a different navigator, over a Waze notification.
 * Other packages keep their original notification policy.
 */
internal fun usePhoneGuidance(pkg: String, hosted: Boolean, nativeRoute: Boolean): Boolean =
    if (pkg == WAZE_PACKAGE) !nativeRoute else !hosted
