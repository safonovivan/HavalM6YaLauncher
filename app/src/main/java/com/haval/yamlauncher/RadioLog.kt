package com.haval.yamlauncher

import android.content.Context

object RadioLog {
    private val log = FileLog("radio.log")

    fun init(context: Context) = log.init(context)

    fun ready(): Boolean = log.ready()

    fun setEnabled(context: Context, on: Boolean) {
        SettingsStore.setLogging(context, on)
        log.setEnabled(context, on)
    }

    fun clear() = log.clear()

    fun d(message: String) = log.d(message)
}
