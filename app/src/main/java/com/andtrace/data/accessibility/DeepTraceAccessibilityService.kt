package com.andtrace.data.accessibility

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import com.andtrace.data.EventSource
import com.andtrace.data.EventsRepository
import com.andtrace.data.db.EventEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class DeepTraceAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return

        val repo = EventsRepository.getInstance(applicationContext)
        val packageName = event.packageName?.toString()
        val appName = repo.resolveAppName(packageName)

        val typeLabel = when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> "VIEW_CLICKED"
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> "TEXT_CHANGED"
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> "WINDOW_STATE_CHANGED"
            else -> "OTHER"
        }

        val textSnippet = event.text?.joinToString(" ")?.take(120)
        val summary = buildString {
            append(typeLabel.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() })
            if (appName != null) append(" in $appName")
            if (!textSnippet.isNullOrBlank()) append(": \"$textSnippet\"")
        }

        val entity = EventEntity(
            timestamp = event.eventTime,
            eventType = "ACCESSIBILITY_$typeLabel",
            appPackage = packageName,
            appName = appName,
            source = EventSource.ACCESSIBILITY.name,
            confidence = 60,
            summary = summary,
            rawPayload = null
        )

        serviceScope.launch {
            repo.recordAccessibilityEvent(entity)
        }
    }

    override fun onInterrupt() {
        // No-op
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}

