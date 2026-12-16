package com.haval.yamlauncher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
        RadioLog.d("updates: install status=" + status + " message=" + message)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                Updates.onInstallPending()
                val confirmation = intent.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent
                if (confirmation != null) {
                    confirmation.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    try {
                        context.startActivity(confirmation)
                    } catch (t: Throwable) {
                        RadioLog.d("updates: confirm start failed " + t.javaClass.simpleName)
                    }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> Updates.onInstallFinished("Обновление установлено")
            else -> Updates.onInstallFinished("Установка не выполнена")
        }
    }
}
