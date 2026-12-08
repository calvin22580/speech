package com.example.speechpractice.data

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import com.example.speechpractice.MainActivity
import com.example.speechpractice.R
import com.example.speechpractice.SpeechApp
import com.example.speechpractice.core.AdultSettings
import com.example.speechpractice.core.Reminders
import java.util.Calendar

/**
 * The grown-up's practice reminder (Update Brief 4, 2.11): off by default, at the time and on the days chosen in
 * Settings, with friendly wording ("Time for a quick 3-minute practice with Alfie?"). It is made on the device (nothing
 * is sent from anywhere) and is skipped on a day when the practice has already happened. One alarm is set for the next
 * reminder; when it goes off, the one after is set.
 */
object Reminder {
    const val CHANNEL = "practice"
    /** The alarm may go off up to this long after the chosen time, so the system can save battery. */
    private const val WINDOW_MS = 10 * 60_000L

    fun allowed(context: Context) =
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Saves the time and days (null minutes: off), and drops the hour-only setting from before this update. */
    fun save(repo: Repo, minutes: Int?, days: Set<Int>) {
        val m = AdultSettings(reminderMinutes = minutes, reminderDays = days).toMap()
        repo.setSetting(AdultSettings.REMINDER_TIME, m[AdultSettings.REMINDER_TIME])
        repo.setSetting(AdultSettings.REMINDER_DAYS, m[AdultSettings.REMINDER_DAYS])
        repo.setSetting(AdultSettings.LEGACY_REMINDER_HOUR, null)
    }

    private fun intent(context: Context) = PendingIntent.getBroadcast(
        context, 1, Intent(context, ReminderReceiver::class.java).setAction("com.example.speechpractice.REMIND"),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Sets the next reminder from the saved settings, or cancels it when the reminder is off. Safe to call every time the app starts. */
    fun schedule(context: Context, repo: Repo) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = intent(context)
        alarms.cancel(pending)
        val s = repo.adultSettings()
        val minutes = s.reminderMinutes ?: return
        val now = Calendar.getInstance()
        val today = "%04d-%02d-%02d".format(now.get(Calendar.YEAR), now.get(Calendar.MONTH) + 1, now.get(Calendar.DAY_OF_MONTH))
        val day = Reminders.upcoming(s, today, now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE), false, 1).firstOrNull() ?: return
        val (y, m, d) = day.split("-").map { it.toInt() }
        val at = Calendar.getInstance().apply { clear(); set(y, m - 1, d, minutes / 60, minutes % 60, 0) }
        alarms.setWindow(AlarmManager.RTC_WAKEUP, at.timeInMillis, WINDOW_MS, pending)
    }

    fun show(context: Context, text: String) {
        if (!allowed(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Practice reminder", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        // On a locked screen the child's name is left out.
        val onLockScreen = NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(Reminders.TITLE).setContentText(Reminders.message(emptyList())).build()
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(Reminders.TITLE)
            .setContentText(text)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(onLockScreen)
            .setContentIntent(open).setAutoCancel(true).build()
        manager.notify(1, n)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val state = (context.applicationContext as? SpeechApp)?.state ?: return
        // Line up the next one first, whatever happens today.
        Reminder.schedule(context, state.repo)
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) return
        val s = state.repo.adultSettings()
        if (!Reminders.onDay(s, state.today())) return
        val profiles = state.repo.profiles()
        val named = Reminders.named(profiles, state.lockedProfileId)
        val since = state.startOfTodayMs()
        val practised = profiles.filter { state.repo.trialsSince(it.id, since) > 0 }.map { it.id }.toSet()
        if (Reminders.alreadyPractised(named.map { it.id }, practised)) return
        Reminder.show(context, Reminders.message(named.map { it.nickname }))
    }
}
