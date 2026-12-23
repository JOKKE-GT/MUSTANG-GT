package net.prototux.aare.service

import aap_protobuf.service.sensorsource.message.GearOuterClass.Gear
import net.prototux.aare.car.CarData
import net.prototux.aare.car.PERFORMANCE_FRESH_MS
import net.prototux.aare.car.ParkingBlock
import net.prototux.aare.car.parkingBlock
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

    private fun blocked(car: CarData.State, reason: ParkingBlock, at: Long = now) {
        assertEquals(reason, parkingBlock(car, at))
        assertEquals(ProjectionChoice.PARK_FIRST, choice(car, at = at))
    }

    @Test fun missingSignalsAreDifferentFromConfirmedRestrictions() {
        blocked(parked.copy(gear = null), ParkingBlock.GEAR_UNKNOWN)
        blocked(parked.copy(gear = CarData.Timed(Gear.GEAR_DRIVE.number, now)), ParkingBlock.NOT_IN_PARK)
        blocked(parked.copy(drivingStatus = null), ParkingBlock.STATUS_UNKNOWN)
        blocked(parked.copy(drivingStatus = CarData.Timed(1, now)), ParkingBlock.RESTRICTED)
        blocked(parked.copy(speed = null), ParkingBlock.SPEED_UNKNOWN)
        assertEquals(ParkingBlock.DISCONNECTED, parkingBlock(empty, now))
    }

    @Test fun speedExpiryAndInvalidSamplesNeverImplyMovementOrParking() {
        assertEquals(ProjectionChoice.USE_STOCK, choice(parked, at = now + PERFORMANCE_FRESH_MS))
        blocked(parked, ParkingBlock.SPEED_UNKNOWN, now + PERFORMANCE_FRESH_MS + 1)
        blocked(parked, ParkingBlock.SPEED_UNKNOWN, now - 1)
        for (v in listOf(Float.NaN, Float.POSITIVE_INFINITY, -1f, 121f)) {
            blocked(parked.copy(speed = CarData.Timed(CarData.Speed(v, null, null), now)), ParkingBlock.SPEED_UNKNOWN)
        }
    }

    @Test fun motionTakesPriorityOverGearInstructions() {
        val moving = parked.copy(speed = CarData.Timed(CarData.Speed(0.1f, null, null), now))
        blocked(moving, ParkingBlock.MOVING)
        blocked(moving.copy(gear = null, drivingStatus = null), ParkingBlock.MOVING)
        blocked(moving, ParkingBlock.SPEED_UNKNOWN, now + PERFORMANCE_FRESH_MS + 1)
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

    @Test fun retryRequiresExplicitlyIdleProjectionAndWirelessOptIn() {
        assertTrue(canRetryWireless(true, false, false, false, false))
        assertFalse(canRetryWireless(true, false, false, false, null))
        assertFalse(canRetryWireless(true, false, false, false, true))
        assertFalse(canRetryWireless(true, true, false, false, false))
        assertFalse(canRetryWireless(false, false, false, false, false))
        assertFalse(canRetryWireless(true, false, true, false, false))
        assertFalse(canRetryWireless(true, false, false, true, false))
    }
}
