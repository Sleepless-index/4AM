package app.rollover

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant

@Composable
fun SettingsScreen(now: Instant) {
    val ctx = LocalContext.current
    val exact = Reminders.canExact(ctx) // re-read every tick, so it updates when you come back from system settings
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Settings", fontSize = 26.sp, modifier = Modifier.padding(top = 12.dp, bottom = 8.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface1).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Exact reminders", fontWeight = FontWeight.Medium)
                Text(if (exact) "Reminders fire on the minute" else "Android may delay reminders by a few minutes",
                    color = Dim, fontSize = 12.sp)
            }
            Switch(exact, {
                if (Build.VERSION.SDK_INT >= 31) ctx.startActivity(Intent(AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
            }, enabled = Build.VERSION.SDK_INT >= 31)
        }
        OutlinedButton({ Reminders.notify(ctx, GAMES.first(), false, 60) }, Modifier.fillMaxWidth()) { Text("Send a test notification") }
    }
}
