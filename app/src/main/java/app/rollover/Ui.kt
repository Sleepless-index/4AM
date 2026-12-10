package app.rollover

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

internal val Outline = Color(0xFF3A4048)
internal val Track = Color(0xFF2B3036)
internal val Ink2 = Color(0xFFB7BDC6)
internal val PrimaryCont = Color(0xFF2A3666)

/** Grouped-list row: big corners only at the ends, like the mockup. */
fun Modifier.groupItem(i: Int, n: Int): Modifier {
    val top = if (i == 0) 20.dp else 6.dp; val bottom = if (i == n - 1) 20.dp else 6.dp
    return fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom)).background(Surface1)
}

/** Soft radial glow of the game's color from one corner. */
fun Modifier.glow(c: Color, fromRight: Boolean = true) = drawBehind {
    drawRect(Brush.radialGradient(listOf(c.copy(alpha = .28f), Color.Transparent),
        Offset(if (fromRight) size.width else 0f, 0f), size.width * 1.1f))
}

@Composable
fun Bar(progress: Float, color: Color, modifier: Modifier = Modifier) {
    val p by animateFloatAsState(progress.coerceIn(0f, 1f), tween(700, easing = FastOutSlowInEasing), label = "bar")
    Box(modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Track)) {
        Box(Modifier.fillMaxWidth(p).fillMaxHeight().clip(CircleShape).background(color))
    }
}

@Composable
fun Section(text: String, trailing: String = "") =
    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 6.dp)) {
        Text(text, Modifier.weight(1f), color = Dim, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        Text(trailing, color = Dim, fontSize = 13.sp)
    }

/** Compact chip; selection fades in its tint and slides in a check. */
@Composable
fun RChip(label: String, selected: Boolean, color: Color, icon: Int? = null, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) color.copy(alpha = .22f) else Color.Transparent, label = "chip")
    val line by animateColorAsState(if (selected) Color.Transparent else Outline, label = "line")
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.height(32.dp).clip(shape).background(bg).border(1.dp, line, shape).clickable(onClick = onClick)
        .padding(horizontal = 10.dp).animateContentSize(), verticalAlignment = Alignment.CenterVertically) {
        AnimatedVisibility(selected || icon != null) {
            Icon(painterResource(icon ?: R.drawable.ic_check), null, Modifier.padding(end = 5.dp).size(15.dp),
                tint = if (icon != null) Dim else color)
        }
        Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = if (selected) Color.White else Ink2)
    }
}

/** Mockup-style check box with an animated fill. */
@Composable
fun CheckBox(done: Boolean, color: Color) {
    val fill by animateColorAsState(if (done) color else Color.Transparent, label = "fill")
    val line by animateColorAsState(if (done) color else Outline, label = "line")
    val tick by animateFloatAsState(if (done) 1f else 0f, spring(Spring.DampingRatioMediumBouncy), label = "tick")
    Box(Modifier.size(18.dp).clip(RoundedCornerShape(5.dp)).background(fill).border(2.dp, line, RoundedCornerShape(5.dp)), Alignment.Center) {
        Icon(painterResource(R.drawable.ic_check), null, Modifier.size(12.dp).scale(tick), tint = Color(0xFF0C0E11))
    }
}
