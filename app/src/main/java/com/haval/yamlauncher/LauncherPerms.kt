package com.haval.yamlauncher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.provider.Settings

object LauncherPerms {
    const val ACCESS_OFF = 0
    const val ACCESS_DECLARED = 1
    const val ACCESS_ON = 2

    private const val STOCK_HOME_PACKAGE = "com.adayo.launcher"
    private const val STOCK_HOME_CLASS = "com.adayo.launcher.ui.Launcher_MainActivity"

    fun isHome(context: Context): Boolean = try {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val current = context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
        current == context.packageName
    } catch (t: Throwable) {
        false
    }

    fun assignHome(context: Context): Boolean = try {
        if (isHome(context)) {
            true
        } else {
            val pm = context.packageManager
            val filter = IntentFilter(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            val me = ComponentName(context, MainActivity::class.java)
            val candidates = homeCandidates(context)
            if (!candidates.contains(me)) {
                false
            } else {
                val set = candidates.toTypedArray()
                val current = currentHomePackage(context)
                @Suppress("DEPRECATION")
                pm.clearPackagePreferredActivities(context.packageName)
                if (current != context.packageName && current != "-") {
                    try {
                        @Suppress("DEPRECATION")
                        pm.clearPackagePreferredActivities(current)
                    } catch (t: Throwable) {
                        RadioLog.d("perms: home clear failed " + t.javaClass.simpleName + " " + t.message)
                    }
                }
                @Suppress("DEPRECATION")
                pm.addPreferredActivity(filter, IntentFilter.MATCH_CATEGORY_EMPTY, set, me)
                isHome(context)
            }
        }
    } catch (t: Throwable) {
        RadioLog.d("perms: home assign failed " + t.javaClass.simpleName + " " + t.message)
        false
    }

    private fun homeCandidates(context: Context): List<ComponentName> = try {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
            .distinct()
    } catch (t: Throwable) {
        emptyList()
    }

    private fun currentHomePackage(context: Context): String = try {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName ?: "-"
    } catch (t: Throwable) {
        "-"
    }

    private var homeOkLogged = false
    private var stockHomeLogged = false

    private fun disableStockHome(context: Context) {
        try {
            val pm = context.packageManager
            val component = ComponentName(STOCK_HOME_PACKAGE, STOCK_HOME_CLASS)
            val state = pm.getComponentEnabledSetting(component)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                state == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
            ) return
            pm.setComponentEnabledSetting(
                component,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
            if (!stockHomeLogged) {
                stockHomeLogged = true
                RadioLog.d("perms: stock home disabled")
            }
        } catch (t: Throwable) {
            RadioLog.d("perms: stock home disable failed " + t.javaClass.simpleName + " " + t.message)
        }
    }

    fun ensureHome(context: Context): Boolean {
        disableStockHome(context)
        if (isHome(context)) {
            if (!homeOkLogged) {
                homeOkLogged = true
                RadioLog.d("perms: home ok")
            }
            return true
        }
        homeOkLogged = false
        val was = currentHomePackage(context)
        val candidates = homeCandidates(context).size
        val assigned = assignHome(context)
        val now = isHome(context)
        RadioLog.d(
            "perms: home set assigned=" + assigned + " now=" + now +
                " was=" + was + " candidates=" + candidates
        )
        return now
    }

    fun accessibilityDeclared(context: Context): Boolean = try {
        val value = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: ""
        val name = StockGuardService::class.java.simpleName
        value.split(':').any { it.startsWith(context.packageName) && it.endsWith(name) }
    } catch (t: Throwable) {
        false
    }

    fun accessibility(context: Context): Int = when {
        accessibilityDeclared(context) && StockGuardService.connected -> ACCESS_ON
        accessibilityDeclared(context) -> ACCESS_DECLARED
        else -> ACCESS_OFF
    }

    fun accessibilityText(context: Context): String = when (accessibility(context)) {
        ACCESS_ON -> "Включены"
        ACCESS_DECLARED -> "Включены в системе, но не подключены"
        else -> "Выключены"
    }

    fun notificationsDeclared(context: Context): Boolean = try {
        val value = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners"
        ) ?: ""
        val name = MediaNotificationListener::class.java.simpleName
        value.split(':').any { it.startsWith(context.packageName) && it.endsWith(name) }
    } catch (t: Throwable) {
        false
    }

    fun notifications(context: Context): Int = when {
        notificationsDeclared(context) && MediaNotificationListener.isConnected() -> ACCESS_ON
        notificationsDeclared(context) -> ACCESS_DECLARED
        else -> ACCESS_OFF
    }

    fun notificationsText(context: Context): String = when (notifications(context)) {
        ACCESS_ON -> "Включён"
        ACCESS_DECLARED -> "Включён в системе, но не подключён"
        else -> "Выключен"
    }

    fun rebindAccessibility(context: Context): Boolean {
        if (accessibility(context) != ACCESS_DECLARED) return false
        return try {
            val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            val raw = Settings.Secure.getString(context.contentResolver, key) ?: ""
            val name = StockGuardService::class.java.simpleName
            val entries = raw.split(':').filter { it.isNotBlank() }
            val ours = entries.filter { it.startsWith(context.packageName) && it.endsWith(name) }
            if (ours.isEmpty()) return false
            val others = entries.filterNot { it in ours }
            Settings.Secure.putString(context.contentResolver, key, others.joinToString(":"))
            Settings.Secure.putString(context.contentResolver, key, (others + ours).joinToString(":"))
            RadioLog.d("perms: accessibility rebound requested")
            true
        } catch (t: Throwable) {
            RadioLog.d("perms: rebound failed " + t.javaClass.simpleName + " " + t.message)
            false
        }
    }

    fun openNotifications(context: Context) {
        try {
            context.startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"))
        } catch (t: Throwable) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (e: Throwable) {
            }
        }
    }

    fun openAccessibility(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        } catch (t: Throwable) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS))
            } catch (e: Throwable) {
            }
        }
    }
}
