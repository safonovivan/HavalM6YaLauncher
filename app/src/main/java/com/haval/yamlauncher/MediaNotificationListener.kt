package com.haval.yamlauncher

import android.content.ComponentName
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class MediaNotificationListener : NotificationListenerService() {

    override fun onCreate() {
        super.onCreate()
        instance = this
        notifyChanged()
    }

    override fun onDestroy() {
        instance = null
        notifyChanged()
        super.onDestroy()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        notifyChanged()
    }

    override fun onListenerDisconnected() {
        notifyChanged()
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        notifyChanged()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        super.onNotificationRemoved(sbn)
        notifyChanged()
    }

    fun sessions(): List<MediaController> = try {
        val manager = getSystemService(MEDIA_SESSION_SERVICE) as MediaSessionManager
        manager.getActiveSessions(ComponentName(this, MediaNotificationListener::class.java))
    } catch (t: Throwable) {
        emptyList()
    }

    companion object {
        @Volatile
        var instance: MediaNotificationListener? = null
            private set

        private val listeners = LinkedHashSet<() -> Unit>()

        fun addListener(listener: () -> Unit) {
            listeners.add(listener)
        }

        fun removeListener(listener: () -> Unit) {
            listeners.remove(listener)
        }

        fun isConnected(): Boolean = instance != null

        private fun notifyChanged() {
            listeners.toList().forEach { it() }
        }
    }
}
