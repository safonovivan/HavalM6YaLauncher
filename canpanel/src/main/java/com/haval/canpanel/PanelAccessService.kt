package com.haval.canpanel

import android.accessibilityservice.AccessibilityService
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

        fun isDeclared(context: Context): Boolean = try {
            val value = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: ""
            val name = PanelAccessService::class.java.simpleName
            value.split(':').any { it.startsWith(context.packageName) && it.endsWith(name) }
        } catch (t: Throwable) {
            false
        }

        fun rebindIfNeeded(context: Context): Boolean {
            if (instance != null) return false
            if (!isDeclared(context)) return false
            return try {
                val key = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
                val raw = Settings.Secure.getString(context.contentResolver, key) ?: ""
                val name = PanelAccessService::class.java.simpleName
                val entries = raw.split(':').filter { it.isNotBlank() }
                val ours = entries.filter { it.startsWith(context.packageName) && it.endsWith(name) }
                if (ours.isEmpty()) return false
                val others = entries.filterNot { it in ours }
                Settings.Secure.putString(context.contentResolver, key, others.joinToString(":"))
                Settings.Secure.putString(context.contentResolver, key, (others + ours).joinToString(":"))
                PanelLog.d("accessibility rebound requested")
                true
            } catch (t: Throwable) {
                PanelLog.d("accessibility rebound failed " + t.javaClass.simpleName + " " + t.message)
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
