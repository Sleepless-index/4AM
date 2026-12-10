package app.rollover

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.*
import java.time.format.DateTimeFormatter

private val localFmt = DateTimeFormatter.ofPattern("EEE HH:mm")
private val dateFmt = DateTimeFormatter.ofPattern("MMM d")

private fun Modifier.card() = fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1).padding(14.dp)

@Composable
fun GamesScreen(now: Instant) {
    var open by remember { mutableStateOf<Game?>(null) }
    BackHandler(open != null) { open = null }
    AnimatedContent(open, label = "detail", transitionSpec = {
        if (targetState != null) (slideInHorizontally { it / 3 } + fadeIn()) togetherWith fadeOut()
        else fadeIn() togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
    }) { g ->
        if (g != null) GameDetail(g, now) { open = null }
        else LazyColumn {
            item { Header("Games", "${GAMES.size} games") }
            GAMES.forEachIndexed { i, g ->
                item {
                    Row(Modifier.padding(bottom = 3.dp).groupItem(i, GAMES.size).clickable { open = g }.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Mono(g, 40)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(g.name, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            Text("${g.server.name} server · ${g.server.time}", color = Dim, fontSize = 12.sp)
                        }
                        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.size(20.dp), tint = Dim)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameDetail(g: Game, now: Instant, back: () -> Unit) {
    val ctx = LocalContext.current
    var rev by remember { mutableIntStateOf(0) }
    val changed = { rev++; Reminders.scheduleAll(ctx) }
    val local = ZoneId.systemDefault()
    key(rev) {
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(back) { Icon(painterResource(R.drawable.ic_back), "Back") }
                    Text(g.name, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                }
            }
            item {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Surface1).glow(g.color, false).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Mono(g, 48)
                        Column(Modifier.padding(start = 12.dp)) {
                            Text("${g.server.name} server", fontSize = 18.sp)
                            Text("Resets ${g.server.time} · ${g.server.zone}", color = Dim, fontSize = 13.sp)
                        }
                    }
                    if (g.servers.size > 1) FlowRow(Modifier.padding(top = 12.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
                        g.servers.forEachIndexed { i, s -> RChip(s.name, s == g.server, g.color) { Settings.setServer(g, i); changed() } }
                    }
                }
            }
            item { Section("Resets") }
            item {
                Column(Modifier.card(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(false, true).forEach { w ->
                        val r = g.reset(w); val at = r.next(now)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(r.time.toString(), fontSize = 20.sp, modifier = Modifier.width(64.dp))
                            Column(Modifier.weight(1f)) {
                                Text(if (!w) "Daily reset" else if (g.weeklyTime != null) "Weekly tally" else "Weekly reset", fontWeight = FontWeight.Medium)
                                Text("${if (w) "Mondays" else "Every day"} · ${at.atZone(local).format(localFmt)} local", color = Dim, fontSize = 12.sp)
                            }
                            Text(countdown(Duration.between(now, at)), fontWeight = FontWeight.Medium)
                        }
                        val leads = Settings.leads(g, w)
                        LeadChips(LEAD_OPTIONS.filter { w || it < 1440 }, leads, if (w) 10079 else 1439, g.color) { m ->
                            if (m in leads) Reminders.cancelReset(ctx, g, w, m)
                            Settings.setLeads(Settings.resetKey(g, w), if (m in leads) leads - m else leads + m); changed()
                        }
                        if (leads.isEmpty()) Text("No reminders for this reset", color = Dim, fontSize = 12.sp)
                    }
                }
            }
            if (g.cycles.isNotEmpty()) {
                item { Section("Cycles") }
                item {
                    Column(Modifier.card(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        g.cycles.forEach { c ->
                            val at = g.next(c, now)
                            val pick = {
                                val d = Settings.anchor(g, c) ?: LocalDate.now()
                                DatePickerDialog(ctx, { _, y, m, day -> Settings.setAnchor(g, c, LocalDate.of(y, m + 1, day)); changed() },
                                    d.year, d.monthValue - 1, d.dayOfMonth).show()
                            }
                            Row(verticalAlignment = Alignment.CenterVertically,
                                modifier = if (c.every > 0) Modifier.clickable { pick() } else Modifier) {
                                Column(Modifier.weight(1f)) {
                                    Text(c.name, fontWeight = FontWeight.Medium)
                                    Text(if (c.every > 0) "Every ${c.every} days" else "Day ${c.days.joinToString(" & ")} of each month",
                                        color = Dim, fontSize = 12.sp)
                                }
                                if (at == null) Text("Set start", color = Primary, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(PrimaryCont).clickable { pick() }.padding(horizontal = 12.dp, vertical = 7.dp))
                                else Column(horizontalAlignment = Alignment.End) {
                                    Text(countdown(Duration.between(now, at)), fontWeight = FontWeight.Medium)
                                    Text(at.atZone(local).format(dateFmt), color = Dim, fontSize = 12.sp)
                                }
                            }
                            val cl = Settings.leads(g, c)
                            LeadChips(CYCLE_OPTIONS, cl, 20159, g.color) { m ->
                                if (m in cl) Reminders.cancelCycle(ctx, g, c, m)
                                Settings.setLeads(Settings.cycleKey(g, c), if (m in cl) cl - m else cl + m); changed()
                            }
                        }
                    }
                }
                item { Text("Tap a cycle to set the date of any past or upcoming reset. Pick when you want reminders for each one.",
                    color = Dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
            }
        }
    }
}

/** Preset chips plus any custom values, and a "+ Custom" chip. Tapping a chip toggles it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LeadChips(presets: List<Long>, selected: Set<Long>, maxMin: Long, color: androidx.compose.ui.graphics.Color, toggle: (Long) -> Unit) {
    var custom by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (presets + selected).distinct().sortedDescending().forEach { m -> RChip(leadLabel(m), m in selected, color) { toggle(m) } }
        RChip("Custom", false, color, R.drawable.ic_plus) { custom = true }
    }
    if (custom) {
        var h by remember { mutableStateOf("") }
        var m by remember { mutableStateOf("") }
        val total = (h.toLongOrNull() ?: 0) * 60 + (m.toLongOrNull() ?: 0)
        val ok = total in 1..maxMin && total !in selected
        AlertDialog({ custom = false },
            confirmButton = { TextButton({ toggle(total); custom = false }, enabled = ok) { Text("Add") } },
            dismissButton = { TextButton({ custom = false }) { Text("Cancel") } },
            title = { Text("Remind me before") },
            text = {
                Column {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(h, { h = it.filter(Char::isDigit).take(3) }, Modifier.weight(1f), label = { Text("Hours") }, singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                        OutlinedTextField(m, { m = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f), label = { Text("Minutes") }, singleLine = true,
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                    }
                    Text(if (total > maxMin) "Must be before the previous reset" else if (total > 0) leadLabel(total) else "",
                        color = Dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                }
            })
    }
}
