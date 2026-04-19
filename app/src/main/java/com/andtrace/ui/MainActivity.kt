package com.andtrace.ui

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.andtrace.R
import com.andtrace.data.EventsRepository
import com.andtrace.data.RetentionWorker
import com.andtrace.data.db.EventEntity
import com.andtrace.data.usage.UsageEventsWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {

    private val usageAccessLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { /* no-op, we re-check in UI */ }

    private val authLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            setupContent()
        } else {
            // User cancelled or failed auth; close the app
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val workManager = WorkManager.getInstance(this)

        // Schedule periodic usage collection (every 15 minutes)
        val periodicWork = PeriodicWorkRequestBuilder<UsageEventsWorker>(15, TimeUnit.MINUTES).build()
        workManager.enqueueUniquePeriodicWork(
            "usage_events_collection",
            ExistingPeriodicWorkPolicy.KEEP,
            periodicWork
        )

        // Daily retention job to keep only the last 10 days
        val retentionWork = PeriodicWorkRequestBuilder<RetentionWorker>(1, TimeUnit.DAYS).build()
        workManager.enqueueUniquePeriodicWork(
            "event_retention",
            ExistingPeriodicWorkPolicy.KEEP,
            retentionWork
        )

        // Also run a one-time backfill immediately on first launch / after install
        val oneTimeWork = OneTimeWorkRequestBuilder<UsageEventsWorker>().build()
        workManager.enqueue(oneTimeWork)

        // Require system lock (PIN/pattern/password, often with fingerprint) before showing content
        maybeAuthenticateAndStart()
    }

    private fun setupContent() {
        setContent {
            AndTraceRoot(
                openUsageAccessSettings = {
                    val intent = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                    usageAccessLauncher.launch(intent)
                },
                openNotificationAccessSettings = {
                    val intent = Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
                    startActivity(intent)
                },
                openAccessibilitySettings = {
                    val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    startActivity(intent)
                }
            )
        }
    }

    private fun maybeAuthenticateAndStart() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
            setupContent()
            return
        }

        val keyguardManager = getSystemService(KEYGUARD_SERVICE) as KeyguardManager
        if (!keyguardManager.isDeviceSecure) {
            // No lock screen set up; just proceed.
            setupContent()
            return
        }

        val intent = keyguardManager.createConfirmDeviceCredentialIntent(
            "Unlock AndTrace",
            "Use your screen lock to open AndTrace"
        )

        if (intent != null) {
            authLauncher.launch(intent)
        } else {
            // Fallback if intent could not be created
            setupContent()
        }
    }
}

private class TimelineViewModel(
    private val context: Context,
    private val repo: EventsRepository
) : ViewModel() {

    private val maxHistoryDays = 30
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private var eventsJob: Job? = null
    private val _selectedDate = MutableStateFlow(LocalDate.now())
    private val _eventsForDate = MutableStateFlow<List<EventEntity>>(emptyList())
    private val zoneId: ZoneId = ZoneId.systemDefault()

    val selectedDate: StateFlow<LocalDate> = _selectedDate
    val eventsForDate: StateFlow<List<EventEntity>> = _eventsForDate

    init {
        refreshForDate(LocalDate.now())
    }

    private fun clampDate(date: LocalDate): LocalDate {
        val today = LocalDate.now(zoneId)
        val earliest = today.minusDays((maxHistoryDays - 1).toLong())
        return when {
            date.isAfter(today) -> today
            date.isBefore(earliest) -> earliest
            else -> date
        }
    }

    fun refreshForDate(date: LocalDate) {
        val clamped = clampDate(date)
        _selectedDate.value = clamped
        eventsJob?.cancel()
        eventsJob = scope.launch {
            repo.getEventsForDateFlow(clamped).collectLatest { events ->
                _eventsForDate.value = events
            }
        }
    }

    fun formatTime(millis: Long): String {
        val localTime = Instant.ofEpochMilli(millis).atZone(zoneId).toLocalTime()
        val formatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
        return localTime.format(formatter)
    }
}

@Composable
private fun AndTraceRoot(
    openUsageAccessSettings: () -> Unit,
    openNotificationAccessSettings: () -> Unit,
    openAccessibilitySettings: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val vm: TimelineViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                val repo = EventsRepository.getInstance(context)
                return TimelineViewModel(context, repo) as T
            }
        }
    )

    val selectedDate by vm.selectedDate.collectAsStateWithLifecycleCompat()
    val events by vm.eventsForDate.collectAsStateWithLifecycleCompat()

    var hasUsageAccess by remember { mutableStateOf(hasUsageAccess(context)) }

    LaunchedEffect(Unit) {
        hasUsageAccess = hasUsageAccess(context)
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .size(32.dp)
                            .padding(end = 8.dp),
                        shape = androidx.compose.foundation.shape.CircleShape,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                    ) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = androidx.compose.ui.res.painterResource(id = R.drawable.ic_launcher_foreground),
                                contentDescription = "AndTrace app icon",
                                tint = Color.Unspecified,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Text(
                        text = "AndTrace",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Section 1: app icon and name
                Spacer(modifier = Modifier.height(12.dp))
                Divider()
                Spacer(modifier = Modifier.height(12.dp))

                if (!hasUsageAccess) {
                    Text(
                        text = "To start collecting history, grant usage access.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 8.dp)
                    )
                    Spacer(modifier = Modifier.padding(12.dp))
                }

                // Section 2: permissions
                PermissionsRow(
                    hasUsageAccess = hasUsageAccess,
                    openUsageAccessSettings = openUsageAccessSettings,
                    openNotificationAccessSettings = openNotificationAccessSettings,
                    openAccessibilitySettings = openAccessibilitySettings
                )

                Spacer(modifier = Modifier.height(12.dp))
                Divider()
                Spacer(modifier = Modifier.height(12.dp))

                // Section 3: logs
                DateHeader(
                    selectedDate = selectedDate,
                    onChange = { vm.refreshForDate(it) }
                )

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Events (00:00 – 23:59)",
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn {
                    items(events) { event ->
                        EventRow(event = event, vm = vm)
                        Divider()
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionsRow(
    hasUsageAccess: Boolean,
    openUsageAccessSettings: () -> Unit,
    openNotificationAccessSettings: () -> Unit,
    openAccessibilitySettings: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Permissions",
            style = MaterialTheme.typography.labelMedium
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = openUsageAccessSettings) {
                Text("P1")
            }
            Button(onClick = openNotificationAccessSettings) {
                Text("P2")
            }
            Button(onClick = openAccessibilitySettings) {
                Text("P3")
            }
        }
    }
}

@Composable
private fun DateHeader(
    selectedDate: LocalDate,
    onChange: (LocalDate) -> Unit
) {
    val formatter = remember { DateTimeFormatter.ofPattern("EEE, d MMM yyyy") }
    val today = remember { LocalDate.now() }
    val earliestDate = remember { today.minusDays(29) }
    val isOnToday = selectedDate >= today
    val isOnEarliest = selectedDate <= earliestDate

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Button(
            onClick = { if (!isOnEarliest) onChange(selectedDate.minusDays(1)) },
            enabled = !isOnEarliest
        ) {
            Text("< Prev")
        }
        Text(
            text = selectedDate.format(formatter),
            style = MaterialTheme.typography.titleMedium
        )
        Button(
            onClick = { if (!isOnToday) onChange(selectedDate.plusDays(1)) },
            enabled = !isOnToday
        ) {
            Text("Next >")
        }
    }
}

@Composable
private fun EventRow(
    event: EventEntity,
    vm: TimelineViewModel
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Text(
            text = vm.formatTime(event.timestamp),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(end = 8.dp)
        )
        Column {
            Text(
                text = event.summary,
                style = MaterialTheme.typography.bodyMedium
            )
            event.appName?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun StatsSection(events: List<EventEntity>) {
    if (events.isEmpty()) {
        Text(
            text = "No data for this day yet.",
            style = MaterialTheme.typography.bodySmall
        )
        return
    }

    val totalEvents = events.size
    val unlocks = events.count { it.eventType == "UNLOCK" }
    val screenOns = events.count { it.eventType == "SCREEN_ON" }
    val appOpens = events.count { it.eventType == "APP_OPEN" }
    val notifications = events.count { it.eventType.startsWith("NOTIFICATION_") }

    val firstTimestamp = events.minOf { it.timestamp }
    val lastTimestamp = events.maxOf { it.timestamp }
    val activeMinutes = ((lastTimestamp - firstTimestamp) / (60_000L)).coerceAtLeast(0)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Stats",
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Active window: ~$activeMinutes min between first and last event",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "Unlocks: $unlocks • Screen on: $screenOns",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "App opens: $appOpens • Notifications: $notifications",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "Total events: $totalEvents",
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
private fun <T> StateFlow<T>.collectAsStateWithLifecycleCompat(): androidx.compose.runtime.State<T> {
    // Simple wrapper: in this minimal sample we don't pull in lifecycle-runtime-compose
    val initial = value
    val state = remember { mutableStateOf(initial) }
    LaunchedEffect(this) {
        collect { state.value = it }
    }
    return state
}

private fun hasUsageAccess(context: Context): Boolean {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = appOps.checkOpNoThrow(
        "android:get_usage_stats",
        android.os.Process.myUid(),
        context.packageName
    )
    return mode == AppOpsManager.MODE_ALLOWED
}

