package com.haval.yamlauncher

import android.content.Context
import android.media.AudioManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

class M6SourceManager(private val context: Context) {
    @Volatile
    private var binder: IBinder? = null

    private val main = Handler(Looper.getMainLooper())
    private var executor = Executors.newSingleThreadExecutor()
    private val generation = AtomicInteger(0)

    private fun bind(): IBinder? {
        binder?.let { if (it.isBinderAlive) return it }
        val found = try {
            val smClass = Class.forName("android.os.ServiceManager")
            val getService = smClass.getMethod("getService", String::class.java)
            getService.invoke(null, SOURCE_SERVICE) as? IBinder
        } catch (t: Throwable) {
            null
        }
        binder = found
        RadioLog.d("m6 source: connected=" + (found != null))
        return found
    }

    fun requestRadioFocus(onResult: (Boolean) -> Unit) {
        val target = bind()
        if (target == null || executor.isShutdown) {
            main.post { onResult(false) }
            return
        }
        val request = generation.get()
        executor.execute {
            var granted = false
            try {
                if (generation.get() == request) {
                    val focus = transact(target, 5) { it.writeString(RADIO_SOURCE) }
                    val audio = focus && transact(target, 6) {
                        it.writeString(RADIO_SOURCE)
                        it.writeInt(AudioManager.AUDIOFOCUS_GAIN)
                    }
                    val ui = audio && transact(target, 7) { it.writeString(RADIO_SOURCE) }
                    val unmute = ui && transact(target, 24) {
                        it.writeInt(AudioManager.STREAM_MUSIC)
                        it.writeInt(0)
                    }
                    granted = focus && audio && ui && unmute
                    RadioLog.d("m6 source: focus=" + focus + " audio=" + audio + " ui=" + ui + " unmute=" + unmute)
                }
            } catch (t: Throwable) {
                RadioLog.d("m6 source request: " + t.javaClass.simpleName + " " + t.message)
            } finally {
                main.post {
                    if (generation.get() == request) onResult(granted)
                }
            }
        }
    }

    fun abandonRadioFocus() {
        generation.incrementAndGet()
        val target = binder ?: return
        if (executor.isShutdown) return
        executor.execute {
            val released = transact(target, 4) { it.writeString(RADIO_SOURCE) }
            RadioLog.d("m6 source: released=" + released)
        }
    }

    fun release() {
        generation.incrementAndGet()
        binder = null
        if (!executor.isShutdown) executor.shutdown()
    }

    private fun transact(binder: IBinder, code: Int, write: (Parcel) -> Unit): Boolean {
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            write(data)
            if (!binder.transact(code, data, reply, 0)) return false
            reply.readException()
            reply.readInt() != 0
        } catch (t: Throwable) {
            RadioLog.d("m6 source cmd " + code + ": " + t.javaClass.simpleName + " " + t.message)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    companion object {
        private const val SOURCE_SERVICE = "adayo.sourceswitch"
        private const val DESCRIPTOR = "com.adayo.proxy.sourcemngproxy.ISrcMngProxyClient"
        private const val RADIO_SOURCE = "ADAYO_SOURCE_RADIO"
    }
}
