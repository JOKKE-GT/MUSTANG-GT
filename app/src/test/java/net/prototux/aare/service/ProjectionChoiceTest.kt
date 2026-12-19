package net.prototux.aare.service

import aap_protobuf.service.sensorsource.message.GearOuterClass.Gear
import net.prototux.aare.car.CarData
import net.prototux.aare.car.PERFORMANCE_FRESH_MS
import net.prototux.aare.setup.ShizukuSetup.AndroidAutoState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectionChoiceTest {
    private val now = 15_000L
    private val empty = CarData.State()
    private val parked = CarData.State(
        connected = true,
        connectionId = 4,
        speed = CarData.Timed(CarData.Speed(0f, null, null), now),
        gear = CarData.Timed(Gear.GEAR_PARK.number, now - 7_000),
        drivingStatus = CarData.Timed(0, now - 7_000),
    )
    private fun choice(
        car: CarData.State = empty,
        session: Boolean = car.connected,
        paused: Boolean = false,
        stock: AndroidAutoState = AndroidAutoState.ENABLED,
        other: Boolean? = false,
        at: Long = now,
        running: Boolean = session,
    ) = projectionChoice(paused, ProjectionService.State(running = running, connected = session), car, stock, other, at)

    @Test fun anIdlePhoneOrParkedMustangCanYieldWithoutElevatedPermissions() {
        assertEquals(ProjectionChoice.USE_STOCK, choice())
        assertEquals(ProjectionChoice.USE_STOCK, choice(parked))
        assertEquals(ProjectionChoice.USE_MUSTANG, choice(paused = true))
    }

    @Test fun refuseToInterruptUnverifiedOrMovingSessions() {
        for (car in listOf(
            parked.copy(speed = null), parked.copy(gear = null), parked.copy(drivingStatus = null),
            parked.copy(speed = CarData.Timed(CarData.Speed(0.1f, null, null), now)),
            parked.copy(gear = CarData.Timed(Gear.GEAR_DRIVE.number, now)),
            parked.copy(drivingStatus = CarData.Timed(1, now)),
        )) assertEquals(ProjectionChoice.PARK_FIRST, choice(car))
        assertEquals(ProjectionChoice.PARK_FIRST, choice(parked, at = now + PERFORMANCE_FRESH_MS + 1))
        assertEquals(ProjectionChoice.PARK_FIRST, choice(parked, at = now - 1))
    }

    @Test fun waitForDiscoveryAndTeardown() {
        assertEquals(ProjectionChoice.WAIT_FOR_STOP, choice(session = true))
        assertEquals(ProjectionChoice.WAIT_FOR_STOP, choice(parked, session = false))
        assertEquals(ProjectionChoice.WAIT_FOR_STOP, choice(paused = true, running = true))
    }

    @Test fun doNotCompeteWithAnActiveOrUnverifiedStockConnection() {
        assertEquals(ProjectionChoice.LEAVE_STOCK_FIRST, choice(paused = true, other = true))
        assertEquals(ProjectionChoice.CHECKING, choice(paused = true, other = null))
    }

    @Test fun doNotGiveUpMustangForAnUnavailableTarget() {
        assertEquals(ProjectionChoice.ENABLE_STOCK, choice(stock = AndroidAutoState.DISABLED))
        assertEquals(ProjectionChoice.STOCK_MISSING, choice(stock = AndroidAutoState.NOT_INSTALLED))
        assertEquals(ProjectionChoice.USE_MUSTANG, choice(paused = true, stock = AndroidAutoState.DISABLED))
    }

    @Test fun wirelessRequiresBothTheSavedPreferenceAndMustangMode() {
        assertFalse(canStartMustangWireless(wireless = true, paused = true))
        assertFalse(canStartMustangWireless(wireless = false, paused = true))
        assertFalse(canStartMustangWireless(wireless = false, paused = false))
        assertTrue(canStartMustangWireless(wireless = true, paused = false))
    }
}
