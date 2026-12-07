package com.example.speechpractice.data

import android.app.backup.BackupAgentHelper
import android.app.backup.FullBackupDataOutput

/** SET-11 / TEC-10: app data goes into normal device backups unless an adult switches it off. */
class AppBackupAgent : BackupAgentHelper() {
    override fun onFullBackup(data: FullBackupDataOutput) {
        val off = try {
            Repo(Db(this)).setting(Settings.BACKUPS) == "off"
        } catch (_: Exception) {
            false
        }
        if (!off) super.onFullBackup(data)
    }
}

/** Device-level setting keys. */
object Settings {
    const val SETUP_DONE = "setup_done"
    const val BAR_SIDE = "scoring_bar_side" // left | right (SET-08)
    const val PIN = "pin" // salted hash (SET-09)
    const val PIN_RECOVERY = "pin_recovery"
    const val SWITCHING = "profile_switching" // children | adults (SET-10)
    const val BACKUPS = "backups" // on | off (SET-11)
    const val REMINDER_HOUR = "reminder_hour" // hour of the day for the daily practice reminder, or absent for none
    const val LOCKED_PROFILE = "locked_profile" // PRF-05
    const val LAST_PROFILE = "last_profile"
    fun seenGame(profileId: String, gameId: String) = "seen:$profileId:$gameId"
    const val COACH_AUTO = "coach_auto" // off once "Don't show again" is pressed on a coaching card; absent = on
    fun coachShown(soundId: String) = "coach_shown:$soundId"
    const val SESSION_SCORED = "session_scored" // off when planned sessions start without grown-up scoring; absent = on
}
