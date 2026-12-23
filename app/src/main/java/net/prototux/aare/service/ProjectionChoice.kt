package net.prototux.aare.service

import net.prototux.aare.car.CarData
import net.prototux.aare.car.performanceAccessible
import net.prototux.aare.setup.ShizukuSetup.AndroidAutoState

/** Phone-side preference for the next projection. Never stop another app's active session. */
internal enum class ProjectionChoice {
    PARK_FIRST, WAIT_FOR_STOP, LEAVE_STOCK_FIRST, CHECKING, ENABLE_STOCK, STOCK_MISSING,
    USE_STOCK, USE_MUSTANG,
}

internal fun projectionChoice(
    paused: Boolean,
    service: ProjectionService.State,
    car: CarData.State,
    stock: AndroidAutoState,
    otherProjection: Boolean?,
    now: Long,
): ProjectionChoice {
    if (paused) return when {
        service.running || service.connected || car.connected -> ProjectionChoice.WAIT_FOR_STOP
        otherProjection == true -> ProjectionChoice.LEAVE_STOCK_FIRST
        otherProjection == null && stock == AndroidAutoState.ENABLED -> ProjectionChoice.CHECKING
        else -> ProjectionChoice.USE_MUSTANG
    }
    // A missing/torn-down car snapshot during a handshake is not evidence of parking.
    if (service.connected != car.connected) return ProjectionChoice.WAIT_FOR_STOP
    if (service.connected && !performanceAccessible(car, preview = false, restricted = false, now = now)) {
        return ProjectionChoice.PARK_FIRST
    }
    return when (stock) {
        AndroidAutoState.NOT_INSTALLED -> ProjectionChoice.STOCK_MISSING
        AndroidAutoState.DISABLED -> ProjectionChoice.ENABLE_STOCK
        AndroidAutoState.ENABLED -> ProjectionChoice.USE_STOCK
    }
}

internal fun canStartMustangWireless(wireless: Boolean, paused: Boolean) = wireless && !paused

internal fun canRetryWireless(
    wireless: Boolean, paused: Boolean, serviceConnected: Boolean,
    carConnected: Boolean, otherProjection: Boolean?,
) = canStartMustangWireless(wireless, paused) && !serviceConnected &&
    !carConnected && otherProjection == false
