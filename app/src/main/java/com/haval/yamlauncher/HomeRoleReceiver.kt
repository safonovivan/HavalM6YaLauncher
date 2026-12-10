package com.haval.yamlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class HomeRoleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        LauncherPerms.ensureHome(context)
    }
}
