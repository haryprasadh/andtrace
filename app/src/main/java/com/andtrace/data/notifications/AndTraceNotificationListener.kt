package com.andtrace.data.notifications

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.andtrace.data.EventSource
import com.andtrace.data.EventsRepository
import com.andtrace.data.db.EventEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AndTraceNotificationListener : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        sbn ?: return

        val repo = EventsRepository.getInstance(applicationContext)
        val n = sbn.notification
        val extras = n.extras

        val appPackage = sbn.packageName
        val appName = repo.resolveAppName(appPackage)
        val title = extras.getCharSequence("android.title")?.toString()
        val text = extras.getCharSequence("android.text")?.toString()

        val summary = buildString {
            append("Notification from ${appName ?: appPackage}")
            if (!title.isNullOrBlank()) append(": $title")
            if (!text.isNullOrBlank()) append(" – $text")
        }

        val event = EventEntity(
            timestamp = sbn.postTime,
            eventType = "NOTIFICATION_POSTED",
            appPackage = appPackage,
            appName = appName,
            source = EventSource.NOTIFICATIONS.name,
            confidence = 100,
            summary = summary,
            rawPayload = null
        )

        serviceScope.launch {
            repo.recordNotificationEvent(event)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}

