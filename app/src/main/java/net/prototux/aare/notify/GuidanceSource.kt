package net.prototux.aare.notify

internal const val WAZE_PACKAGE = "com.waze"

internal const val MAPS_PACKAGE = "com.google.android.apps.maps"

internal fun isPhoneNavigator(pkg: String) = pkg == WAZE_PACKAGE || pkg == MAPS_PACKAGE

// A listed service is not proof of an active route.
internal fun usePhoneGuidance(pkg: String, hosted: Boolean, nativeRoute: Boolean): Boolean =
    if (isPhoneNavigator(pkg)) !nativeRoute else !hosted

internal fun phoneRouteUrl(pkg: String, address: String): String? {
    val query = address.trim().takeIf { it.isNotEmpty() } ?: return null
    val encoded = java.net.URLEncoder.encode(query, "UTF-8").replace("+", "%20")
    return when (pkg) {
        WAZE_PACKAGE -> "https://waze.com/ul?q=$encoded&navigate=yes"
        MAPS_PACKAGE -> "https://www.google.com/maps/dir/?api=1&travelmode=driving&dir_action=navigate&destination=$encoded"
        else -> null
    }
}
