package net.prototux.aare.car

import aap_protobuf.service.sensorsource.message.SensorTypeOuterClass.SensorType

/** AAP only. Do not mix the 12 V diagnostic channel, the phone or a simulated trip into EV data. */
internal data class EvReadings(
    val percent: Float? = null,
    val rangeKm: Int? = null,
    val model: Signal = Signal.DISCONNECTED,
    val fuel: Signal = Signal.DISCONNECTED,
    val source: ChargeSource? = null,
) {
    enum class Signal { DISCONNECTED, NOT_ADVERTISED, WAITING, INCOMPLETE, INVALID, RECEIVED }
    enum class ChargeSource { ENERGY_MODEL, EV_LEVEL }
}

internal fun CarData.State.evReadings(): EvReadings {
    if (!connected) return EvReadings()
    val energy = energyModel?.value
    val level = fuel?.value
    val fromWh = energy?.batteryPercent
    val direct = level?.levelPercent?.takeIf { reportedElectricOnly && it in 0..100 }
    val range = level?.rangeKm?.takeIf { it >= 0 && it != Int.MAX_VALUE }
    val modelStatus = when {
        fromWh != null -> EvReadings.Signal.RECEIVED
        energy != null && (energy.batteryWh == null || energy.capacityWh == null) -> EvReadings.Signal.INCOMPLETE
        energy != null -> EvReadings.Signal.INVALID
        has(SensorType.SENSOR_VEHICLE_ENERGY_MODEL_DATA) -> EvReadings.Signal.WAITING
        else -> EvReadings.Signal.NOT_ADVERTISED
    }
    val fuelStatus = when {
        range != null || direct != null -> EvReadings.Signal.RECEIVED
        level?.rangeKm != null || (reportedElectricOnly && level?.levelPercent != null) -> EvReadings.Signal.INVALID
        level != null -> EvReadings.Signal.INCOMPLETE
        has(SensorType.SENSOR_FUEL) -> EvReadings.Signal.WAITING
        else -> EvReadings.Signal.NOT_ADVERTISED
    }
    val source = when {
        fromWh != null -> EvReadings.ChargeSource.ENERGY_MODEL
        direct != null -> EvReadings.ChargeSource.EV_LEVEL
        else -> null
    }
    return EvReadings(fromWh ?: direct?.toFloat(), range, modelStatus, fuelStatus, source)
}
