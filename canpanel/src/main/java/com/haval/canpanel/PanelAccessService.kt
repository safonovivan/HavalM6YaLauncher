package com.haval.canpanel

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

class PanelAccessService : AccessibilityService() {

    companion object {
        @Volatile
        private var instance: PanelAccessService? = null

        fun back(): Boolean = try {
            instance?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) ?: false
        } catch (t: Throwable) {
            false
        }

        fun ensureAccessibility(context: Context): Boolean {
            if (instance != null) return false
            if (!PanelPrefs.backOnClock(context)) return false
            return try {
                val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                val raw = Settings.Secure.getString(context.contentResolver, key) ?: ""
                val entries = raw.split(':').filter { it.isNotBlank() }
                val name = PanelAccessService::class.java.simpleName
                if (entries.any { it.startsWith(context.packageName) && it.endsWith(name) }) return false
                val component = ComponentName(context.packageName, PanelAccessService::class.java.name)
                    .flattenToShortString()
                Settings.Secure.putString(context.contentResolver, key, (entries + component).joinToString(":"))
                PanelLog.d("accessibility restored")
                true
            } catch (t: Throwable) {
                PanelLog.d("accessibility restore failed " + t.javaClass.simpleName + " " + t.message)
                false
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }
}
