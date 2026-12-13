package com.haval.yamlauncher

import android.content.Context
import java.util.concurrent.CopyOnWriteArraySet

data class CarValues(
    val speed: Int? = null,
    val coolant: Int? = null,
    val transmission: Int? = null,
    val outside: Int? = null,
    val gear: String? = null,
    val gearRaw: String? = null
)

class CarStateProvider private constructor(private val context: Context) {
    private var client: BcmServiceClient? = null
    private var raw = CarState()
    private var running = false
    private var last: CarValues? = null
    private var users = 0
    private val listeners = CopyOnWriteArraySet<(CarValues) -> Unit>()

    fun addListener(listener: (CarValues) -> Unit) {
        listeners.add(listener)
        last?.let { listener(it) }
    }

    fun removeListener(listener: (CarValues) -> Unit) {
        listeners.remove(listener)
    }

    fun acquire() {
        users++
        if (running) return
        running = true
        raw = CarState()
        last = null
        client = BcmServiceClient(context) { state ->
            raw = state
            publishFromRaw()
        }
        client?.bind()
        McuVoltage.start()
        publishFromRaw()
    }

    fun release() {
        if (users <= 0) return
        users--
        if (users > 0 || !running) return
        running = false
        client?.unbind()
        client = null
        last = null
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
        listeners.toList().forEach { it(values) }
    }

    companion object {
        @Volatile
        private var instance: CarStateProvider? = null

        fun shared(context: Context): CarStateProvider =
            instance ?: synchronized(this) {
                instance ?: CarStateProvider(context.applicationContext).also { instance = it }
            }
    }
}
