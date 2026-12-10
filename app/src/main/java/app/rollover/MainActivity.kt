package app.rollover

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import java.time.*
import java.time.format.DateTimeFormatter

internal val Primary = Color(0xFFB9C8FF)
internal val Surface1 = Color(0xFF1A1D21)
internal val Dim = Color(0xFF7F8792)
private val timeFmt = DateTimeFormatter.ofPattern("EEE HH:mm")
private val longFmt = DateTimeFormatter.ofPattern("EEEE, MMMM d")

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        Settings.init(this)
        Reminders.channel(this)
        Reminders.scheduleAll(this)
        setContent {
            MaterialTheme(darkColorScheme(primary = Primary, secondaryContainer = PrimaryCont,
                background = Color(0xFF121417), surface = Color(0xFF121417))) { App() }
        }
    }
}

@Composable
fun App() {
    var tab by remember { mutableIntStateOf(0) }
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(Unit) { while (true) { now = Instant.now(); delay(1000) } }
    Scaffold(bottomBar = {
        NavigationBar(containerColor = Surface1) {
            listOf("Today", "Checklist", "Games", "Settings").forEachIndexed { i, l ->
                NavigationBarItem(tab == i, { tab = i }, label = { Text(l) },
                    icon = { Icon(painterResource(listOf(R.drawable.ic_today, R.drawable.ic_checklist, R.drawable.ic_games, R.drawable.ic_settings)[i]), null) })
            }
        }
    }) { pad ->
        AnimatedContent(tab, Modifier.padding(pad).padding(horizontal = 16.dp), label = "tab", transitionSpec = {
            val dir = if (targetState > initialState) 1 else -1
            (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { dir * it / 12 }) togetherWith fadeOut(tween(120))
        }) { t ->
            when (t) { 0 -> Today(now); 1 -> ChecklistScreen(now); 2 -> GamesScreen(now); else -> SettingsScreen(now) }
        }
    }
}

internal fun countdown(d: Duration, long: Boolean = false): String {
    val s = d.seconds.coerceAtLeast(0)
    return when {
        long -> "%d:%02d:%02d".format(s / 3600, s % 3600 / 60, s % 60)
        s >= 86400 -> "${s / 86400}d ${s % 86400 / 3600}h"
        s >= 3600 -> "${s / 3600}h %02dm".format(s % 3600 / 60)
        else -> "${s / 60}m"
    }
}

/** Game icon from res/drawable-nodpi/icon_<id> (see tools/fetch-icons.sh), else a letter tile. */
@Composable
internal fun Mono(g: Game, size: Int = 34) {
    val ctx = LocalContext.current
    val res = remember(g.id) { gameIcon(ctx, g) }
    val shape = RoundedCornerShape((size * 0.28f).dp)
    if (res != 0) Image(painterResource(res), g.name, Modifier.size(size.dp).clip(shape))
    else Box(Modifier.size(size.dp).clip(shape).background(g.color), Alignment.Center) {
        Text(g.short, color = Color(0xFF0C0E11), fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
internal fun Header(title: String, sub: String) = Column(Modifier.padding(start = 4.dp, top = 14.dp, bottom = 10.dp)) {
    Text(title, fontSize = 24.sp, fontWeight = FontWeight.Medium)
    Text(sub, color = Dim, fontSize = 13.sp)
}

@Composable
fun Today(now: Instant) {
    val list = Checklist(LocalContext.current)
    val local = ZoneId.systemDefault()
    val items = GAMES.flatMap { g -> listOf(false, true).map { w -> Triple(g, w, g.reset(w).next(now)) } }.sortedBy { it.third }
    val unset = GAMES.sumOf { g -> g.cycles.count { g.next(it, now) == null } }
    val byNext = GAMES.sortedBy { g -> g.reset(false).next(now) }
    LazyColumn {
        item { Header("4AM", now.atZone(local).format(longFmt)) }
        item {
            AnimatedContent(items.first().let { it.first to it.second }, label = "next",
                transitionSpec = { (fadeIn() + slideInVertically { it / 4 }) togetherWith fadeOut() }) { (g, w) ->
                val at = g.reset(w).next(now)
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Surface1).padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Mono(g, 40)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text("UP NEXT · ${at.atZone(local).format(timeFmt)}", color = Dim, fontSize = 11.sp, letterSpacing = .6.sp)
                            Text(g.name, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                        Text(countdown(Duration.between(now, at), true), fontSize = 28.sp)
                    }
                    Bar(1f - Duration.between(now, at).seconds / (if (w) 604800f else 86400f), g.color, Modifier.padding(top = 14.dp))
                }
            }
        }
        item(key = "games") { Section("Games", if (unset > 0) "$unset cycle not set" else "") }
        byNext.forEach { g ->
            item(key = g.id) { GameCard(g, now, list, Modifier.animateItem().padding(bottom = 8.dp)) }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/** Everything that resets for one game: daily, weekly and its cycles, in a single card. */
@Composable
private fun GameCard(g: Game, now: Instant, list: Checklist, modifier: Modifier) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Mono(g, 32)
            Text(g.name, Modifier.padding(start = 12.dp), fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
        listOf(false, true).forEach { w ->
            HorizontalDivider(color = Track)
            TimerRow(if (w) "Weekly" else "Daily", g.reset(w).next(now), now, g.color.takeIf { list.left(g, w) == 0 })
        }
        g.cycles.forEach { c ->
            HorizontalDivider(color = Track)
            TimerRow(c.name, g.next(c, now), now, null)
        }
    }
}

/** Title on the left, countdown on the right; a tick after the title means everything is done. */
@Composable
private fun TimerRow(title: String, at: Instant?, now: Instant, doneColor: Color?) =
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, fontSize = 14.sp, maxLines = 1)
        if (doneColor != null) Icon(painterResource(R.drawable.ic_check), "Done", Modifier.padding(start = 6.dp).size(14.dp), tint = doneColor)
        Spacer(Modifier.weight(1f))
        Text(if (at == null) "Not set" else countdown(Duration.between(now, at)), fontSize = 14.sp, fontWeight = FontWeight.Medium,
            color = if (at == null) Dim else Color.Unspecified)
    }

@Composable
fun ChecklistScreen(now: Instant) {
    val store = Checklist(LocalContext.current)
    var weekly by remember { mutableStateOf(false) }
    var rev by remember { mutableIntStateOf(0) }
    val kind = if (weekly) "weekly" else "daily"
    val total = GAMES.sumOf { it.tasks(weekly).size }
    val left = GAMES.sumOf { store.left(it, weekly) }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item { Header("Checklist", "${total - left} of $total $kind tasks done") }
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                listOf("Daily", "Weekly").forEachIndexed { i, l ->
                    SegmentedButton(weekly == (i == 1), { weekly = i == 1 }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
                }
            }
        }
        GAMES.sortedBy { store.left(it, weekly) == 0 }.forEach { g ->
            item(key = g.id) {
                rev // re-read after a tap
                val tasks = g.tasks(weekly)
                val done = tasks.indices.count { store.isDone(g, weekly, it, now) }
                val all = done == tasks.size
                var showDone by remember(weekly) { mutableStateOf(false) }
                Column(Modifier.animateItem().fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1)
                    .animateContentSize().padding(horizontal = 14.dp, vertical = 12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Mono(g, 28)
                        Text(g.name, Modifier.weight(1f).padding(horizontal = 10.dp), fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        if (all) {
                            Icon(painterResource(R.drawable.ic_check), null, Modifier.size(14.dp), tint = g.color)
                            Text(" All done", color = g.color, fontSize = 12.sp)
                        } else Text("$done/${tasks.size} · ${countdown(Duration.between(now, g.reset(weekly).next(now)))}", color = Dim, fontSize = 12.sp)
                    }
                    if (!all) Bar(done / tasks.size.toFloat(), g.color, Modifier.padding(top = 10.dp, bottom = 4.dp))
                    tasks.forEachIndexed { i, t ->
                        val d = store.isDone(g, weekly, i, now)
                        AnimatedVisibility(!all && (!d || showDone), enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { store.set(g, weekly, i, !d); rev++ }
                                .padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                                CheckBox(d, g.color)
                                Text(t, Modifier.padding(start = 10.dp), fontSize = 13.5.sp, color = if (d) Dim else Ink2,
                                    textDecoration = if (d) TextDecoration.LineThrough else null)
                            }
                        }
                    }
                    if (!all && done > 0) Text(if (showDone) "Hide done" else "Show $done done", color = Dim, fontSize = 12.sp,
                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { showDone = !showDone }.padding(vertical = 4.dp, horizontal = 2.dp))
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}
