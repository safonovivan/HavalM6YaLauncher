package com.haval.yamlauncher

import android.content.Context

data class CarValues(
    val speed: Int? = null,
    val coolant: Int? = null,
    val transmission: Int? = null,
    val outside: Int? = null,
    val gear: String? = null,
    val gearRaw: String? = null
)

class CarStateProvider(
    private val context: Context,
    private val onValues: (CarValues) -> Unit
) {
    private var client: BcmServiceClient? = null
    private var raw = CarState()
    private var running = false
    private var last: CarValues? = null

    fun start() {
        if (running) return
        running = true

        client = BcmServiceClient(context) { state ->
            raw = state
            publishFromRaw()
        }
        client?.bind()
        McuVoltage.start()

        publishFromRaw()
    }

    fun stop() {
        running = false
        client?.unbind()
        client = null
    }

    fun refresh() {
        last = null
        publishFromRaw()
    }

    private fun publishFromRaw() {
        val manual = SettingsStore.manualTransmission(context)
        publish(
            CarValues(
                speed = raw.speed,
                coolant = if (raw.engineTemp > 0) raw.engineTemp else null,
                transmission = if (!manual && raw.transTemp > -40) raw.transTemp else null,
                outside = raw.ambientTemp,
                gear = if (manual) "M" else raw.gear,
                gearRaw = raw.gear
            )
        )
    }

    private fun publish(values: CarValues) {
        if (values == last) return
        last = values
        onValues(values)
    }
}
