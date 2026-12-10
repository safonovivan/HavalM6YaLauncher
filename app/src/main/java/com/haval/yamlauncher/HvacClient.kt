package com.haval.yamlauncher

import android.os.IBinder
import com.adayo.hvacproxy.IHvacClientProxy

object HvacClient {
    private const val SERVICE = "adayo.hvac"
    private const val KEY_LOOP_MODE = "ac_loop_mode3_i"
    const val LOOP_OUTER = 0
    const val LOOP_INTER = 1

    private var proxy: IHvacClientProxy? = null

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
}
