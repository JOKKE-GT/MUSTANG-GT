package net.prototux.aare.car

import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.sensorsource.message.CompassDataOuterClass.CompassData
import aap_protobuf.service.sensorsource.message.DrivingStatusDataOuterClass.DrivingStatusData
import aap_protobuf.service.sensorsource.message.GearDataOuterClass.GearData
import aap_protobuf.service.sensorsource.message.LocationDataOuterClass.LocationData
import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import aap_protobuf.service.sensorsource.message.SpeedDataOuterClass.SpeedData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class CarDataTest {

    @Test
    fun energyModelChargeIsStoredOverCapacity() {
        assertEquals(50f, CarData.EnergyModel(30_000, 60_000, null, null, null).batteryPercent!!, 0.01f)
        assertNull(CarData.EnergyModel(30_000, null, null, null, null).batteryPercent)
        assertNull(CarData.EnergyModel(30_000, 0, null, null, null).batteryPercent)
    }

    @Test
    fun presenceAndUnitsOfAltitudeAndOrientation() {
        try {
            CarData.discovered(ServiceDiscoveryResponse.getDefaultInstance())
            CarData.update(SensorBatch.newBuilder()
                .addCompassData(CompassData.newBuilder().setPitchE6(-3_000_000))
                .addLocationData(LocationData.newBuilder().setLatitudeE7(510_000_000)
                    .setLongitudeE7(40_000_000).setAltitudeE2(12_345))
                .build())
            val latest = CarData.state.value
            assertNull(latest.compass!!.value.bearingDeg)
            assertEquals(-3f, latest.compass.value.pitchDeg!!, 0f)
            assertNull(latest.compass.value.rollDeg)
            assertEquals(123.45f, latest.altitudeMeters!!.value, 0.001f)
            CarData.update(SensorBatch.newBuilder()
                .addLocationData(LocationData.newBuilder().setAltitudeE2(2000))
                .addDrivingStatusData(DrivingStatusData.getDefaultInstance())
                .addGearData(GearData.getDefaultInstance())
                .addSpeedData(SpeedData.newBuilder().setCruiseEngaged(true))
                .build())
            val partial = CarData.state.value
            assertNull(partial.altitudeMeters)
            assertNull(partial.drivingStatus)
            assertNull(partial.gear)
            assertNull(partial.speed)
        } finally {
            CarData.reset()
        }
    }

    @Test
    fun oldSessionCannotInjectSamplesAfterReconnect() {
        val previous = Any()
        val current = Any()
        val discovery = ServiceDiscoveryResponse.getDefaultInstance()
        try {
            CarData.discovered(discovery, owner = previous)
            val previousId = CarData.state.value.connectionId
            CarData.discovered(discovery, owner = current)
            val batch = SensorBatch.newBuilder().addSpeedData(SpeedData.newBuilder().setSpeedE3(1000)).build()
            assertTrue(CarData.update(batch, owner = previous).isEmpty())
            assertNull(CarData.state.value.speed)
            assertTrue(CarData.state.value.connectionId > previousId)
            CarData.update(batch, owner = current)
            assertEquals(1f, CarData.state.value.speed!!.value.metersPerSecond, 0f)
        } finally {
            CarData.reset()
        }
    }
}
