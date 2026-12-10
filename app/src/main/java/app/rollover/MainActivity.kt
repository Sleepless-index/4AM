package app.rollover

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.time.*
import java.time.format.DateTimeFormatter

internal val Primary = Color(0xFFB9C8FF)
internal val Surface1 = Color(0xFF1A1D21)
internal val Dim = Color(0xFF7F8792)
private val timeFmt = DateTimeFormatter.ofPattern("EEE HH:mm")

class MainActivity : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        Settings.init(this)
        Reminders.channel(this)
        Reminders.scheduleAll(this)
        setContent {
            MaterialTheme(darkColorScheme(primary = Primary, background = Color(0xFF121417), surface = Color(0xFF121417))) {
                App()
            }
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
                NavigationBarItem(tab == i, { tab = i }, icon = { Icon(painterResource(listOf(R.drawable.ic_today, R.drawable.ic_checklist, R.drawable.ic_games, R.drawable.ic_settings)[i]), null) }, label = { Text(l) })
            }
        }
    }) { pad ->
        Box(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            when (tab) { 0 -> Today(now); 1 -> ChecklistScreen(now); 2 -> GamesScreen(now); else -> SettingsScreen(now) }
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
internal fun Mono(g: Game, size: Int = 36) {
    val ctx = LocalContext.current
    val res = remember(g.id) { gameIcon(ctx, g) }
    val shape = RoundedCornerShape((size * 0.28f).dp)
    if (res != 0) Image(painterResource(res), g.name, Modifier.size(size.dp).clip(shape))
    else Box(Modifier.size(size.dp).clip(shape).background(g.color), Alignment.Center) {
        Text(g.short, color = Color(0xFF0C0E11), fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun Today(now: Instant) {
    val list = LocalContext.current.let { Checklist(it) }
    val items = GAMES.flatMap { g -> listOf(false, true).map { w -> Triple(g, w, g.reset(w).next(now)) } }.sortedBy { it.third }
    val (ng, nw, nat) = items.first()
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { Text("Rollover", fontSize = 26.sp, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp)) }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Surface1).padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Mono(ng, 44)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text("UP NEXT · ${if (nw) "WEEKLY" else "DAILY"}", color = Dim, fontSize = 12.sp)
                        Text(ng.name, fontSize = 16.sp, maxLines = 1)
                    }
                    Text(countdown(Duration.between(now, nat), true), fontSize = 28.sp)
                }
                val period = if (nw) 7 * 86400f else 86400f
                LinearProgressIndicator({ 1f - Duration.between(now, nat).seconds / period },
                    Modifier.fillMaxWidth().padding(top = 12.dp), color = ng.color)
            }
        }
        listOf(false to "Daily", true to "Weekly").forEach { (w, label) ->
            item { Text(label, color = Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, start = 4.dp)) }
            items.filter { it.second == w }.forEach { (g, _, at) ->
                item {
                    val left = list.left(g, w)
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface1).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Mono(g)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(g.name, fontWeight = FontWeight.Medium, maxLines = 1)
                            Text(if (left == 0) "All done" else "$left left", color = if (left == 0) g.color else Dim, fontSize = 12.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(countdown(Duration.between(now, at)), fontWeight = FontWeight.Medium)
                            Text(at.atZone(ZoneId.systemDefault()).format(timeFmt), color = Dim, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
        val cycles = GAMES.flatMap { g -> g.cycles.map { c -> Triple(g, c, g.next(c, now)) } }
        val unset = cycles.count { it.third == null }
        cycles.filter { it.third != null }.sortedBy { it.third }.takeIf { it.isNotEmpty() || unset > 0 }?.let { set ->
            item { Text("Cycles", color = Dim, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp, start = 4.dp)) }
            set.forEach { (g, c, next) ->
                val at = next!!
                item {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Surface1).padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Mono(g)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(c.name, fontWeight = FontWeight.Medium, maxLines = 1)
                            Text(g.name, color = Dim, fontSize = 12.sp, maxLines = 1)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(countdown(Duration.between(now, at)), fontWeight = FontWeight.Medium)
                            Text(at.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MMM d")), color = Dim, fontSize = 12.sp)
                        }
                    }
                }
            }
            if (unset > 0) item { Text("$unset cycle${if (unset > 1) "s need" else " needs"} a start date. Set them in Games.",
                color = Dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 4.dp)) }
        }
    }
}

@Composable
fun ChecklistScreen(now: Instant) {
    val store = Checklist(LocalContext.current)
    var weekly by remember { mutableStateOf(false) }
    var rev by remember { mutableIntStateOf(0) } // bump to recompose after a tick
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Text("Checklist", fontSize = 26.sp, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Daily", "Weekly").forEachIndexed { i, l ->
                    SegmentedButton(weekly == (i == 1), { weekly = i == 1 }, SegmentedButtonDefaults.itemShape(i, 2)) { Text(l) }
                }
            }
        }
        GAMES.forEach { g ->
            item(key = "${g.id}$weekly$rev") {
                val tasks = g.tasks(weekly)
                val done = tasks.indices.count { store.isDone(g, weekly, it, now) }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1).padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Mono(g, 28)
                        Text(g.name, Modifier.weight(1f).padding(horizontal = 10.dp), fontWeight = FontWeight.Medium)
                        Text("$done/${tasks.size} · ${countdown(Duration.between(now, g.reset(weekly).next(now)))}", color = Dim, fontSize = 12.sp)
                    }
                    tasks.forEachIndexed { i, t ->
                        val d = store.isDone(g, weekly, i, now)
                        Row(Modifier.fillMaxWidth().clickable { store.set(g, weekly, i, !d); rev++ },
                            verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(d, { store.set(g, weekly, i, it); rev++ },
                                colors = CheckboxDefaults.colors(checkedColor = g.color, checkmarkColor = Color.Black))
                            Text(t, color = if (d) Dim else Color.Unspecified, fontSize = 14.sp,
                                textDecoration = if (d) TextDecoration.LineThrough else null)
                        }
                    }
                }
            }
        }
    }
}
