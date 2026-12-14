package com.haval.yamlauncher

import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.adayo.hvacproxy.IHvacClientProxy

object HvacClient {
    private const val SERVICE = "adayo.hvac"
    private const val KEY_LOOP_MODE = "ac_loop_mode3_i"
    private const val KEY_FAN_UP = "ac_blower_speed_inc_front_b"
    private const val KEY_FAN_DOWN = "ac_blower_speed_dec_front_b"
    private const val PULSE_MS = 300L
    const val LOOP_OUTER = 0
    const val LOOP_INTER = 1

    private var proxy: IHvacClientProxy? = null
    private val main = Handler(Looper.getMainLooper())
    private val pulses = HashMap<String, Runnable>()

    private fun ensure(): IHvacClientProxy? {
        proxy?.let { return it }
        return try {
            val cls = Class.forName("android.os.ServiceManager")
            val binder = cls.getMethod("getService", String::class.java).invoke(null, SERVICE) as? IBinder
            binder?.let {
                val current = IHvacClientProxy.Stub.asInterface(it)
                proxy = current
                current
            }
        } catch (t: Throwable) {
            null
        }
    }

    fun loopMode(): Int? = try {
        ensure()?.getHvacIntValue(KEY_LOOP_MODE)
    } catch (t: Throwable) {
        null
    }

    fun setLoopMode(value: Int): Boolean = try {
        ensure()?.setHvacIntValue(KEY_LOOP_MODE, value) == true
    } catch (t: Throwable) {
        false
    }

    fun fanUp(): Boolean = pulse(KEY_FAN_UP)

    fun fanDown(): Boolean = pulse(KEY_FAN_DOWN)

    private fun pulse(key: String): Boolean {
        val client = ensure() ?: return false
        val started = try {
            client.setHvacBooleanValue(key, true)
        } catch (t: Throwable) {
            false
        }
        pulses.remove(key)?.let { main.removeCallbacks(it) }
        val release = Runnable {
            try {
                client.setHvacBooleanValue(key, false)
            } catch (t: Throwable) {
                RadioLog.d("hvac pulse release: " + t.javaClass.simpleName)
            }
            pulses.remove(key)
        }
        pulses[key] = release
        main.postDelayed(release, PULSE_MS)
        return started
    }
}
