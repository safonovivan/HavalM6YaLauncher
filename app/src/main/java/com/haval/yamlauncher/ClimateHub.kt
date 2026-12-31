package com.haval.yamlauncher

import android.content.Context
import java.io.File

object ClimateHub {
    data class Snapshot(
        val temp: Float?,
        val blow: Int?,
        val loop: Int?,
        val auto: Boolean?,
        val defrost: Boolean?
    )

    private val listeners = LinkedHashSet<() -> Unit>()
    private val ring = intArrayOf(
        HvacClient.AIRFLOW_FACE,
        HvacClient.AIRFLOW_FEET,
        HvacClient.AIRFLOW_FACE_FEET,
        HvacClient.AIRFLOW_WIND_FEET
    )

    @Volatile
    var state: Snapshot? = null
        private set

    private var callbackRegistered = false
    private var appContext: Context? = null

    private val stateListener: () -> Unit = { refresh() }

    fun init(context: Context) {
        appContext = context.applicationContext
        HvacClient.setStateListener(stateListener)
        val ok = HvacClient.registerCallback(context.applicationContext.packageName)
        if (ok != callbackRegistered) {
            callbackRegistered = ok
            RadioLog.d("climate init callback=" + ok)
        }
        refresh()
    }

    fun addListener(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun refresh() {
        val next = Snapshot(
            temp = HvacClient.tempValue(),
            blow = HvacClient.blowMode(),
            loop = HvacClient.loopMode(),
            auto = HvacClient.autoOn(),
            defrost = HvacClient.defrostOn()
        )
        if (next == state) return
        state = next
        RadioLog.d("climate state temp=" + next.temp + " blow=" + next.blow + " loop=" + next.loop +
            " auto=" + next.auto + " defrost=" + next.defrost)
        listeners.toList().forEach { it() }
    }

    fun tempUp(): Boolean = command("temp up") { HvacClient.tempUp() }

    fun tempDown(): Boolean = command("temp down") { HvacClient.tempDown() }

    fun nextBlow(): Boolean {
        val current = HvacClient.blowMode()
        if (current == HvacClient.AIRFLOW_WIND) {
            return command("defrost off") { HvacClient.setDefrost(false) }
        }
        val index = if (current == null) -1 else ring.indexOf(current)
        val next = ring[(index + 1) % ring.size]
        return command("blow " + next) { HvacClient.setBlowMode(next) }
    }

    fun toggleLoop(): Boolean {
        val current = HvacClient.loopMode()
        val next = if (current == HvacClient.LOOP_INTER) HvacClient.LOOP_OUTER else HvacClient.LOOP_INTER
        return command("recirc " + next) { HvacClient.setLoopMode(next) }
    }

    fun enableAuto(): Boolean {
        if (HvacClient.autoOn() == true) return false
        return command("auto true") { HvacClient.setAuto(true) }
    }

    private fun command(name: String, block: () -> Boolean): Boolean {
        touchMarker()
        val ok = try {
            block()
        } catch (t: Throwable) {
            RadioLog.d("climate cmd " + name + " error: " + t.javaClass.simpleName)
            false
        }
        RadioLog.d("climate cmd " + name + " -> " + ok)
        refresh()
        return ok
    }

    private fun touchMarker() {
        try {
            val dir = appContext?.getExternalFilesDir(null) ?: return
            File(dir, "ac_quiet_ts").writeText(System.currentTimeMillis().toString())
        } catch (t: Throwable) {
            RadioLog.d("climate marker error: " + t.javaClass.simpleName)
        }
    }
}
