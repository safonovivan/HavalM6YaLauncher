package com.haval.yamlauncher

import android.app.Activity
import android.view.View

object UiMode {
    fun apply(activity: Activity) {
        activity.window.decorView.systemUiVisibility =
            if (SettingsStore.fullscreen(activity)) {
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            } else {
                View.SYSTEM_UI_FLAG_VISIBLE
            }
    }

    fun policy(activity: Activity) {
        try {
            val resolver = activity.contentResolver
            if (!SettingsStore.hideBars(activity)) {
                android.provider.Settings.Global.putString(resolver, "policy_control", null)
                return
            }
            val current = android.provider.Settings.Global.getString(resolver, "policy_control")
            if (current == null || current.contains("immersive.full")) {
                android.provider.Settings.Global.putString(
                    resolver,
                    "policy_control",
                    "immersive.full=" + activity.packageName + ",ru.yandex.yandexnavi"
                )
                android.provider.Settings.Secure.putString(
                    resolver,
                    "immersive_mode_confirmations",
                    "confirmed"
                )
            }
        } catch (t: Throwable) {
            android.util.Log.w("IMMERSIVE", "policy_control: " + t.message)
        }
    }
}
