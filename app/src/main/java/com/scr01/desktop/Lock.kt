package com.scr01.desktop

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class LockActivity : ComponentActivity() {
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = finish()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
            systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.statusBarColor = 0xFFF0F0F4.toInt()
        window.navigationBarColor = 0xFFF0F0F4.toInt()
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
        window.addFlags(
            android.view.WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    or android.view.WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
                    or android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        )
        setContent { ScrTheme { LockRoute(this) { unlock() } } }
        registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    override fun onDestroy() {
        super.onDestroy()
        runCatching { unregisterReceiver(screenOff) }
    }

    private fun unlock() {
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(home) }
        val km = getSystemService(KeyguardManager::class.java)
        if (km != null && !km.isKeyguardSecure) km.requestDismissKeyguard(this, null)
        finish()
    }
}

@Composable
private fun LockRoute(ctx: Context, onUnlock: () -> Unit) {
    var usage by remember { mutableStateOf(UsageState()) }
    var quota by remember { mutableStateOf(QuotaState()) }
    var now by remember { mutableStateOf(Date()) }
    var drag by remember { mutableStateOf(0f) }

    LaunchedEffect(Unit) {
        usage = withContext(Dispatchers.IO) { UsageRepo.load(ctx) }
        quota = withContext(Dispatchers.IO) { QuotaRepo.load(ctx) }
        while (true) {
            now = Date()
            delay(10_000)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(Color(0xFFF7F7FA), Color(0xFFECECF1))
                )
            )
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = { if (drag < -110f) onUnlock(); drag = 0f }
                ) { _, amount -> drag += amount }
            }
    ) {
        Row(
            Modifier.fillMaxSize().padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(0.38f).fillMaxHeight()) {
                Text(
                    SimpleDateFormat("HH:mm", Locale.CHINA).format(now),
                    fontSize = 44.sp, fontWeight = FontWeight.Light, color = Palette.Ink
                )
                Text(
                    SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(now),
                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF323236)
                )
                Text(
                    "农历" + Lunar.of(now, full = true) + tagOf(now),
                    fontSize = 9.sp, color = Color(0xFF808084)
                )
                Spacer(Modifier.height(4.dp))
                Text("上滑解锁 ↑", fontSize = 8.sp, color = Color(0xFF9A9AA0))
                Spacer(Modifier.height(10.dp))
                Panel(Modifier.fillMaxWidth().weight(1f)) {
                    Text("流量 · 近 7 日", fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Bars(History.last7(ctx, usage.todayUsed), Palette.Cyan, Modifier.fillMaxWidth().weight(1f))
                    Text(
                        "今日 ${String.format(Locale.US, "%.1f", usage.todayUsed / 1e9)} GB",
                        fontSize = 7.sp, color = Palette.Sub
                    )
                }
                Spacer(Modifier.height(10.dp))
                Panel(Modifier.fillMaxWidth().weight(1f)) {
                    Text("Token · 近 7 日", fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    GhostBars(Modifier.fillMaxWidth().weight(1f))
                    Text("待接入", fontSize = 7.sp, color = Palette.Sub)
                }
            }
            Panel(Modifier.weight(0.62f).fillMaxHeight()) { CalendarCard(now) }
        }
    }
}

@Composable
private fun AiCard(title: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxHeight(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        color = Palette.Card,
        shadowElevation = 3.dp
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(24.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .background(accent),
                contentAlignment = Alignment.Center
            ) {
                Text(title.take(1), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Spacer(Modifier.width(8.dp))
            Column {
                Text(title, fontSize = 7.sp, color = Palette.Sub)
                Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
            }
        }
    }
}

private fun tagOf(date: Date): String {
    val key = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(date)
    return when (key) {
        "2026-12-07" -> " · 大雪"
        "2026-12-22" -> " · 冬至"
        "2026-12-24" -> " · 平安夜"
        else -> ""
    }
}

@Composable
private fun Bars(values: FloatArray, color: Color, modifier: Modifier) {
    Canvas(modifier.fillMaxWidth()) {
        val max = (values.maxOrNull() ?: 0f).coerceAtLeast(0.001f)
        val gap = size.width * 0.02f
        val bw = (size.width - gap * 6) / 7
        values.forEachIndexed { i, v ->
            val h = size.height * (v / max).coerceIn(0.02f, 1f)
            drawRoundRect(
                color = if (i == 6) color else color.copy(alpha = 0.35f),
                topLeft = androidx.compose.ui.geometry.Offset(i * (bw + gap), size.height - h),
                size = androidx.compose.ui.geometry.Size(bw, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw * 0.25f)
            )
        }
    }
}

@Composable
private fun GhostBars(modifier: Modifier) {
    Canvas(modifier.fillMaxWidth()) {
        val gap = size.width * 0.02f
        val bw = (size.width - gap * 6) / 7
        repeat(7) { i ->
            val h = size.height * (0.16f + (i * 7 % 30) / 100f)
            drawRoundRect(
                color = Color(0xFFF0F0F4),
                topLeft = androidx.compose.ui.geometry.Offset(i * (bw + gap), size.height - h),
                size = androidx.compose.ui.geometry.Size(bw, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(bw * 0.25f)
            )
        }
    }
}

@Composable
private fun CalendarCard(now: Date) {
    val cal = remember(now) { Calendar.getInstance().apply { time = now } }
    val year = cal.get(Calendar.YEAR)
    val month = cal.get(Calendar.MONTH)
    val today = cal.get(Calendar.DAY_OF_MONTH)
    val first = remember(now) { Calendar.getInstance().apply { set(year, month, 1) } }
    val offset = first.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY
    val days = first.getActualMaximum(Calendar.DAY_OF_MONTH)
    val rows = ((offset + days) + 6) / 7
    val week = listOf("日", "一", "二", "三", "四", "五", "六")
    val cnMonths = arrayOf("一", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二")

    Column(Modifier.fillMaxSize()) {
        Text(
            "${cnMonths[month]}月  $year",
            fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            week.forEachIndexed { i, w ->
                Text(
                    w, fontSize = 8.5.sp,
                    color = if (i == 0 || i == 6) Palette.Red else Palette.Sub,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        repeat(rows) { r ->
            Row(Modifier.fillMaxWidth().height(46.dp)) {
                repeat(7) { c ->
                    val idx = r * 7 + c
                    val day = idx - offset + 1
                    Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                        if (day in 1..days) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(
                                    Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(if (day == today) Palette.Blue else Color.Transparent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "$day", fontSize = 11.sp, fontWeight = FontWeight.Bold,
                                        color = if (day == today) Color.White else Palette.Ink
                                    )
                                }
                                val d = Calendar.getInstance().apply { set(year, month, day, 12, 0) }.time
                                val tag = tagOf(d).removePrefix(" · ")
                                Text(
                                    if (tag.isNotEmpty()) tag else Lunar.of(d),
                                    fontSize = 6.5.sp,
                                    color = if (tag.isNotEmpty()) Color(0xFFC08A2C) else Color(0xFF98989E)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
