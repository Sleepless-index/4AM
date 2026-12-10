package app.rollover

import android.app.*
import android.content.*
import android.os.Build
import android.graphics.drawable.Icon
import java.time.Duration
import java.time.Instant

private const val CHANNEL = "resets"

object Reminders {
    private fun pi(ctx: Context, code: Int, i: Intent = Intent(ctx, ResetReceiver::class.java), create: Boolean = true) =
        PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_IMMUTABLE or
            if (create) PendingIntent.FLAG_UPDATE_CURRENT else PendingIntent.FLAG_NO_CREATE)

    /** Stable request code per reminder; extras don't count when Android matches PendingIntents. */
    private fun code(tag: String) = 1000 + (tag.hashCode() and 0x7fffffff) % 1_000_000
    private fun resetTag(g: Game, weekly: Boolean, lead: Long) = "${g.id}:$weekly:$lead"
    private fun cycleTag(g: Game, c: Cycle, lead: Long) = "${g.id}:${c.name}:$lead"

    fun canExact(ctx: Context) = Build.VERSION.SDK_INT < 31 || ctx.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    fun setAlarm(ctx: Context, at: Instant, p: PendingIntent) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        if (canExact(ctx)) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), p)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), p)
    }

    private fun cancelCode(ctx: Context, code: Int) =
        pi(ctx, code, create = false)?.let { ctx.getSystemService(AlarmManager::class.java).cancel(it); it.cancel() }

    fun cancelReset(ctx: Context, g: Game, weekly: Boolean, lead: Long) = cancelCode(ctx, code(resetTag(g, weekly, lead)))
    fun cancelCycle(ctx: Context, g: Game, c: Cycle, lead: Long) = cancelCode(ctx, code(cycleTag(g, c, lead)))

    fun scheduleAll(ctx: Context) {
        Settings.init(ctx)
        if (!Settings.flag("codes-v2")) { (0..49).forEach { cancelCode(ctx, it) }; (100..149).forEach { cancelCode(ctx, it) }; Settings.setFlag("codes-v2") }
        val now = Instant.now()
        GAMES.forEach { g ->
            listOf(false, true).forEach { weekly ->
                val at = g.reset(weekly).next(now)
                Settings.leads(g, weekly).forEach { lead ->
                    val fire = at.minusSeconds(lead * 60)
                    if (!fire.isAfter(now)) return@forEach // already passed; rescheduled after the reset fires
                    val i = Intent(ctx, ResetReceiver::class.java).putExtra("game", g.id).putExtra("weekly", weekly).putExtra("lead", lead)
                    setAlarm(ctx, fire, pi(ctx, code(resetTag(g, weekly, lead)), i))
                }
            }
            g.cycles.forEach { c ->
                val at = g.next(c, now) ?: return@forEach
                Settings.leads(g, c).forEach { lead ->
                    val fire = at.minusSeconds(lead * 60)
                    if (!fire.isAfter(now)) return@forEach
                    val i = Intent(ctx, ResetReceiver::class.java).putExtra("game", g.id).putExtra("cycle", c.name).putExtra("lead", lead)
                    setAlarm(ctx, fire, pi(ctx, code(cycleTag(g, c, lead)), i))
                }
            }
        }
    }

    fun channel(ctx: Context) = ctx.getSystemService(NotificationManager::class.java)
        .createNotificationChannel(NotificationChannel(CHANNEL, "Reset reminders", NotificationManager.IMPORTANCE_DEFAULT))

    fun notify(ctx: Context, g: Game, weekly: Boolean, lead: Long, cycle: String? = null) {
        channel(ctx)
        if (cycle != null) {
            val c = g.cycles.find { it.name == cycle } ?: return
            val at = g.next(c, Instant.now())
            return if (lead > 0 && at != null) post(ctx, g, 2, "${g.short}: $cycle resets in ${countdown(Duration.between(Instant.now(), at))}", "Finish your clears before the cycle ends.")
                   else post(ctx, g, 2, "${g.short}: $cycle has reset", "A new cycle is open.")
        }
        val kind = if (weekly) "weekly" else "daily"
        val left = Checklist(ctx).left(g, weekly)
        val now = Instant.now()
        val slot = if (weekly) 1 else 0
        val actions = mutableListOf<Notification.Action>()
        val (title, text) = if (lead > 0) {
            val at = g.reset(weekly).next(now)
            val remaining = Duration.between(now, at)
            if (left > 0) actions += action(ctx, g, weekly, ACTION_DONE, "Done", android.R.drawable.checkbox_on_background, true)
            // Snooze never lands past the reset: fires 30m later or 5m before reset, whichever comes first
            if (remaining >= Duration.ofMinutes(15)) actions += action(ctx, g, weekly, ACTION_SNOOZE, "Snooze", android.R.drawable.ic_lock_idle_alarm, true)
            "${g.short} $kind reset in ${countdown(remaining)}" to (if (left == 0) "All $kind tasks done." else "$left $kind tasks left.")
        } else {
            actions += action(ctx, g, weekly, ACTION_SNOOZE, "Snooze 30m", android.R.drawable.ic_lock_idle_alarm, false)
            "${g.name} $kind reset" to "New $kind tasks are ready."
        }
        post(ctx, g, slot, title, text, actions)
    }

    private fun action(ctx: Context, g: Game, weekly: Boolean, act: String, label: String, icon: Int, before: Boolean): Notification.Action {
        val code = (if (act == ACTION_DONE) 400 else 300) + GAMES.indexOf(g) * 2 + if (weekly) 1 else 0
        val i = Intent(ctx, ResetReceiver::class.java).setAction(act).putExtra("game", g.id).putExtra("weekly", weekly).putExtra("before", before)
        val pi = PendingIntent.getBroadcast(ctx, code, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Action.Builder(Icon.createWithResource(ctx, icon), label, pi).build()
    }

    /** Re-sends the reminder later. A "before" reminder is capped at 5 minutes before the reset. */
    fun snooze(ctx: Context, g: Game, weekly: Boolean, before: Boolean) {
        val now = Instant.now()
        var fire = now.plus(Duration.ofMinutes(30))
        if (before) fire = minOf(fire, g.reset(weekly).next(now).minus(Duration.ofMinutes(5)))
        val i = Intent(ctx, ResetReceiver::class.java).putExtra("game", g.id).putExtra("weekly", weekly)
            .putExtra("lead", if (before) 1L else 0L)
        val pi = PendingIntent.getBroadcast(ctx, 200 + GAMES.indexOf(g) * 2 + (if (weekly) 1 else 0), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        setAlarm(ctx, fire, pi)
        cancel(ctx, g, if (weekly) 1 else 0)
    }

    fun markDone(ctx: Context, g: Game, weekly: Boolean) {
        val list = Checklist(ctx)
        g.tasks(weekly).indices.forEach { list.set(g, weekly, it, true) }
        cancel(ctx, g, if (weekly) 1 else 0)
    }

    private fun cancel(ctx: Context, g: Game, slot: Int) =
        ctx.getSystemService(NotificationManager::class.java).cancel(g.id.hashCode() + slot)

    private fun post(ctx: Context, g: Game, slot: Int, title: String, text: String, actions: List<Notification.Action> = emptyList()) {
        val open = PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notify)
            .apply { gameIcon(ctx, g).takeIf { it != 0 }?.let { setLargeIcon(Icon.createWithResource(ctx, it)) } }
            .apply { actions.forEach { addAction(it) } }
            .setContentTitle(title).setContentText(text).setContentIntent(open).setAutoCancel(true).build()
        runCatching { ctx.getSystemService(NotificationManager::class.java).notify(g.id.hashCode() + slot, n) }
    }
}

private const val ACTION_DONE = "app.rollover.DONE"
private const val ACTION_SNOOZE = "app.rollover.SNOOZE"

class ResetReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Settings.init(ctx)
        val g = GAMES.find { it.id == intent.getStringExtra("game") }
        val weekly = intent.getBooleanExtra("weekly", false)
        when {
            g == null -> {}
            intent.action == ACTION_DONE -> Reminders.markDone(ctx, g, weekly)
            intent.action == ACTION_SNOOZE -> Reminders.snooze(ctx, g, weekly, intent.getBooleanExtra("before", false))
            else -> Reminders.notify(ctx, g, weekly, intent.getLongExtra("lead", 0), intent.getStringExtra("cycle"))
        }
        Reminders.scheduleAll(ctx)
    }
}
