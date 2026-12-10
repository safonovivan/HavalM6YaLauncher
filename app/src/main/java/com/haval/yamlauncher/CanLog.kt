package com.haval.yamlauncher

import android.content.Context

object CanLog {
    private val log = FileLog("can.log")

    fun init(context: Context) = log.init(context)

    fun setEnabled(context: Context, on: Boolean) = log.setEnabled(context, on)

    fun clear() = log.clear()

    fun d(message: String) = log.d(message)
}
