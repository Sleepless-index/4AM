package app.rollover

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import java.time.*
import java.time.temporal.ChronoUnit

data class Reset(val zone: ZoneId, val time: LocalTime, val weekly: Boolean) {
    fun next(now: Instant): Instant {
        var d = now.atZone(zone).toLocalDate()
        while (true) {
            val at = d.atTime(time).atZone(zone).toInstant()
            if ((!weekly || d.dayOfWeek == DayOfWeek.MONDAY) && at.isAfter(now)) return at
            d = d.plusDays(1)
        }
    }
    fun prev(now: Instant): Instant = next(now).minus(Duration.ofDays(if (weekly) 7 else 1))
}

data class Server(val name: String, val zone: ZoneId, val time: LocalTime)

/**
 * Endgame cycle: every N days from [anchor] (a confirmed reset date in the server's own zone, so it
 * stays in sync with the game), or on fixed days of the month. Without an [anchor] an interval cycle
 * falls back to a user-set start date.
 */
data class Cycle(val name: String, val every: Int = 0, val days: List<Int> = emptyList(), val anchor: LocalDate? = null) {
    val synced get() = every == 0 || anchor != null
}

data class Game(
    val id: String, val name: String, val short: String, val color: Color,
    val servers: List<Server>, val dailyTasks: List<String>, val weeklyTasks: List<String>,
    val cycles: List<Cycle> = emptyList(), val weeklyTime: LocalTime? = null,
) {
    val server get() = servers[Settings.serverIndex(this).coerceIn(servers.indices)]
    fun reset(weekly: Boolean) = Reset(server.zone, if (weekly) weeklyTime ?: server.time else server.time, weekly)
    fun tasks(weekly: Boolean) = if (weekly) weeklyTasks else dailyTasks

    /** Next cycle reset, or null if an interval cycle has no anchor and no user-set start yet. */
    fun next(c: Cycle, now: Instant): Instant? {
        val anchor = c.anchor ?: Settings.anchor(this, c)
        if (c.every > 0 && anchor == null) return null
        var d = now.atZone(server.zone).toLocalDate()
        repeat(400) {
            val hit = if (c.every > 0) Duration.between(anchor!!.atStartOfDay(), d.atStartOfDay()).toDays().let { it >= 0 && it % c.every == 0L }
                      else d.dayOfMonth in c.days
            val at = d.atTime(server.time).atZone(server.zone).toInstant()
            if (hit && at.isAfter(now)) return at
            d = d.plusDays(1)
        }
        return null
    }

    /** Most recent cycle reset at or before [now]; with [next] it gives the progress through the current cycle. */
    fun prev(c: Cycle, now: Instant): Instant? {
        val anchor = c.anchor ?: Settings.anchor(this, c)
        if (c.every > 0 && anchor == null) return null
        var d = now.atZone(server.zone).toLocalDate()
        repeat(400) {
            val hit = if (c.every > 0) Math.floorMod(ChronoUnit.DAYS.between(anchor!!, d), c.every.toLong()) == 0L else d.dayOfMonth in c.days
            val at = d.atTime(server.time).atZone(server.zone).toInstant()
            if (hit && !at.isAfter(now)) return at
            d = d.minusDays(1)
        }
        return null
    }
}

object Settings {
    private lateinit var prefs: SharedPreferences
    fun init(ctx: Context) { if (!::prefs.isInitialized) prefs = ctx.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    fun serverIndex(g: Game) = prefs.getInt("server:${g.id}", 0)
    fun setServer(g: Game, i: Int) = prefs.edit().putInt("server:${g.id}", i).apply()
    fun anchor(g: Game, c: Cycle) = prefs.getString("anchor:${g.id}:${c.name}", null)?.let(LocalDate::parse)
    /** Minutes before a reset to notify; 0 = at reset. Empty = reminders off. */
    fun leads(key: String, default: Set<Long>): Set<Long> =
        prefs.getStringSet(key, null)?.map { it.toLong() }?.toSet() ?: default
    fun setLeads(key: String, v: Set<Long>) = prefs.edit().putStringSet(key, v.map { it.toString() }.toSet()).apply()
    fun leads(g: Game, weekly: Boolean) = leads(resetKey(g, weekly), setOf(60L, 0L))
    fun leads(g: Game, c: Cycle) = leads(cycleKey(g, c), setOf(1440L))
    fun resetKey(g: Game, weekly: Boolean) = "leads:${g.id}:${if (weekly) "w" else "d"}"
    fun cycleKey(g: Game, c: Cycle) = "cleads:${g.id}:${c.name}"
    fun flag(k: String) = prefs.getBoolean(k, false)
    fun setFlag(k: String) = prefs.edit().putBoolean(k, true).apply()
    fun setAnchor(g: Game, c: Cycle, d: LocalDate) = prefs.edit().putString("anchor:${g.id}:${c.name}", d.toString()).apply()
}

/** Preset reminder chips, longest first; custom values sit alongside them. */
val LEAD_OPTIONS = listOf(1440L, 120L, 60L, 30L, 0L)
val CYCLE_OPTIONS = listOf(4320L, 1440L, 120L, 0L)

fun leadSpan(min: Long): String {
    val d = min / 1440; val h = min % 1440 / 60; val m = min % 60
    return listOfNotNull(d.takeIf { it > 0 }?.let { "${it}d" }, h.takeIf { it > 0 }?.let { "${it}h" }, m.takeIf { it > 0 }?.let { "${it}m" }).joinToString(" ")
}
fun leadLabel(min: Long) = if (min == 0L) "At reset" else "${leadSpan(min)} before"

private fun srv(name: String, zone: String, t: String) = Server(name, ZoneId.of(zone), LocalTime.parse(t))

val GAMES = listOf(
    Game("ww", "Wuthering Waves", "WW", Color(0xFF5ED6C6),
        listOf(srv("SEA", "Asia/Singapore", "04:00"), srv("Asia", "Asia/Shanghai", "04:00"), srv("HMT", "Asia/Hong_Kong", "04:00"),
            srv("America", "Etc/GMT+5", "04:00"), srv("Europe", "Etc/GMT-1", "04:00")),
        listOf("Guidebook Daily Activity (100 pts)", "Spend Waveplates (240 cap)"),
        listOf("Weekly Activity Points (6,000 pts)", "Weekly Challenge Bosses (3/3)", "Fantasies of the Thousand Gateways"),
        listOf(Cycle("Tower of Adversity", every = 28, anchor = LocalDate.of(2026, 7, 20)),
            Cycle("Whimpering Wastes", every = 28, anchor = LocalDate.of(2026, 8, 3)))),
    Game("pgr", "Punishing: Gray Raven", "PGR", Color(0xFFFF7A6B),
        listOf(srv("Global", "UTC", "05:00"), srv("Asia-Pacific", "Asia/Singapore", "05:00")),
        listOf("Daily Activity Missions (100 pts)", "Spend Serum & Dorm claims", "Guild daily check-in"),
        listOf("Phantom Pain Cage", "War Zone", "Weekly Activity (1,000 Black Cards)", "Bounty Missions (7/7)", "Operation Guardians", "Guild Simulated Siege"),
        listOf(Cycle("Norman Revival Plan", every = 14), Cycle("Clash Reflection", every = 14))),
    Game("r99", "Reverse: 1999", "R99", Color(0xFFE9BB6C),
        listOf(srv("Global", "Etc/GMT+5", "05:00")),
        listOf("Daily Tasks (100 activity)", "Spend Cellular Activity (240 cap)", "Wilderness resource collection"),
        listOf("Weekly Tasks (100 activity)", "Artificial Somnambulism weekly payout", "Reveries in the Rain trance rewards", "Bank tribute & Oneiric Shop"),
        listOf(Cycle("Artificial Somnambulism", days = listOf(1, 16)))),
    Game("uma", "Umamusume", "UMA", Color(0xFFFF92C8),
        listOf(srv("Global", "Asia/Tokyo", "00:00")),
        listOf("Daily Missions (5/5)", "Daily Races (3/3)", "Team Trials (spend RP)", "Club shoe request / donation"),
        listOf("Team Trials high score before tally"), weeklyTime = LocalTime.of(19, 0)),
)

@android.annotation.SuppressLint("DiscouragedApi")
fun gameIcon(ctx: Context, g: Game) = ctx.resources.getIdentifier("icon_${g.id}", "drawable", ctx.packageName)

/** A task counts as done if it was ticked after the most recent reset, so lists clear themselves. */
class Checklist(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("checklist", Context.MODE_PRIVATE)
    private fun key(g: Game, weekly: Boolean, i: Int) = "${g.id}:${if (weekly) "w" else "d"}:$i"
    fun isDone(g: Game, weekly: Boolean, i: Int, now: Instant = Instant.now()) =
        prefs.getLong(key(g, weekly, i), 0) > g.reset(weekly).prev(now).toEpochMilli()
    fun set(g: Game, weekly: Boolean, i: Int, done: Boolean) =
        prefs.edit().putLong(key(g, weekly, i), if (done) System.currentTimeMillis() else 0).apply()
    fun left(g: Game, weekly: Boolean) = g.tasks(weekly).indices.count { !isDone(g, weekly, it) }
}
