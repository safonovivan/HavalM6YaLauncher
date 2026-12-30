package com.haval.yamlauncher

import android.os.Handler
import android.os.IBinder
import android.os.Looper
import com.adayo.hvacproxy.IHvacClientCallBack
import com.adayo.hvacproxy.IHvacClientProxy

object HvacClient {
    private const val SERVICE = "adayo.hvac"
    private const val KEY_LOOP_MODE = "ac_loop_mode3_i"
    private const val KEY_BLOW_MODE = "ac_blowermode_front_i"
    private const val KEY_FAN_UP = "ac_blower_speed_inc_front_b"
    private const val KEY_FAN_DOWN = "ac_blower_speed_dec_front_b"
    private const val KEY_FAN_LEVEL = "ac_blowerspeed_front_i"
    private const val KEY_TEMP_UP = "ac_temp_inc_front_b"
    private const val KEY_TEMP_DOWN = "ac_temp_dec_front_b"
    private const val KEY_TEMP_VALUE = "ac_temp_maindriver_f"
    private const val KEY_AC = "ac_cold_status_b"
    private const val KEY_AUTO = "ac_auto_front_b"
    private const val KEY_DEFROST = "ac_defrost_icon_b"
    private const val KEY_POWER = "ac_workstatus_front_b"
    private const val PULSE_MS = 300L

    const val LOOP_OUTER = 0
    const val LOOP_INTER = 1
    const val LOOP_AUTO = 2
    const val AIRFLOW_FACE = 1
    const val AIRFLOW_FACE_FEET = 2
    const val AIRFLOW_FEET = 3
    const val AIRFLOW_WIND_FEET = 4
    const val AIRFLOW_WIND = 5

    private var proxy: IHvacClientProxy? = null
    private var callback: IHvacClientCallBack? = null
    private var listener: (() -> Unit)? = null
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
            RadioLog.d("hvac connect: " + t.javaClass.simpleName)
            null
        }
    }

    fun setStateListener(l: (() -> Unit)?) {
        listener = l
    }

    fun registerCallback(pkg: String): Boolean {
        val client = ensure() ?: return false
        if (callback != null) return true
        val cb = object : IHvacClientCallBack.Stub() {
            override fun onUpdataHvacBooleanValue(key: String, value: Boolean) {
                onCallback("bool " + key + "=" + value)
            }

            override fun onUpdataHvacIntValue(key: String, value: Int) {
                onCallback("int " + key + "=" + value)
            }

            override fun onUpdataHvacStringValue(key: String, value: String) {
                onCallback("str " + key + "=" + value)
            }

            override fun onUpdataHvacfloatValue(key: String, value: Float) {
                onCallback("float " + key + "=" + value)
            }
        }
        val ok = try {
            client.registeHvacCallback(cb, pkg)
        } catch (t: Throwable) {
            RadioLog.d("hvac callback register error: " + t.javaClass.simpleName)
            false
        }
        RadioLog.d("hvac callback register -> " + ok)
        if (ok) callback = cb
        return ok
    }

    fun unregisterCallback(pkg: String) {
        if (callback == null) return
        try {
            val ok = ensure()?.unRegisteHvacCallBack(pkg) == true
            RadioLog.d("hvac callback unregister -> " + ok)
        } catch (t: Throwable) {
            RadioLog.d("hvac callback unregister error: " + t.javaClass.simpleName)
        }
        callback = null
    }

    private fun onCallback(text: String) {
        RadioLog.d("hvac cb " + text)
        main.post { listener?.invoke() }
    }

    fun loopMode(): Int? = intValue(KEY_LOOP_MODE)

    fun setLoopMode(value: Int): Boolean = setInt(KEY_LOOP_MODE, value)

    fun blowMode(): Int? = intValue(KEY_BLOW_MODE)

    fun setBlowMode(value: Int): Boolean = setInt(KEY_BLOW_MODE, value)

    fun fanLevel(): Int? = intValue(KEY_FAN_LEVEL)

    fun tempValue(): Float? = try {
        ensure()?.getHvacfloatValue(KEY_TEMP_VALUE)
    } catch (t: Throwable) {
        null
    }

    fun acOn(): Boolean? = boolValue(KEY_AC)

    fun setAc(on: Boolean): Boolean = setBool(KEY_AC, on)

    fun autoOn(): Boolean? = boolValue(KEY_AUTO)

    fun setAuto(on: Boolean): Boolean = setBool(KEY_AUTO, on)

    fun defrostOn(): Boolean? = boolValue(KEY_DEFROST)

    fun setDefrost(on: Boolean): Boolean = setBool(KEY_DEFROST, on)

    fun powerOn(): Boolean? = boolValue(KEY_POWER)

    fun setPower(on: Boolean): Boolean = setBool(KEY_POWER, on)

    fun fanUp(): Boolean = pulse(KEY_FAN_UP)

    fun fanDown(): Boolean = pulse(KEY_FAN_DOWN)

    fun tempUp(): Boolean = pulse(KEY_TEMP_UP)

    fun tempDown(): Boolean = pulse(KEY_TEMP_DOWN)

    private fun intValue(key: String): Int? = try {
        ensure()?.getHvacIntValue(key)
    } catch (t: Throwable) {
        null
    }

    private fun boolValue(key: String): Boolean? = try {
        ensure()?.getHvacBooleanValue(key)
    } catch (t: Throwable) {
        null
    }

    private fun setInt(key: String, value: Int): Boolean {
        val started = try {
            ensure()?.setHvacIntValue(key, value) == true
        } catch (t: Throwable) {
            false
        }
        RadioLog.d("hvac setInt " + key + "=" + value + " -> " + started)
        return started
    }

    private fun setBool(key: String, value: Boolean): Boolean {
        val started = try {
            ensure()?.setHvacBooleanValue(key, value) == true
        } catch (t: Throwable) {
            false
        }
        RadioLog.d("hvac setBool " + key + "=" + value + " -> " + started)
        return started
    }

    private fun pulse(key: String): Boolean {
        val client = ensure() ?: return false
        val started = try {
            client.setHvacBooleanValue(key, true)
        } catch (t: Throwable) {
            false
        }
        RadioLog.d("hvac pulse " + key + " -> " + started)
        pulses.remove(key)?.let { main.removeCallbacks(it) }
        val release = Runnable {
            val ok = try {
                client.setHvacBooleanValue(key, false)
            } catch (t: Throwable) {
                RadioLog.d("hvac pulse release " + key + ": " + t.javaClass.simpleName)
                false
            }
            if (ok) RadioLog.d("hvac pulse release " + key + " -> true")
            pulses.remove(key)
            listener?.invoke()
        }
        pulses[key] = release
        main.postDelayed(release, PULSE_MS)
        return started
    }
}
