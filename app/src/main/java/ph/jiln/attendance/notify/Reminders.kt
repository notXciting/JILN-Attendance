package ph.jiln.attendance.notify

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import ph.jiln.attendance.MainActivity
import ph.jiln.attendance.R
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.NotificationPlanner
import ph.jiln.attendance.data.ReminderPlan
import ph.jiln.attendance.data.SettingsRepository
import ph.jiln.attendance.data.ShortcutRoutes
import ph.jiln.attendance.data.WidgetModel
import ph.jiln.attendance.data.WidgetState
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Opt-in reminders kept entirely on this phone (Q1): a single daily local
 * alarm runs [ReminderReceiver], which posts whichever reminders are due.
 * Nothing is sent over a network — the app has no internet permission.
 */
object ReminderScheduler {
    private const val REQUEST_CODE = 4217
    const val ACTION_CHECK = "ph.jiln.attendance.action.REMINDER_CHECK"

    fun schedule(context: Context, settings: AppSettings) {
        val app = context.applicationContext
        val manager = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pending = pendingIntent(app)
        manager.cancel(pending)
        if (!NotificationPlanner.anyEnabled(settings)) return
        val triggerAt = NotificationPlanner.nextTriggerMillis(
            LocalDateTime.now(), settings.notifyTimeMinutes
        )
        runCatching {
            manager.setInexactRepeating(
                AlarmManager.RTC_WAKEUP, triggerAt, AlarmManager.INTERVAL_DAY, pending
            )
        }
    }

    private fun pendingIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_CHECK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
}

/** Posts local notifications for the reminders that are due today. */
object ReminderNotifier {
    const val CHANNEL_ID = "jiln_reminders"
    private const val ID_SERVICE = 7101
    private const val ID_BIRTHDAYS = 7102
    private const val ID_BACKUP = 7103
    private const val ID_PACKET = 7104
    private const val ID_TEST = 7105

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Reminders",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Service day, birthdays, backup overdue and weekly packet reminders"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun post(context: Context, plan: ReminderPlan, settings: AppSettings) {
        ensureChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (plan.serviceToday) {
            val day = DateUtils.dayName(settings.weeklyServiceDay)
            notify(
                context, manager, ID_SERVICE,
                "Today is $day service",
                "Open JILN Attendance to take attendance.",
                null
            )
        }
        if (plan.birthdays.isNotEmpty()) {
            val text = if (plan.birthdays.size == 1) {
                "Happy birthday, ${plan.birthdays.first()}!"
            } else {
                "Happy birthday to " + plan.birthdays.dropLast(1).joinToString(", ") +
                    " and " + plan.birthdays.last() + "!"
            }
            notify(context, manager, ID_BIRTHDAYS, "Birthday today", text, null)
        }
        if (plan.backupOverdue) {
            notify(
                context, manager, ID_BACKUP,
                "Backup overdue",
                "It has been more than ${NotificationPlanner.BACKUP_OVERDUE_DAYS} days since the last backup. Open Settings → Backup to save one.",
                null
            )
        }
        if (plan.packetDay) {
            notify(
                context, manager, ID_PACKET,
                "Weekly packet reminder",
                "Build this week's shepherd packet from Export → Packets.",
                null
            )
        }
    }

    /** A sample notification so the user can check reminders really show. */
    fun postTest(context: Context) {
        ensureChannel(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        notify(
            context, manager, ID_TEST,
            "Reminders are on",
            "This is what a JILN Attendance reminder looks like. Everything stays on this phone.",
            null
        )
    }

    private fun notify(
        context: Context,
        manager: NotificationManager,
        id: Int,
        title: String,
        text: String,
        dataUri: String?
    ) {
        val intent = Intent(context, MainActivity::class.java).apply {
            if (dataUri != null) setData(android.net.Uri.parse(dataUri))
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pending = PendingIntent.getActivity(
            context, id, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = Notification.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_jiln)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(pending)
        runCatching { manager.notify(id, builder.build()) }
    }
}

/** Daily alarm target: reads settings + the stored snapshot, posts what is due. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                runBlocking {
                    val settings = SettingsRepository(app).settings.first()
                    if (!settings.onboardingDone || settings.demoActive) return@runBlocking
                    if (!NotificationPlanner.anyEnabled(settings)) return@runBlocking
                    val snapshot = WidgetState.read(app)
                    val plan = NotificationPlanner.plan(
                        today = LocalDate.now(),
                        weeklyServiceDay = settings.weeklyServiceDay,
                        notifyService = settings.notifyServiceReminder,
                        notifyBirthdays = settings.notifyBirthdays,
                        notifyBackupOverdue = settings.notifyBackupOverdue,
                        notifyPacket = settings.notifyPacketReminder,
                        hasBackupFolder = settings.hasFolder,
                        lastBackupAt = settings.lastBackupAt,
                        birthdays = snapshot?.birthdays ?: emptyList()
                    )
                    if (!plan.isEmpty) ReminderNotifier.post(app, plan, settings)
                }
            } catch (_: Throwable) {
                // A reminder that cannot be posted must never crash the app.
            } finally {
                pending.finish()
            }
        }.apply { name = "jiln-reminder"; isDaemon = true }.start()
    }
}

/** Re-arms the daily alarm after a phone restart (declared with RECEIVE_BOOT_COMPLETED). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val app = context.applicationContext
        val pending = goAsync()
        Thread {
            try {
                runBlocking {
                    val settings = SettingsRepository(app).settings.first()
                    ReminderScheduler.schedule(app, settings)
                }
            } catch (_: Throwable) {
            } finally {
                pending.finish()
            }
        }.apply { name = "jiln-boot"; isDaemon = true }.start()
    }
}
