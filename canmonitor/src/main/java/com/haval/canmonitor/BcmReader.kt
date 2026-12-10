package com.haval.canmonitor

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import java.util.UUID
import java.util.concurrent.Executors

class BcmReader(
    private val context: Context,
    private val onLink: (String) -> Unit,
    private val onSignal: (String, Int, String) -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private val clientName = "CanMonitor-" + UUID.randomUUID()
    private var service: IBinder? = null
    private var bound = false
    private var stopped = false

    private val keys = listOf(
        "BCM_SystemPower_R",
        "BCM_VCU_GearSts_R",
        "VCU_VehSpd",
        "BCM_Coolant_R",
        "BCM_Ext_Temp_R",
        "BCM_TRANS_OIL_TEMP_R",
        "BCM_DriverDoorSts",
        "BCM_PassengerDoorSts",
        "BCM_LRDoorSts",
        "BCM_RRDoorSts",
        "BCM_RearLidSts"
    )

    private val poll = object : Runnable {
        override fun run() {
            worker.execute { pollAll() }
            if (!stopped) main.postDelayed(this, POLL_MS)
        }
    }

    private val callback = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == 1) {
                data.enforceInterface(CALLBACK_DESCRIPTOR)
                val key = data.readString()
                val value = data.readInt()
                if (key != null) main.post { onSignal(key, value, "push") }
                if (reply != null) reply.writeNoException()
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (stopped || binder == null) return
            service = binder
            worker.execute {
                val descriptor = try {
                    binder.interfaceDescriptor
                } catch (t: Throwable) {
                    null
                }
                main.post { onLink("BCM: " + (descriptor ?: "нет интерфейса")) }
                if (descriptor != SERVICE_DESCRIPTOR) {
                    main.post { onLink("BCM: не тот интерфейс") }
                    return@execute
                }
                val ok = subscribe(binder)
                main.post { onLink(if (ok) "BCM: подписка ok" else "BCM: подписка не удалась") }
                if (ok) {
                    pollAll()
                    main.postDelayed(poll, POLL_MS)
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            main.post { onLink("BCM: служба отключилась") }
        }
    }

    fun start() {
        if (bound) return
        val intent = Intent().apply {
            component = ComponentName(BCM_PACKAGE, BCM_SERVICE)
        }
        bound = try {
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (t: Throwable) {
            McLog.d("bind: " + t.javaClass.simpleName + " " + t.message)
            false
        }
        main.post { onLink("BCM: bind=" + bound) }
    }

    fun stop() {
        stopped = true
        main.removeCallbacks(poll)
        if (bound) {
            bound = false
            try {
                context.unbindService(connection)
            } catch (t: Throwable) {
            }
        }
        service = null
        worker.shutdown()
    }

    private fun subscribe(binder: IBinder): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SERVICE_DESCRIPTOR)
            data.writeString(clientName)
            data.writeStrongBinder(callback)
            if (!binder.transact(3, data, reply, 0)) return false
            reply.readException()
            reply.readInt() != 0
        } catch (t: Throwable) {
            McLog.d("subscribe: " + t.javaClass.simpleName + " " + t.message)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    private fun pollAll() {
        val binder = service ?: return
        keys.forEach { key ->
            val value = read(binder, key)
            if (value != null) main.post { onSignal(key, value, "опрос") }
        }
    }

    private fun read(binder: IBinder, key: String): Int? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(SERVICE_DESCRIPTOR)
            data.writeString("BCM")
            data.writeString(key)
            if (!binder.transact(7, data, reply, 0)) {
                null
            } else {
                reply.readException()
                reply.readInt()
            }
        } catch (t: Throwable) {
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    companion object {
        private const val BCM_PACKAGE = "com.adayo.midware.bcmservice"
        private const val BCM_SERVICE = "com.adayo.midware.bcmservice.Controller.BcmService"
        private const val SERVICE_DESCRIPTOR = "com.adayo.module.bcmproxy.IBcmServiceAIDL"
        private const val CALLBACK_DESCRIPTOR = "com.adayo.module.bcmproxy.IBcmClientCallBack"
        private const val POLL_MS = 2000L
    }
}
