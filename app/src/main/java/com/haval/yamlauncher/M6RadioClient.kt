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
import java.util.concurrent.Executors

class M6RadioClient(
    private val context: Context,
    private val onUpdate: (M6StationInfo) -> Unit,
    private val onReady: () -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private var executor = Executors.newSingleThreadExecutor()
    private var service: IBinder? = null
    private var bound = false
    private var ready = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (!bound || binder == null) return
            service = binder
            executor.execute { initService(binder) }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            ready = false
            RadioLog.d("m6 radio: disconnected")
        }
    }

    private val listener = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == 1) {
                data.enforceInterface(LISTENER_DESCRIPTOR)
                val hasInfo = data.readInt() != 0
                val info = if (hasInfo) M6StationInfo.CREATOR.createFromParcel(data) else null
                if (info != null) {
                    main.post { onUpdate(info) }
                }
                if (reply != null) reply.writeNoException()
                return true
            }
            return super.onTransact(code, data, reply, flags)
        }
    }

    private fun initService(binder: IBinder) {
        try {
            registerListener(binder)
            main.post {
                ready = true
                RadioLog.d("m6 radio: ready")
                onReady()
            }
        } catch (t: Throwable) {
            RadioLog.d("m6 radio init: " + t.javaClass.simpleName + " " + t.message)
            main.post { ready = false }
        }
    }

    private fun registerListener(binder: IBinder) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeStrongBinder(listener)
            binder.transact(39, data, reply, 0)
            reply.readException()
            RadioLog.d("m6 radio: listener ok")
        } catch (t: Throwable) {
            RadioLog.d("m6 radio listener: " + t.javaClass.simpleName + " " + t.message)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun bind() {
        if (bound) return
        if (executor.isShutdown) executor = Executors.newSingleThreadExecutor()
        val intent = Intent().apply {
            component = ComponentName(RADIO_PACKAGE, RADIO_SERVICE)
        }
        bound = try {
            context.bindService(intent, serviceConnection, Context.BIND_AUTO_CREATE)
        } catch (t: Throwable) {
            RadioLog.d("m6 radio bind: " + t.javaClass.simpleName + " " + t.message)
            false
        }
        RadioLog.d("m6 radio bind=" + bound)
    }

    fun unbind() {
        ready = false
        service = null
        if (bound) {
            bound = false
            try {
                context.unbindService(serviceConnection)
            } catch (t: Throwable) {
                RadioLog.d("m6 radio unbind: " + t.javaClass.simpleName)
            }
        }
        if (!executor.isShutdown) executor.shutdown()
    }

    fun isReady(): Boolean = ready

    fun seekUp() = command(11)

    fun seekDown() = command(10)

    fun autoSearch() = command(7)

    fun stopSearch() = command(9)

    fun setMute(mute: Boolean) {
        val binder = service
        RadioLog.d("m6 radio mute=" + mute)
        if (binder == null || executor.isShutdown) return
        executor.execute {
            transact(binder, 58) { it.writeInt(if (mute) 1 else 0) }
        }
    }

    fun getTunerState(onResult: (Boolean?, Int, Int) -> Unit) {
        val binder = service
        if (binder == null || executor.isShutdown) {
            main.post { onResult(null, 0, 0) }
            return
        }
        executor.execute {
            val muted = readTunerInt(binder, 59)?.let { it != 0 }
            val band = readTunerInt(binder, 16) ?: 0
            val freqKhz = readTunerInt(binder, 23) ?: 0
            RadioLog.d("m6 radio state: muted=" + muted + " band=" + band + " freq=" + freqKhz)
            main.post { onResult(muted, band, freqKhz) }
        }
    }

    private fun readTunerInt(binder: IBinder, code: Int): Int? {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            if (!binder.transact(code, data, reply, 0)) return null
            reply.readException()
            reply.readInt()
        } catch (t: Throwable) {
            RadioLog.d("m6 radio state " + code + ": " + t.javaClass.simpleName + " " + t.message)
            null
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun setBandAndFreq(band: Int, freqKhz: Int) {
        val binder = service
        RadioLog.d("m6 radio tune band=" + band + " freq=" + freqKhz)
        if (binder == null || executor.isShutdown) return
        executor.execute {
            transact(binder, 21) {
                it.writeInt(band)
                it.writeInt(freqKhz)
            }
        }
    }

    fun loadStations(onList: (List<M6StationInfo>) -> Unit) {
        val binder = service
        if (binder == null || executor.isShutdown) {
            main.post { onList(emptyList()) }
            return
        }
        executor.execute {
            val data = Parcel.obtain()
            val reply = Parcel.obtain()
            var list: List<M6StationInfo> = emptyList()
            try {
                data.writeInterfaceToken(DESCRIPTOR)
                binder.transact(50, data, reply, 0)
                reply.readException()
                list = reply.createTypedArrayList(M6StationInfo.CREATOR) ?: emptyList()
                RadioLog.d("m6 radio stations=" + list.size)
            } catch (t: Throwable) {
                RadioLog.d("m6 radio list: " + t.javaClass.simpleName + " " + t.message)
            } finally {
                data.recycle()
                reply.recycle()
            }
            main.post { onList(list) }
        }
    }

    private fun command(code: Int) {
        val binder = service
        if (binder == null || executor.isShutdown) return
        executor.execute { transact(binder, code) { } }
    }

    private fun transact(binder: IBinder, code: Int, write: (Parcel) -> Unit) {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(DESCRIPTOR)
            write(data)
            binder.transact(code, data, reply, 0)
            reply.readException()
        } catch (t: Throwable) {
            RadioLog.d("m6 radio cmd " + code + ": " + t.javaClass.simpleName + " " + t.message)
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    companion object {
        private const val RADIO_PACKAGE = "com.adayo.service.radio"
        private const val RADIO_SERVICE = "com.adayo.service.radio.RadioService"
        private const val DESCRIPTOR = "com.adayo.proxy.radio.aidl.IRadioManager"
        private const val LISTENER_DESCRIPTOR = "com.adayo.proxy.radio.aidl.IRadioInfoChangeListener"
    }
}
