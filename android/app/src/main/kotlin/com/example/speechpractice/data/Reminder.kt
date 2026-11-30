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
import java.util.Calendar

/**
 * The optional daily practice reminder: one quiet notification for the grown-up at the time they chose. It is made on
 * the device (nothing is sent from anywhere), never names a child, and is skipped on days when someone has already practised.
 */
object Reminder {
    const val CHANNEL = "practice"
    val hours = listOf(8 to "Morning (8:00)", 16 to "After school (4:00)", 18 to "Evening (6:00)")

    fun hour(repo: Repo): Int? = repo.setting(Settings.REMINDER_HOUR)?.toIntOrNull()

    fun allowed(context: Context) =
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun intent(context: Context) = PendingIntent.getBroadcast(
        context, 1, Intent(context, ReminderReceiver::class.java).setAction("com.example.speechpractice.REMIND"),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Sets, moves or (with null) cancels the daily reminder. Safe to call every time the app starts. */
    fun schedule(context: Context, hour: Int?) {
        val alarms = context.getSystemService(AlarmManager::class.java) ?: return
        val pending = intent(context)
        alarms.cancel(pending)
        if (hour == null) return
        val first = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        alarms.setInexactRepeating(AlarmManager.RTC, first.timeInMillis, AlarmManager.INTERVAL_DAY, pending)
    }

    fun show(context: Context) {
        if (!allowed(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Practice reminder", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 2, Intent(context, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle("Speech practice")
            .setContentText("A few minutes of practice today? Pip is ready when you are.")
            .setContentIntent(open).setAutoCancel(true).build()
        manager.notify(1, n)
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val state = (context.applicationContext as? SpeechApp)?.state ?: return
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Reminder.schedule(context, Reminder.hour(state.repo))
            return
        }
        if (Reminder.hour(state.repo) == null) return
        val since = state.startOfTodayMs()
        val practisedToday = state.repo.profiles().any { state.repo.trialsSince(it.id, since) > 0 }
        if (!practisedToday) Reminder.show(context)
    }
}
