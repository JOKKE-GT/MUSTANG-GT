package net.prototux.aare.car

import aap_protobuf.service.control.message.ServiceDiscoveryResponseOuterClass.ServiceDiscoveryResponse
import aap_protobuf.service.sensorsource.message.SensorBatchOuterClass.SensorBatch
import aap_protobuf.service.sensorsource.message.SensorTypeOuterClass.SensorType
import aap_protobuf.service.sensorsource.message.VehicleEnergyModelDataOuterClass.VehicleEnergyModelData
import net.prototux.aare.car.EvReadings.ChargeSource
import net.prototux.aare.car.EvReadings.Signal
import org.junit.Assert.*
import org.junit.Test

class EvReadingsTest {
    private val car = CarData.State(connected = true)
    private fun energy(wh: Int?, capacity: Int?) =
        CarData.Timed(CarData.EnergyModel(wh, capacity, null, null, null), 1)
    private fun fuel(level: Int?, km: Int?) = CarData.Timed(CarData.Fuel(level, km, null), 2)

    @Test fun anOfferIsNotAReading() {
        val noData = car.evReadings()
        assertEquals(Signal.NOT_ADVERTISED, noData.model)
        assertNull(noData.rangeKm)
        val waiting = car.copy(advertised = setOf(SensorType.SENSOR_VEHICLE_ENERGY_MODEL_DATA,
            SensorType.SENSOR_FUEL)).evReadings()
        assertEquals(Signal.WAITING, waiting.model)
        assertEquals(Signal.WAITING, waiting.fuel)
        assertNull(waiting.percent)
    }

    @Test fun measuredEnergyTakesPriorityAndRangeIsIndependent() {
        val ev = car.copy(reportedElectricOnly = true, energyModel = energy(32000, 80000), fuel = fuel(45, 202)).evReadings()
        assertEquals(40f, ev.percent!!, 0.001f)
        assertEquals(202, ev.rangeKm)
        assertEquals(ChargeSource.ENERGY_MODEL, ev.source)
        assertEquals(Signal.RECEIVED, ev.model)
        assertEquals(0, car.copy(fuel = fuel(null, 0)).evReadings().rangeKm)
    }

    @Test fun requireExplicitElectricOnlyProfileForLevelFallback() {
        for (profile in listOf(emptyList(), listOf(0), listOf(0, 10), listOf(10, 1))) {
            assertFalse(CarData.reportedElectricOnly(profile))
            val ev = car.copy(fuelTypes = CarData.fuelTypes(profile, true), fuel = fuel(75, 4)).evReadings()
            assertNull(ev.percent)
            assertEquals(4, ev.rangeKm)
        }
        assertTrue(CarData.reportedElectricOnly(listOf(10)))
        val ev = car.copy(reportedElectricOnly = true, fuel = fuel(0, null)).evReadings()
        assertEquals(0f, ev.percent!!, 0f)
        assertEquals(ChargeSource.EV_LEVEL, ev.source)
        assertNull(ev.rangeKm)
    }

    @Test fun invalidPacketsDoNotTurnIntoEmptyOrFullBatteries() {
        for (packet in listOf(energy(-1, 100), energy(101, 100), energy(0, 0))) {
            val ev = car.copy(energyModel = packet, reportedElectricOnly = true, fuel = fuel(101, -1)).evReadings()
            assertEquals(Signal.INVALID, ev.model)
            assertEquals(Signal.INVALID, ev.fuel)
            assertNull(ev.percent)
            assertNull(ev.rangeKm)
        }
        assertEquals(Signal.INCOMPLETE, car.copy(energyModel = energy(100, null)).evReadings().model)
        assertNull(car.copy(fuel = fuel(null, Int.MAX_VALUE)).evReadings().rangeKm)
    }

    @Test fun reconnectDoesNotInheritEitherReading() {
        val ended = car.copy(connected = false, energyModel = energy(10, 20), fuel = fuel(50, 20))
        assertEquals(EvReadings(), ended.evReadings())
    }

    @Test fun emptyWireValueDoesNotImplyZeroCharge() {
        try {
            CarData.discovered(ServiceDiscoveryResponse.getDefaultInstance(), forceElectric = true)
            assertFalse(CarData.state.value.reportedElectricOnly)
            fun send(level: VehicleEnergyModelData.Int32Value) {
                val info = VehicleEnergyModelData.VehicleInfo.newBuilder().setBatteryLevelWh(level)
                    .setBatteryCapacityWh(VehicleEnergyModelData.Int32Value.newBuilder().setValue(80000))
                CarData.update(SensorBatch.newBuilder().addVehicleEnergyModelData(
                    VehicleEnergyModelData.newBuilder().setVehicleInfo(info)).build())
            }
            send(VehicleEnergyModelData.Int32Value.getDefaultInstance())
            assertNull(CarData.state.value.evReadings().percent)
            send(VehicleEnergyModelData.Int32Value.newBuilder().setValue(0).build())
            assertEquals(0f, CarData.state.value.evReadings().percent!!, 0f)
        } finally {
            CarData.reset()
        }
    }
}
