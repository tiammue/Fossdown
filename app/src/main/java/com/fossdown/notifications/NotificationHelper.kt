package com.fossdown.notifications

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.fossdown.FossdownApp
import com.fossdown.R
import com.fossdown.data.EventMode
import com.fossdown.data.ProgressEvent
import com.fossdown.domain.ProgressCalculator
import com.fossdown.ui.MainActivity
import com.fossdown.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

object NotificationHelper {
    const val CHANNEL_EVENTS = "event_reminders"
    const val ACTION_CHECK_REMINDERS = "com.fossdown.ACTION_CHECK_REMINDERS"
    const val EXTRA_EVENT_ID = "com.fossdown.EXTRA_EVENT_ID"
    private const val PREFS_NOTIFIED = "fossdown_notified_events"
    private const val ALARM_REQUEST_CODE = 4401

    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_EVENTS,
            "Event reminders",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Reminders for countdowns and milestones"
        }
        manager.createNotificationChannel(channel)
    }

    suspend fun checkAndSchedule(context: Context) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val app = appContext as? FossdownApp ?: return@withContext
        val events = app.repository.getActive()
        val now = System.currentTimeMillis()
        notifyDueEvents(appContext, events, now)
        scheduleNextAlarm(appContext, events, now)
    }

    fun scheduleAsync(context: Context) {
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { checkAndSchedule(appContext) }
        }
    }

    private fun notifyDueEvents(context: Context, events: List<ProgressEvent>, now: Long) {
        val prefs = context.getSharedPreferences(PREFS_NOTIFIED, Context.MODE_PRIVATE)
        val dayMs = TimeUnit.DAYS.toMillis(1)
        val editor = prefs.edit()
        var dirty = false

        events.forEach { event ->
            if (event.mode == EventMode.COUNT_UP && event.endEpochMillis == null) return@forEach
            if (!event.notifyDayBefore && !event.notifyOnComplete) return@forEach

            val end = event.endEpochMillis ?: return@forEach
            val snap = ProgressCalculator.snapshot(event, now)
            val completeKey = "complete_${event.id}_$end"
            val dayBeforeKey = "daybefore_${event.id}_$end"

            when {
                event.notifyOnComplete && snap.isComplete -> {
                    if (!prefs.getBoolean(completeKey, false)) {
                        show(
                            context = context,
                            notificationId = (event.id * 2L).toInt(),
                            eventId = event.id,
                            title = event.title,
                            body = "Complete — nice work!"
                        )
                        editor.putBoolean(completeKey, true)
                        dirty = true
                    }
                }
                event.notifyDayBefore &&
                    snap.remainingMillis in 1 until dayMs &&
                    event.mode != EventMode.COUNT_UP -> {
                    if (!prefs.getBoolean(dayBeforeKey, false)) {
                        show(
                            context = context,
                            notificationId = (event.id * 2L + 1L).toInt(),
                            eventId = event.id,
                            title = event.title,
                            body = "Less than a day left"
                        )
                        editor.putBoolean(dayBeforeKey, true)
                        dirty = true
                    }
                }
            }
        }
        if (dirty) editor.apply()
    }

    private fun scheduleNextAlarm(context: Context, events: List<ProgressEvent>, now: Long) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val dayMs = TimeUnit.DAYS.toMillis(1)
        val nextTrigger = events
            .asSequence()
            .filter { it.endEpochMillis != null && (it.notifyDayBefore || it.notifyOnComplete) }
            .flatMap { event ->
                val end = event.endEpochMillis!!
                sequence {
                    if (event.notifyDayBefore && event.mode != EventMode.COUNT_UP) {
                        val dayBeforeAt = end - dayMs
                        if (dayBeforeAt > now) yield(dayBeforeAt)
                    }
                    if (event.notifyOnComplete && end > now) {
                        yield(end)
                    }
                }
            }
            .minOrNull()

        val intent = Intent(context, ReminderReceiver::class.java).apply {
            action = ACTION_CHECK_REMINDERS
        }
        val pending = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (nextTrigger == null) {
            alarmManager.cancel(pending)
            return
        }
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            nextTrigger,
            pending
        )
    }

    private fun show(
        context: Context,
        notificationId: Int,
        eventId: Long,
        title: String,
        body: String
    ) {
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            putExtra(EXTRA_EVENT_ID, eventId)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            context,
            notificationId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_EVENTS)
            .setSmallIcon(R.drawable.ic_flag)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(contentIntent)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(notificationId, notification)
        } catch (_: SecurityException) {
            // Notification permission may be denied on Android 13+.
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pending = goAsync()
        val appContext = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                NotificationHelper.checkAndSchedule(appContext)
                WidgetUpdater.refreshAllSuspend(appContext)
            } finally {
                pending.finish()
            }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED ||
            action == Intent.ACTION_DATE_CHANGED
        ) {
            val pending = goAsync()
            val appContext = context.applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    WidgetUpdater.refreshAllSuspend(appContext)
                    NotificationHelper.checkAndSchedule(appContext)
                } finally {
                    pending.finish()
                }
            }
        }
    }
}
