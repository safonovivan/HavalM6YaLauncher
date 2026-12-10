package com.haval.yamlauncher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

class StockGuardService : AccessibilityService() {

    companion object {
        const val ACTION_NAV_STATE = "com.haval.navstate"
        private const val NAV_PACKAGE = "ru.yandex.yandexnavi"
        private const val PANEL_PACKAGE = "com.haval.canpanel"
        private const val RADIO_PACKAGE = "com.adayo.ora.radio"
        private const val PLAYER_PACKAGE = "com.adayo.media"
        private const val CAMERA_PACKAGE = "com.adayo.avm"
        private const val RESTORE_DELAY_MS = 500L

        @Volatile
        var connected = false
            private set

        private val connectionListeners = LinkedHashSet<() -> Unit>()

        fun addConnectionListener(listener: () -> Unit) {
            connectionListeners.add(listener)
        }

        fun removeConnectionListener(listener: () -> Unit) {
            connectionListeners.remove(listener)
        }

        private fun notifyConnection() {
            connectionListeners.toList().forEach { it() }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private var launcherShownSinceStart = false
    private var connectCheckPending = false
    private var restorePending = false
    private var lastNavPackage: String? = null
    private var lastWindowsFg: String? = null

    @Volatile
    private var topPackage: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        connected = true
        notifyConnection()
        if (!RadioLog.ready()) RadioLog.init(this)
        launcherShownSinceStart = MainActivity.launcherVisible
        RadioLog.d("guard: connected launcherVisible=" + MainActivity.launcherVisible)
        connectCheckPending = true
        handler.post {
            if (connectCheckPending && resolveForeground("connect")) connectCheckPending = false
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val type = event?.eventType ?: return
        if (type != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            type != AccessibilityEvent.TYPE_WINDOWS_CHANGED
        ) {
            return
        }
        if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            if (connectCheckPending && resolveForeground("windows")) connectCheckPending = false
            if (lastNavPackage != CAMERA_PACKAGE) return
            val fg = actualForeground() ?: return
            if (fg != lastWindowsFg) {
                lastWindowsFg = fg
                RadioLog.d("guard: windows fg=" + fg)
            }
            if (fg == CAMERA_PACKAGE || fg == lastNavPackage) return
            reportNav(fg)
            handle(fg)
            return
        }
        if (MainActivity.launcherVisible) launcherShownSinceStart = true
        val pkg = event.packageName?.toString() ?: return
        if (pkg != topPackage) topPackage = pkg
        RadioLog.d("guard: event pkg=" + pkg)
        if (connectCheckPending && resolveForeground("event")) connectCheckPending = false
        val fg = actualForeground() ?: pkg
        reportNav(fg)
        handle(fg)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        connected = false
        notifyConnection()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = false
        notifyConnection()
        super.onDestroy()
    }

    private fun resolveForeground(source: String): Boolean {
        if (MainActivity.launcherVisible) {
            RadioLog.d("guard: resolve skipped, launcher visible")
            return true
        }
        val pkg = actualForeground()
        RadioLog.d("guard: resolve " + source + " fg=" + pkg)
        if (pkg == null) return false
        reportNav(pkg)
        handle(pkg)
        return true
    }

    private fun foregroundPackage(): String? = try {
        rootInActiveWindow?.packageName?.toString()
            ?: windows.firstOrNull { it.isFocused }?.root?.packageName?.toString()
            ?: topPackage
    } catch (t: Throwable) {
        topPackage
    }

    private fun actualForeground(): String? {
        val fg = foregroundPackage()
        val overlays = HashSet<String>()
        try {
            for (w in windows) {
                if (w.type == AccessibilityWindowInfo.TYPE_APPLICATION) continue
                w.root?.packageName?.toString()?.let { overlays.add(it) }
            }
        } catch (t: Throwable) {
        }
        if (fg == null || !overlays.contains(fg)) return fg
        try {
            for (w in windows) {
                if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val pkg = w.root?.packageName?.toString() ?: continue
                if (overlays.contains(pkg)) continue
                if (pkg == PANEL_PACKAGE || pkg == "com.haval.floating") continue
                return pkg
            }
        } catch (t: Throwable) {
        }
        return fg
    }

    private fun reportNav(pkg: String) {
        if (pkg == "android" || pkg == "com.android.systemui" ||
            pkg == "com.haval.canpanel" || pkg == "com.haval.floating") {
            RadioLog.d("guard: nav skip " + pkg)
            return
        }
        val nav = pkg == NAV_PACKAGE
        RadioLog.d("guard: nav=" + nav + " " + pkg)
        lastNavPackage = pkg
        try {
            sendBroadcast(Intent(ACTION_NAV_STATE).apply {
                setPackage(PANEL_PACKAGE)
                putExtra("nav", nav)
            })
        } catch (t: Throwable) {
        }
    }

    private fun handle(pkg: String) {
        if (MainActivity.launcherVisible) return
        val mode = when (pkg) {
            RADIO_PACKAGE -> SettingsStore.stockRadioMode(this)
            PLAYER_PACKAGE -> SettingsStore.stockPlayerMode(this)
            else -> return
        }
        RadioLog.d("guard: stock pkg=" + pkg + " mode=" + mode + " shownSinceStart=" + launcherShownSinceStart)
        if (mode == SettingsStore.STOCK_ALWAYS || !launcherShownSinceStart) {
            restoreLauncher()
        }
    }

    private fun restoreLauncher() {
        if (restorePending) return
        restorePending = true
        handler.postDelayed({
            restorePending = false
            performGlobalAction(GLOBAL_ACTION_HOME)
        }, RESTORE_DELAY_MS)
    }
}
