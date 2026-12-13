package com.avtgelt.marmaroty.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.app.NotificationManagerCompat

/**
 * The stopwatch or timer an automation started ("Kronometre kur" / "Zamanlayıcı kur"), shared by
 * [AutomationRunner] (starts it and posts its notification) and the trip panel (shows it as a
 * card, Figma 676:290, and can stop it). One at a time: a new one replaces the old. Kept in
 * SharedPreferences so the panel finds it again after a rotation or a process restart; the
 * panel listens to [PREFS] for changes.
 */
object AutomationClock {

    enum class Kind { STOPWATCH, TIMER }

    /** [startedAt] / [endsAt] are wall-clock millis; [endsAt] is 0 for a stopwatch. */
    data class Clock(val kind: Kind, val startedAt: Long, val endsAt: Long, val ruleId: String, val notificationId: Int)

    const val PREFS = "automation_clock"
    private const val KEY_KIND = "kind"
    private const val KEY_STARTED = "started_at"
    private const val KEY_ENDS = "ends_at"
    private const val KEY_RULE = "rule_id"
    private const val KEY_NOTIFICATION = "notification_id"
    private const val STOPWATCH_MAX_MS = 12 * 60 * 60 * 1000L

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun start(context: Context, kind: Kind, startedAt: Long, endsAt: Long, ruleId: String, notificationId: Int) {
        prefs(context).edit()
            .putString(KEY_KIND, kind.name)
            .putLong(KEY_STARTED, startedAt)
            .putLong(KEY_ENDS, endsAt)
            .putString(KEY_RULE, ruleId)
            .putInt(KEY_NOTIFICATION, notificationId)
            .apply()
    }

    /** The running clock, or null. A timer that has reached zero counts as finished. */
    fun current(context: Context): Clock? {
        val p = prefs(context)
        val kind = p.getString(KEY_KIND, null)?.let { runCatching { Kind.valueOf(it) }.getOrNull() } ?: return null
        val clock = Clock(kind, p.getLong(KEY_STARTED, 0L), p.getLong(KEY_ENDS, 0L), p.getString(KEY_RULE, "").orEmpty(), p.getInt(KEY_NOTIFICATION, 0))
        val now = System.currentTimeMillis()
        // A stopwatch whose notification was swiped away would otherwise stay forever
        val stale = kind == Kind.STOPWATCH && now - clock.startedAt > STOPWATCH_MAX_MS
        if ((kind == Kind.TIMER && now >= clock.endsAt) || stale) {
            clear(context)
            return null
        }
        return clock
    }

    /** The X on the card: the notification goes, and a timer's "time's up" alarm is cancelled. */
    fun stop(context: Context) {
        val clock = current(context)
        clear(context)
        clock ?: return
        NotificationManagerCompat.from(context).cancel(clock.notificationId)
        if (clock.kind == Kind.TIMER) {
            // Same request code and component as AutomationRunner.timer (extras don't count)
            val app = context.applicationContext
            PendingIntent.getBroadcast(
                app, clock.ruleId.hashCode(), Intent(app, AutomationTimerReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )?.let { pending ->
                app.getSystemService(AlarmManager::class.java).cancel(pending)
                pending.cancel()
            }
        }
    }

    fun clear(context: Context) {
        prefs(context).edit().clear().apply()
    }
}
