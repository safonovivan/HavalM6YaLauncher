package com.haval.yamlauncher

import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import kotlin.math.roundToInt

private const val PROFILE_HID_HOST = 4
private const val PROFILE_PAN = 5
private const val PROFILE_MAP = 9
private const val PROFILE_A2DP_SINK = 11
private const val PROFILE_AVRCP_CONTROLLER = 12
private const val PROFILE_HEADSET_CLIENT = 16

class StatusIcons(
    private val activity: Activity,
    private val palette: () -> Palette,
    private val onWifi: () -> Unit,
    private val onBt: () -> Unit,
    private val onMic: () -> Unit
) {
    var wifi: ImageView? = null
        private set
    var bt: ImageView? = null
        private set
    var usb: ImageView? = null
        private set
    var mic: ImageView? = null
        private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refresh()
        }
    }

    fun attach(strip: LinearLayout) {
        val p = palette()
        wifi = icon(R.drawable.ic_wifi)
        bt = icon(R.drawable.ic_bt)
        usb = icon(R.drawable.ic_usb)
        mic = icon(R.drawable.ic_mic)

        wifi?.setOnClickListener { flash(wifi); onWifi() }
        bt?.setOnClickListener { flash(bt); onBt() }
        mic?.setOnClickListener { onMic() }

        val sizes = listOf(
            wifi to 55,
            bt to 47,
            usb to 44,
            mic to 48
        )
        sizes.forEachIndexed { index, (view, glyph) ->
            val lp = LinearLayout.LayoutParams(dp(64), dp(64))
            lp.marginStart = if (index == 0) 0 else dp(22)
            val pad = dp((64 - glyph) / 2)
            view?.setPadding(pad, pad, pad, pad)
            view?.scaleType = ImageView.ScaleType.FIT_CENTER
            strip.addView(view, lp)
        }

        refresh()
    }

    fun refresh() {
        val p = palette()
        wifi?.setColorFilter(tint(wifiLevel(), p))
        bt?.setColorFilter(tint(btLevel(), p))
        usb?.setColorFilter(if (isUsbConnected()) p.accent else p.muted)
        mic?.setColorFilter(if (SettingsStore.voiceAssistant(activity)) p.accent else p.muted)
    }

    fun flash(view: ImageView?) {
        val p = palette()
        view ?: return
        view.animate().cancel()
        view.setColorFilter(p.accent)
        view.animate().scaleX(1.15f).scaleY(1.15f).setDuration(90).withEndAction {
            view.animate().scaleX(1f).scaleY(1f).setDuration(140).withEndAction {
                refresh()
            }.start()
        }.start()
    }

    fun register() {
        try {
            activity.registerReceiver(receiver, filter())
        } catch (t: Throwable) {
        }
    }

    fun unregister() {
        try {
            activity.unregisterReceiver(receiver)
        } catch (t: Throwable) {
        }
    }

    private fun filter(): IntentFilter = IntentFilter().apply {
        addAction(WifiManager.WIFI_STATE_CHANGED_ACTION)
        addAction("android.net.conn.CONNECTIVITY_CHANGE")
        addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
        addAction("android.bluetooth.a2dp.profile.action.CONNECTION_STATE_CHANGED")
        addAction("android.bluetooth.headset.profile.action.CONNECTION_STATE_CHANGED")
        addAction("android.bluetooth.device.action.ACL_CONNECTED")
        addAction("android.bluetooth.device.action.ACL_DISCONNECTED")
        addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
        addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
    }

    private fun icon(res: Int): ImageView = ImageView(activity).apply {
        setImageResource(res)
            foreground = RippleDrawableFactory.mask(activity, 22, palette().dark)
        isClickable = true
    }

    private fun tint(level: Int, p: Palette): Int = when (level) {
        2 -> p.accent
        1 -> p.icon
        else -> p.muted
    }

    private fun wifiLevel(): Int = try {
        val wifi = activity.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        if (!wifi.isWifiEnabled) {
            0
        } else {
            val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) 2 else 1
        }
    } catch (t: Throwable) {
        0
    }

    @Suppress("DEPRECATION")
    private fun btLevel(): Int = try {
        val adapter = BluetoothAdapter.getDefaultAdapter()
        if (adapter == null || !adapter.isEnabled) {
            0
        } else {
            val profiles = intArrayOf(
                BluetoothProfile.A2DP,
                BluetoothProfile.HEADSET,
                BluetoothProfile.GATT,
                PROFILE_HID_HOST,
                PROFILE_PAN,
                PROFILE_MAP,
                PROFILE_A2DP_SINK,
                PROFILE_HEADSET_CLIENT,
                PROFILE_AVRCP_CONTROLLER
            )
            val audio = activity.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
            val audioBt = audio.isBluetoothA2dpOn || audio.isBluetoothScoOn
            val bondedConnected = try {
                adapter.bondedDevices?.any { d ->
                    try {
                        d.javaClass.getMethod("isConnected").invoke(d) as? Boolean == true
                    } catch (t: Throwable) {
                        false
                    }
                } == true
            } catch (t: Throwable) {
                false
            }
            val connected = audioBt || bondedConnected || profiles.any { profile ->
                try {
                    adapter.getProfileConnectionState(profile) == BluetoothProfile.STATE_CONNECTED
                } catch (t: Throwable) {
                    false
                }
            }
            if (connected) 2 else 1
        }
    } catch (t: Throwable) {
        0
    }

    private fun isUsbConnected(): Boolean = try {
        val usb = activity.getSystemService(Context.USB_SERVICE) as UsbManager
        usb.deviceList.isNotEmpty()
    } catch (t: Throwable) {
        false
    }

    private fun dp(value: Int): Int =
        (value * activity.resources.displayMetrics.density).roundToInt()
}

private object RippleDrawableFactory {
    fun mask(context: Context, radiusDp: Int, dark: Boolean): android.graphics.drawable.Drawable {
        val radius = (radiusDp * context.resources.displayMetrics.density).roundToInt()
        val mask = android.graphics.drawable.GradientDrawable().apply {
            setColor(0xFFFFFFFF.toInt())
            cornerRadius = radius.toFloat()
        }
        return android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(if (dark) 0x1FFFFFFF else 0x1F000000),
            null,
            mask
        )
    }
}
