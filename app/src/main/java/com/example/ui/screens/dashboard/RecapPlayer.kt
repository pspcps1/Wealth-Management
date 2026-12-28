package com.example.ui.screens.dashboard

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.repository.UserProfile
import com.example.ui.components.UserAvatarView
import java.time.YearMonth
import kotlin.math.*

@Composable
internal fun RecapAvatar(vm: DashboardViewModel, profile: UserProfile, label: String, demo: Boolean, edit: () -> Unit) {
    var period by remember { mutableStateOf(YearMonth.now().minusMonths(1)) }
    LifecycleResumeEffect(Unit) {
        period = YearMonth.now().minusMonths(1)
        onPauseOrDispose { }
    }
    key(vm, period) {
        val flow = remember { vm.recap(period) }
        val recap by flow.collectAsStateWithLifecycle(initialValue = null)
        val context = LocalContext.current
        val prefs = remember { context.getSharedPreferences("money_recap", 0) }
        val id = "seen_${vm.recapOwner}"
        var seen by remember { mutableStateOf(!demo && prefs.getString(id, null) == period.toString()) }
        var playing by remember { mutableStateOf<MoneyRecap?>(null) }
        val available = recap
        if (available == null) {
            UserAvatarView(profile, size = 42.dp, fontSize = 15.sp, showEditBadge = false, onClick = edit)
        } else {
            val ring = if (seen) listOf(Color(0xFF88A0A2), Color(0xFFB7C8C6)) else
                listOf(Color(0xFF00A58B), Color(0xFF365DDD), Color(0xFFFF7157), Color(0xFF00A58B))
            Box(Modifier.size(50.dp).clip(CircleShape).border(3.dp, Brush.sweepGradient(ring), CircleShape)
                .clickable {
                    playing = available
                    seen = true
                    if (!demo) prefs.edit().putString(id, period.toString()).apply()
                }.testTag("money_recap").semantics {
                    contentDescription = "Play ${period.recapLabel()} money recap. Shows amounts."
                }, contentAlignment = Alignment.Center) {
                UserAvatarView(profile, size = 40.dp, fontSize = 15.sp, showEditBadge = false)
                Icon(Icons.Default.PlayArrow, null, tint = Color.White, modifier = Modifier.align(Alignment.BottomEnd)
                    .padding(3.dp).background(Color(0xFF11273A), CircleShape).size(16.dp))
            }
        }
        playing?.let { RecapPlayer(it, label) { playing = null } }
    }
}

private data class Palette(val bg: Color, val ink: Color, val accent: Color, val second: Color) {
    val colors get() = listOf(accent, second, ink, ink.copy(alpha = .28f))
}
private val palettes = listOf(
    Palette(Color(0xFF112A35), Color.White, Color(0xFFACF7A7), Color(0xFF68D6ED)),
    Palette(Color(0xFF15247A), Color.White, Color(0xFFDDFF6B), Color(0xFF88C3FF)),
    Palette(Color(0xFFFFEADB), Color(0xFF351934), Color(0xFFDC4F27), Color(0xFF7951D3)),
    Palette(Color(0xFF412367), Color.White, Color(0xFFF8BDF9), Color(0xFFFFD173)),
    Palette(Color(0xFF003D38), Color.White, Color(0xFFFFDA69), Color(0xFF6DEAD0)),
    Palette(Color(0xFFE1E5FE), Color(0xFF18194A), Color(0xFF474BE2), Color(0xFFC73F68)),
    Palette(Color(0xFF522033), Color.White, Color(0xFFFFC696), Color(0xFFFF81B5)),
    Palette(Color(0xFF102B34), Color.White, Color(0xFF97F3CE), Color(0xFFF5DF85))
)

@Composable
internal fun RecapPlayer(recap: MoneyRecap, label: String, close: () -> Unit) {
    var index by remember(recap) { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var held by remember(index) { mutableStateOf(false) }
    val page = recap.pages[index]
    val colors = palettes[page.art.ordinal]
    val progress = remember(index) { Animatable(0f) }
    val entrance = remember(index) { Animatable(0f) }
    fun step(delta: Int) {
        if (index + delta >= recap.pages.size) close() else index = max(0, index + delta)
    }
    // The story is an explicit reveal. Never leave it open on return from the background.
    val dismiss by rememberUpdatedState(close)
    LifecycleResumeEffect(Unit) { onPauseOrDispose { dismiss() } }
    LaunchedEffect(index) { entrance.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    LaunchedEffect(index, paused, held) {
        if (!paused && !held) {
            progress.animateTo(1f, tween(((1f - progress.value) * 8500).toInt().coerceAtLeast(1), easing = LinearEasing))
            step(1)
        }
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF07131D)).systemBarsPadding(),
            contentAlignment = Alignment.Center) {
            val width = minOf(maxWidth, maxHeight * (9f / 16f))
            val density = LocalDensity.current
            val scale = width.value / 360f
            Box(Modifier.width(width).aspectRatio(9f / 16f).clip(RoundedCornerShape(18.dp))
                .background(colors.bg).testTag("recap_card")) {
                CompositionLocalProvider(LocalDensity provides Density(density.density * scale, 1f)) {
                    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 14.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(recap.pages.size) { i ->
                                Box(Modifier.weight(1f).height(3.dp).clip(CircleShape).background(colors.ink.copy(alpha = .2f))) {
                                    val fraction = when { i < index -> 1f; i == index -> progress.value; else -> 0f }
                                    Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(colors.ink))
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(recap.period.recapLabel(), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = colors.ink)
                                Text(label, fontSize = 12.sp, color = colors.ink.copy(alpha = .8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton({ paused = !paused }, Modifier.testTag("recap_pause")) {
                                Icon(if (paused) Icons.Default.PlayArrow else Icons.Default.Pause, if (paused) "Resume" else "Pause", tint = colors.ink)
                            }
                            IconButton(close, Modifier.testTag("recap_close")) { Icon(Icons.Default.Close, "Close recap", tint = colors.ink) }
                        }
                        Column(Modifier.fillMaxWidth().weight(1f)
                            .pointerInput(index) {
                                detectTapGestures(onPress = {
                                    held = true
                                    try { tryAwaitRelease() } finally { held = false }
                                }, onTap = { step(if (it.x < size.width * .35f) -1 else 1) }, onLongPress = {})
                            }) {
                            Text(page.heading, color = colors.ink, fontSize = 30.sp, fontWeight = FontWeight.Black,
                                letterSpacing = (-1).sp, lineHeight = 36.sp)
                            RecapGraphic(page, colors, entrance, progress, Modifier.fillMaxWidth().weight(1f))
                            Column(Modifier.fillMaxWidth().graphicsLayer {
                                alpha = .2f + .8f * entrance.value
                                translationY = (1f - entrance.value) * 48f
                            }) {
                                Text(page.figure, color = colors.ink, fontWeight = FontWeight.Black, letterSpacing = (-1.4).sp,
                                    fontSize = when { page.figure.length <= 10 -> 48.sp; page.figure.length <= 13 -> 40.sp; else -> 32.sp },
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(page.caption, color = colors.ink, fontWeight = FontWeight.Medium, fontSize = 16.sp,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(14.dp))
                                page.details.forEachIndexed { i, (key, value) ->
                                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                        if (page.art == RecapArt.MIX) Box(Modifier.padding(end = 8.dp).size(10.dp)
                                            .background(colors.colors[i], CircleShape))
                                        Text(key, Modifier.weight(1f).padding(end = 8.dp), fontSize = 14.sp,
                                            color = colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(value, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = colors.ink)
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(page.note, color = colors.ink.copy(alpha = .82f), fontSize = 13.sp, lineHeight = 18.sp)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconButton({ step(-1) }, enabled = index > 0, modifier = Modifier.testTag("recap_previous")) {
                                Icon(Icons.Default.ArrowBack, "Previous card", tint = colors.ink.copy(alpha = if (index == 0) .3f else 1f))
                            }
                            Text("MONEY RECAP   ·   ${index + 1} / ${recap.pages.size}", color = colors.ink,
                                fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.weight(1f))
                            IconButton({ step(1) }, modifier = Modifier.testTag("recap_next")) {
                                Icon(if (index == recap.pages.lastIndex) Icons.Default.Check else Icons.Default.ArrowForward,
                                    if (index == recap.pages.lastIndex) "Done" else "Next card", tint = colors.ink)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecapGraphic(page: RecapPage, palette: Palette, entrance: Animatable<Float, AnimationVector1D>,
                         clock: Animatable<Float, AnimationVector1D>, modifier: Modifier) {
    Canvas(modifier) {
        val t = entrance.value
        val phase = clock.value * 2f * PI.toFloat()
        val r = size.minDimension * .37f
        val data = page.series
        val accent = palette.accent
        val secondary = palette.second
        val w = size.width
        val h = size.height
        if (r <= 0) return@Canvas
        val graphic = if (data.size < 2 || data.all { it == 0.0 }) RecapArt.COVER else page.art
        when (graphic) {
            RecapArt.TREND -> {
                val low = data.min()
                val range = data.max() - low
                val points = data.mapIndexed { i, v ->
                    val y = if (range == 0.0) .5f else ((v - low) / range).toFloat()
                    Offset(w * (.05f + .9f * i / data.lastIndex), h * (.5f - (y - .5f) * .64f * t))
                }
                repeat(4) { i -> drawLine(palette.ink.copy(alpha = .17f), Offset(0f,h*(.2f+i*.2f)), Offset(w,h*(.2f+i*.2f)), 1.dp.toPx()) }
                val area = Path().apply {
                    moveTo(points.first().x, h * .95f)
                    points.forEach { lineTo(it.x, it.y) }
                    lineTo(points.last().x, h * .95f)
                    close()
                }
                drawPath(area, Brush.verticalGradient(listOf(accent.copy(alpha = .5f), Color.Transparent)))
                points.zipWithNext { a,b -> drawLine(accent, a, b, 4.dp.toPx(), StrokeCap.Round) }
                points.forEach { drawCircle(accent, 5.dp.toPx(), it) }
                drawCircle(accent.copy(alpha=.24f), (11 + 3 * sin(phase)).dp.toPx(), points.last())
            }
            RecapArt.MIX, RecapArt.INCOME, RecapArt.PLAN -> {
                var start = -90f
                val total = data.sum()
                val corner = center - Offset(r,r)
                data.forEachIndexed { i,v ->
                    val sweep = (360 * v / total).toFloat() * t
                    if (sweep > 0f) drawArc(palette.colors[i], start, sweep, false, corner,
                        Size(r*2,r*2), style = Stroke(r * .31f))
                    start += sweep
                }
                rotate(phase * 20f) {
                    repeat(12) { i -> rotate(i*30f) {
                        drawCircle(accent, r * .045f, center - Offset(0f, r * .53f))
                    } }
                }
            }
            RecapArt.COST, RecapArt.FLOW, RecapArt.RANK -> {
                val max = data.maxOf { abs(it) }
                val slot = w * .94f / data.size
                val negative = data.any { it < 0 }
                val origin = if (negative) h*.5f else h*.85f
                drawLine(palette.ink.copy(alpha = .5f), Offset(0f,origin), Offset(w,origin), 1.dp.toPx())
                data.forEachIndexed { i,v ->
                    val x = w*.03f + slot*(i+.5f)
                    val amount = (v / max).toFloat() * h * (if (negative) .36f else .65f)
                    val rise = (t*1.25f - .25f*i/data.size).coerceIn(0f,1f)
                    if (amount != 0f) drawLine(if (i == 0 || (graphic == RecapArt.RANK && v>=0)) accent else secondary,
                        Offset(x,origin), Offset(x,origin - amount * rise), min(slot*.65f, r*.61f), StrokeCap.Butt)
                }
            }
            RecapArt.COVER -> {
                repeat(4) { layer ->
                    rotate(phase * (if (layer%2 == 0) 18f else -18f)) {
                        val radius = r * (.42f + .22f * layer) * (.6f + .4f * t)
                        drawArc(if (layer%2==0) accent else secondary, layer*71f, 295f*t, false,
                            center - Offset(radius,radius), Size(radius*2, radius*2),
                            style = Stroke(.105f*r, cap = StrokeCap.Round))
                    }
                }
                drawCircle(accent, r*(.18f+.025f*sin(phase)))
            }
        }
    }
}
