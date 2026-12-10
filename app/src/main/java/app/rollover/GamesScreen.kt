package app.rollover

import android.app.DatePickerDialog
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.*
import java.time.format.DateTimeFormatter

private val localFmt = DateTimeFormatter.ofPattern("EEE HH:mm")
private val dateFmt = DateTimeFormatter.ofPattern("MMM d")
private val ease = FastOutSlowInEasing

private fun Modifier.card() = fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1)

@Composable
fun GamesScreen(now: Instant) {
    var open by remember { mutableStateOf<Game?>(null) }
    BackHandler(open != null) { open = null }
    AnimatedContent(open, label = "detail", transitionSpec = {
        val enter = targetState != null
        (slideInHorizontally(tween(320, easing = ease)) { if (enter) it / 4 else -it / 8 } + fadeIn(tween(320))) togetherWith
            (slideOutHorizontally(tween(320, easing = ease)) { if (enter) -it / 8 else it / 4 } + fadeOut(tween(160)))
    }) { g ->
        if (g != null) GameDetail(g, now) { open = null } else GameList(now) { open = it }
    }
}

@Composable
private fun GameList(now: Instant, onOpen: (Game) -> Unit) = LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    item { Header("Games", "${GAMES.size} games") }
    items(GAMES, key = { it.id }) { g ->
        Row(Modifier.animateItem().card().clickable { onOpen(g) }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Mono(g, 44)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(g.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                Text("${g.server.name} \u00b7 ${g.server.time}", color = Dim, fontSize = 12.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(countdown(Duration.between(now, g.reset(false).next(now))), fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Text("next reset", color = Dim, fontSize = 12.sp)
            }
        }
    }
    item { Spacer(Modifier.height(16.dp)) }
}

@Composable
private fun GameDetail(g: Game, now: Instant, back: () -> Unit) {
    val ctx = LocalContext.current
    var rev by remember { mutableIntStateOf(0) } // bumped on every settings change so rows re-read them
    var open by remember { mutableStateOf<String?>(null) }
    val changed = { rev++; Reminders.scheduleAll(ctx) }
    val local = ZoneId.systemDefault()
    val list = remember { Checklist(ctx) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { TopBar(g, rev, back, changed) }
        item { Tiles(g, now, local, list, rev) }
        if (g.cycles.isNotEmpty()) item { Section("Cycles") }
        items(g.cycles, key = { it.name }) { c -> CycleCard(g, c, now, local, rev, changed, Modifier.animateItem()) }
        item { Section("Reminders") }
        item { RemindersCard(g, open, { open = if (open == it) null else it }, rev, changed) }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
private fun TopBar(g: Game, rev: Int, back: () -> Unit, changed: () -> Unit) =
    Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(back) { Icon(painterResource(R.drawable.ic_back), "Back") }
        Mono(g, 32)
        Text(g.name, Modifier.weight(1f).padding(horizontal = 12.dp), fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        if (g.servers.size > 1) ServerMenu(g, changed)
    }

@Composable
private fun ServerMenu(g: Game, changed: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (menu) -90f else 90f, tween(200, easing = ease), label = "caret")
    Box {
        val shape = RoundedCornerShape(8.dp)
        Row(Modifier.height(32.dp).clip(shape).border(1.dp, Outline, shape).clickable { menu = true }.padding(start = 10.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(g.server.name, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = Ink2)
            Icon(painterResource(R.drawable.ic_chevron), null, Modifier.padding(start = 2.dp).size(16.dp).rotate(turn), tint = Dim)
        }
        DropdownMenu(menu, { menu = false }) {
            g.servers.forEachIndexed { i, s ->
                DropdownMenuItem({ Text("${s.name} \u00b7 ${s.time}") }, { Settings.setServer(g, i); menu = false; changed() })
            }
        }
    }
}

@Suppress("UNUSED_PARAMETER")
@Composable
private fun Tiles(g: Game, now: Instant, local: ZoneId, list: Checklist, rev: Int) =
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        listOf(false, true).forEach { w ->
            val at = g.reset(w).next(now)
            Column(Modifier.weight(1f).card().padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(if (w) "Weekly" else "Daily", color = Dim, fontSize = 12.sp)
                    AnimatedVisibility(list.left(g, w) == 0, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
                        Icon(painterResource(R.drawable.ic_check), "Done", Modifier.padding(start = 6.dp).size(14.dp), tint = g.color)
                    }
                }
                Text(countdown(Duration.between(now, at)), Modifier.padding(top = 6.dp), fontSize = 26.sp, fontWeight = FontWeight.Medium)
                Text(at.atZone(local).format(localFmt), color = Dim, fontSize = 12.sp)
            }
        }
    }

@Suppress("UNUSED_PARAMETER")
@Composable
private fun CycleCard(g: Game, c: Cycle, now: Instant, local: ZoneId, rev: Int, changed: () -> Unit, modifier: Modifier) {
    val ctx = LocalContext.current
    val at = g.next(c, now)
    val prev = g.prev(c, now)
    val target = if (at != null && prev != null)
        (Duration.between(prev, now).seconds.toFloat() / Duration.between(prev, at).seconds).coerceIn(0f, 1f) else 0f
    var shown by remember { mutableFloatStateOf(0f) } // starts empty so the bar fills in when the card appears
    LaunchedEffect(target) { shown = target }
    Column(modifier.card().then(if (at == null) Modifier.clickable { pickStart(ctx, g, c, changed) } else Modifier).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(c.name, Modifier.weight(1f), fontWeight = FontWeight.Medium)
            Text(if (at == null) "Not set" else countdown(Duration.between(now, at)), fontSize = 20.sp, fontWeight = FontWeight.Medium,
                color = if (at == null) Dim else Color.Unspecified)
        }
        if (at != null) Bar(shown, g.color, Modifier.padding(top = 12.dp, bottom = 8.dp)) else Spacer(Modifier.height(8.dp))
        Row {
            Text(if (c.every > 0) "Every ${c.every} days" else "Day ${c.days.joinToString(" & ")} of each month",
                Modifier.weight(1f), color = Dim, fontSize = 12.sp)
            Text(if (at == null) "Tap to set start" else "Resets ${at.atZone(local).format(dateFmt)}", color = Dim, fontSize = 12.sp)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Suppress("UNUSED_PARAMETER")
@Composable
private fun RemindersCard(g: Game, open: String?, toggle: (String) -> Unit, rev: Int, changed: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.card().padding(horizontal = 14.dp)) {
        listOf(false, true).forEachIndexed { i, w ->
            if (i > 0) HorizontalDivider(color = Track)
            val leads = Settings.leads(g, w)
            ReminderRow(if (w) "Weekly" else "Daily", leads.size, open == "r$w", { toggle("r$w") }) {
                LeadChips(LEAD_OPTIONS.filter { w || it < 1440 }, leads, if (w) 10079 else 1439, g.color) { m ->
                    if (m in leads) Reminders.cancelReset(ctx, g, w, m)
                    Settings.setLeads(Settings.resetKey(g, w), if (m in leads) leads - m else leads + m); changed()
                }
            }
        }
        g.cycles.forEach { c ->
            HorizontalDivider(color = Track)
            val cl = Settings.leads(g, c)
            ReminderRow(c.name, cl.size, open == "c${c.name}", { toggle("c${c.name}") }) {
                LeadChips(CYCLE_OPTIONS, cl, 20159, g.color) { m ->
                    if (m in cl) Reminders.cancelCycle(ctx, g, c, m)
                    Settings.setLeads(Settings.cycleKey(g, c), if (m in cl) cl - m else cl + m); changed()
                }
                if (!c.synced) Box(Modifier.padding(top = 8.dp)) { RChip("Change start", false, g.color) { pickStart(ctx, g, c, changed) } }
            }
        }
    }
}

/** A collapsed row shows how many alerts are on; tapping turns the chevron and slides the options open. */
@Composable
private fun ReminderRow(title: String, count: Int, expanded: Boolean, onTap: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val turn by animateFloatAsState(if (expanded) 90f else 0f, tween(260, easing = ease), label = "chevron")
    Column {
        Row(Modifier.fillMaxWidth().clickable(onClick = onTap).padding(vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f), fontSize = 14.sp)
            Text(if (count == 0) "Off" else if (count == 1) "1 alert" else "$count alerts", color = Dim, fontSize = 13.sp)
            Icon(painterResource(R.drawable.ic_chevron), null, Modifier.padding(start = 6.dp).size(18.dp).rotate(turn), tint = Dim)
        }
        AnimatedVisibility(expanded,
            enter = fadeIn(tween(220)) + expandVertically(tween(280, easing = ease)),
            exit = fadeOut(tween(120)) + shrinkVertically(tween(240, easing = ease))) {
            Column(Modifier.padding(bottom = 14.dp), content = content)
        }
    }
}

private fun pickStart(ctx: Context, g: Game, c: Cycle, changed: () -> Unit) {
    val d = Settings.anchor(g, c) ?: LocalDate.now()
    DatePickerDialog(ctx, { _, y, m, day -> Settings.setAnchor(g, c, LocalDate.of(y, m + 1, day)); changed() },
        d.year, d.monthValue - 1, d.dayOfMonth).show()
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
