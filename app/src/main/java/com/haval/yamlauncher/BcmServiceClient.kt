package com.haval.yamlauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.RemoteException
import android.util.Log
import java.util.concurrent.ConcurrentHashMap

class BcmServiceClient(
    private val context: Context,
    private val onStateUpdate: (CarState) -> Unit
) {
    private var bcmService: IBinder? = null
    private var isServiceConnected = false
    private val CLIENT_NAME = "HavalLauncher-" + java.util.UUID.randomUUID().toString()
    private var state = CarState()
    private val handler = Handler(Looper.getMainLooper())
    private val lastPushValues = ConcurrentHashMap<String, Int>()
    private var lastPollLog: String? = null

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            bcmService = service
            val descriptor = try {
                service?.interfaceDescriptor
            } catch (e: RemoteException) {
                CanLog.d("connected: descriptor read failed " + e.message)
                return
            }
            CanLog.d("connected: interface=" + descriptor)
            if ("com.adayo.module.bcmproxy.IBcmServiceAIDL" != descriptor) {
                CanLog.d("connected: unexpected interface, ignore")
                return
            }

            lastPushValues.clear()
            lastPollLog = null
            if (subscribeToBcm()) {
                isServiceConnected = true
                Log.d("BCM", "Подписка на BCM оформлена УСПЕШНО")
                CanLog.d("subscribe ok: client=" + CLIENT_NAME)
                handler.post(pollRunnable)
            } else {
                CanLog.d("subscribe failed: client=" + CLIENT_NAME)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            CanLog.d("disconnected: " + name?.packageName)
            bcmService = null
            isServiceConnected = false
            lastPushValues.clear()
            lastPollLog = null
            handler.removeCallbacks(pollRunnable)
        }
    }

    private val bcmCallback = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == 1) {
                data.enforceInterface("com.adayo.module.bcmproxy.IBcmClientCallBack")
                val signalName = data.readString()
                val signalValue = data.readInt()

                if (signalName != null) {
                    when (signalName) {
                        "BCM_DriverDoorSts" -> { state = state.copy(doorFrontLeft = signalValue != 0) }
                        "BCM_PassengerDoorSts" -> { state = state.copy(doorFrontRight = signalValue != 0) }
                        "BCM_LRDoorSts" -> { state = state.copy(doorRearLeft = signalValue != 0) }
                        "BCM_RRDoorSts" -> { state = state.copy(doorRearRight = signalValue != 0) }
                        "BCM_RearLidSts" -> { state = state.copy(trunkOpen = signalValue != 0) }
                        "VCU_VehSpd" -> { if (signalValue >= 0) state = state.copy(speed = signalValue) }
                        "BCM_Coolant_R" -> { if (signalValue > 0 && signalValue <= 120) state = state.copy(engineTemp = signalValue) }
                        "BCM_TRANS_OIL_TEMP_R" -> { if (signalValue > -40 && signalValue < 150) state = state.copy(transTemp = signalValue) }
                        "BCM_Ext_Temp_R" -> { if (signalValue > -40 && signalValue < 50) state = state.copy(ambientTemp = signalValue) }
                        "BCM_SystemPower_R" -> { if (signalValue in 0..3) state = state.copy(powerState = signalValue) }
                        "BCM_VCU_GearSts_R" -> {
                            val g = when (signalValue) {
                                0 -> "P"; 5 -> "D"; 6 -> "N"; 7 -> "R"; 8 -> "M"; else -> "?"
                            }
                            state = state.copy(gear = g)
                        }
                    }
                    val previous = lastPushValues.put(signalName, signalValue)
                    if (previous == null || previous != signalValue) {
                        CanLog.d("push " + signalName + "=" + signalValue + " (" + describe(signalName, signalValue) + ")")
                    }
                    onStateUpdate(state)
                }
                if (reply != null) reply.writeNoException()
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    // Принудительный опрос (каждые 2 секунды)
    private val pollRunnable = object : Runnable {
        override fun run() {
            if (isServiceConnected && bcmService != null) {
                val manual = SettingsStore.manualTransmission(context)
                val transTemp = if (manual) Int.MIN_VALUE else getDeviceValue("BCM_TRANS_OIL_TEMP_R")
                val outTemp = getDeviceValue("BCM_Ext_Temp_R")
                val mcuVolt = getMcuVoltage()
                val coolantTemp = getDeviceValue("BCM_Coolant_R")

                var updated = false
                if (!manual && transTemp > -40 && transTemp < 150) { state = state.copy(transTemp = transTemp); updated = true } else if (state.transTemp != Int.MIN_VALUE) { state = state.copy(transTemp = Int.MIN_VALUE); updated = true }
                if (outTemp > -40 && outTemp < 50) { state = state.copy(ambientTemp = outTemp); updated = true }
                if (coolantTemp > 0 && coolantTemp <= 120) { state = state.copy(engineTemp = coolantTemp); updated = true }

                // Парсинг вольтажа (как у тестера)
                if (mcuVolt > 50 && mcuVolt < 300) {
                    state = state.copy(voltage = mcuVolt / 10.0f)
                    updated = true
                } else if (mcuVolt > 1000) {
                    state = state.copy(voltage = mcuVolt / 1000.0f)
                    updated = true
                }

                val logLine =
                    "poll -> trans=" + (if (manual) "n/a" else raw(transTemp)) + " out=" + raw(outTemp) +
                        " volt=" + raw(mcuVolt) + " coolant=" + raw(coolantTemp) +
                        (if (updated) " published" else " unchanged")
                if (logLine != lastPollLog) {
                    CanLog.d(logLine)
                    lastPollLog = logLine
                }
                if (updated) onStateUpdate(state)
            } else {
                val logLine = "poll skipped: not connected"
                if (logLine != lastPollLog) {
                    CanLog.d(logLine)
                    lastPollLog = logLine
                }
            }
            handler.postDelayed(this, 2000)
        }
    }

    private fun raw(value: Int): String =
        if (value == Int.MIN_VALUE || value == -1) "none" else value.toString()

    private fun describe(signal: String, value: Int): String = when (signal) {
        "BCM_DriverDoorSts", "BCM_PassengerDoorSts", "BCM_LRDoorSts", "BCM_RRDoorSts" ->
            if (value != 0) "открыта" else "закрыта"
        "BCM_RearLidSts" -> if (value != 0) "открыт" else "закрыт"
        "VCU_VehSpd" -> value.toString() + " км/ч"
        "BCM_Coolant_R", "BCM_Trans_Oil_Temp_R", "BCM_Ext_Temp_R" -> value.toString() + " °C"
        "BCM_SystemPower_R" -> when (value) {
            0 -> "OFF"; 1 -> "ACC"; 2 -> "IGN"; 3 -> "RUN"; else -> "?"
        }
        "BCM_VCU_GearSts_R" -> state.gear
        else -> value.toString()
    }

    private fun getDeviceValue(key: String): Int {
        val service = bcmService ?: return Int.MIN_VALUE
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken("com.adayo.module.bcmproxy.IBcmServiceAIDL")
            data.writeString("BCM")
            data.writeString(key)
            if (service.transact(7, data, reply, 0)) {
                reply.readException()
                reply.readInt()
            } else Int.MIN_VALUE
        } catch (e: Exception) {
            Int.MIN_VALUE
        } finally {
            data.recycle(); reply.recycle()
        }
    }

    private fun getMcuVoltage(): Int {
        val service = bcmService ?: return -1
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken("com.adayo.module.bcmproxy.IBcmServiceAIDL")
            if (service.transact(12, data, reply, 0)) {
                reply.readException()
                reply.readInt()
            } else -1
        } catch (e: Exception) {
            -1
        } finally {
            data.recycle(); reply.recycle()
        }
    }

    fun refreshCoolantTemp() {
        if (!isServiceConnected || bcmService == null) return
        val coolantTemp = getDeviceValue("BCM_Coolant_R")
        if (coolantTemp > 0 && coolantTemp <= 120) {
            state = state.copy(engineTemp = coolantTemp)
            CanLog.d("poll coolant (manual) -> " + coolantTemp)
            onStateUpdate(state)
        }
    }

    fun bind() {
        if (isServiceConnected) return
        CanLog.d("bind requested")
        val intent = Intent().apply {
            component = ComponentName("com.adayo.midware.bcmservice", "com.adayo.midware.bcmservice.Controller.BcmService")
        }
        try {
            context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        } catch (e: Exception) {
            CanLog.d("bind failed: " + e.message)
        }
    }

    fun unbind() {
        CanLog.d("unbind")
        handler.removeCallbacks(pollRunnable)
        if (isServiceConnected) {
            try { context.unbindService(serviceConnection) } catch (e: Exception) {}
            isServiceConnected = false
        }
        bcmService = null
        lastPushValues.clear()
        lastPollLog = null
    }

    private fun subscribeToBcm(): Boolean {
        val service = bcmService ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken("com.adayo.module.bcmproxy.IBcmServiceAIDL")
            data.writeString(CLIENT_NAME)
            data.writeStrongBinder(bcmCallback)
            val success = service.transact(3, data, reply, 0)
            if (success) { reply.readException(); reply.readInt() != 0 } else false
        } catch (e: Exception) { false } finally { data.recycle(); reply.recycle() }
    }
}
