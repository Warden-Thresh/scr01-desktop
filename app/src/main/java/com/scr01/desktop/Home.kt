package com.scr01.desktop

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

class HomeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyBars()
        setContent { ScrTheme { HomeRoute(this) } }
    }

    override fun onResume() {
        super.onResume()
        applyBars()
    }

    /** 从 MHSHome 切回来时系统栏状态会被重置，重新应用：状态栏显示、导航栏隐藏。 */
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applyBars()
    }

    private fun applyBars() {
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, true)
        window.statusBarColor = 0xFFF3F3F6.toInt()
        window.navigationBarColor = 0xFFF3F3F6.toInt()
        val c = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
        c.show(androidx.core.view.WindowInsetsCompat.Type.statusBars())
        c.hide(androidx.core.view.WindowInsetsCompat.Type.navigationBars())
        c.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.isAppearanceLightStatusBars = true
    }
}

@Composable
private fun HomeRoute(ctx: Context) {
    var usage by remember { mutableStateOf(UsageRepo.load(ctx)) }
    var quota by remember { mutableStateOf(QuotaState()) }
    val meter = remember { SpeedMeter() }
    var tick by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(StatusState()) }

    LaunchedEffect(Unit) {
        while (true) {
            usage = withContext(Dispatchers.IO) { UsageRepo.load(ctx) }
            quota = withContext(Dispatchers.IO) { QuotaRepo.load(ctx) }
            if (usage.ok) History.record(ctx, usage.monthUsed)
            delay(30_000)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            meter.sample()
            tick++
            delay(1000)
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            val latency = withContext(Dispatchers.IO) { StatusRepo.probeLatency() }
            status = withContext(Dispatchers.IO) { StatusRepo.load(ctx, latency) }
            delay(30_000)
        }
    }
    HomeScreen(ctx, usage, quota, meter, tick, status)
}

@Composable
fun HomeScreen(ctx: Context, usage: UsageState, quota: QuotaState, meter: SpeedMeter, tick: Int, status: StatusState) {
    Column(
        Modifier
            .fillMaxSize()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(Color(0xFFF7F7FA), Color(0xFFECECF1))
                )
            )
            .pointerInput(Unit) {
                var acc = 0f
                detectVerticalDragGestures(
                    onDragStart = { acc = 0f },
                    onDragEnd = {
                        if (acc < -90f) {
                            runCatching {
                                ctx.startActivity(
                                    Intent(ctx, AppDrawerActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                )
                            }
                        }
                        acc = 0f
                    }
                ) { _, drag -> acc += drag }
            }
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(0.40f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Panel(Modifier.fillMaxWidth().weight(0.5f)) { UsageContent(usage) }
                Panel(Modifier.fillMaxWidth().weight(0.5f)) { SpeedContent(meter, tick) }
            }
            Column(Modifier.weight(0.42f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Panel(Modifier.fillMaxWidth().weight(0.5f)) { QuotaContent(quota) }
                Panel(Modifier.fillMaxWidth().weight(0.5f)) { TokenContent(quota) }
            }
            Column(Modifier.weight(0.20f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StatusTile("信号", status.signalDbm?.let { "$it dBm" } ?: status.signalLevel?.let { "L$it" } ?: "—",
                    (status.netType.ifEmpty { "—" }) + (status.signalLevel?.let { " · L$it" } ?: ""),
                    Icons.Rounded.SignalCellularAlt, Palette.Cyan, Modifier.fillMaxWidth().weight(1f)) { openMhs(ctx, false) }
                StatusTile("延迟", status.latencyMs?.let { "$it ms" } ?: "超时", "TCP 探测",
                    Icons.Rounded.Speed, Palette.Blue, Modifier.fillMaxWidth().weight(1f)) { openMhs(ctx, false) }
                StatusTile("电池", if (status.battery >= 0) "${status.battery}%" else "—",
                    String.format(Locale.US, "%.1f°C", status.batteryTemp) + (if (status.charging) " · 充电" else ""),
                    Icons.Rounded.BatterySaver, Palette.Green, Modifier.fillMaxWidth().weight(1f)) { openMhs(ctx, false) }
                StatusTile("内存", if (status.memAvailMb > 0) "${status.memAvailMb / 1024}G" else "—", "可用内存",
                    Icons.Rounded.Memory, Color(0xFFE09A3C), Modifier.fillMaxWidth().weight(1f)) { openMhs(ctx, true) }
            }
        }
    }
}

private fun openMhs(ctx: Context, settings: Boolean) {
    val comp = if (settings) {
        ComponentName("com.samsung.android.mhshome", "com.samsung.android.mhshome.systemsettings.SystemSettingsActivity")
    } else {
        ComponentName("com.samsung.android.mhshome", "com.samsung.android.mhshome.MainActivity")
    }
    val i = Intent().setComponent(comp).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(i) }
}

@Composable
private fun UsageContent(usage: UsageState) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("数据使用", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp, color = Palette.Ink)
            Spacer(Modifier.weight(1f))
            Text(
                "${usage.startLabel} 起算 · 限额 ${gb(usage.monthLimit)} GB",
                fontSize = 7.sp,
                color = Palette.Sub
            )
        }
        if (!usage.ok) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(usage.error, fontSize = 9.sp, color = Palette.Sub)
            }
            return
        }
        Row(
            Modifier.fillMaxWidth().weight(1f),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Ring(usage.monthUsed, usage.monthLimit, "本月", true, Modifier.weight(1f))
            Ring(usage.daysUsed, usage.daysLimit, "近 3 天", false, Modifier.weight(1f))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val monthLeft = usage.monthLimit / 1e9 - usage.monthUsed / 1e9
            val dayLeft = usage.daysLimit / 1e9 - usage.daysUsed / 1e9
            Text(
                "本月 · 剩余 ${fmt(monthLeft)} GB",
                fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (monthLeft < 0) Color(0xFFC83E30) else Color(0xFF1E966C),
                modifier = Modifier.weight(1f)
            )
            Text(
                "近 3 天 · 剩余 ${fmt(dayLeft)} GB", fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (dayLeft < 0) Color(0xFFC83E30) else Color(0xFF1E966C),
                modifier = Modifier.weight(1f),
                textAlign = androidx.compose.ui.text.style.TextAlign.End
            )
        }
    }
}

@Composable
private fun Ring(used: Long, limit: Long, label: String, month: Boolean, modifier: Modifier = Modifier) {
    val usedGb = used / 1e9
    val limitGb = limit / 1e9
    val ratio = if (limit > 0) (usedGb / limitGb).toFloat() else 0f
    val over = limit > 0 && used > limit
    val accent = if (over || month) Palette.Red else Palette.Cyan
    Column(
        modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(76.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val stroke = 6.dp.toPx()
                drawArc(
                    color = Palette.Grey,
                    startAngle = 0f, sweepAngle = 360f, useCenter = false,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
                drawArc(
                    brush = androidx.compose.ui.graphics.Brush.sweepGradient(
                        listOf(accent, accent.copy(alpha = 0.72f), accent)
                    ),
                    startAngle = -90f,
                    sweepAngle = 360f * ratio.coerceIn(0f, 1f),
                    useCenter = false,
                    style = Stroke(stroke, cap = StrokeCap.Round)
                )
            }
            Text(fmt(usedGb), fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                color = if (over) Palette.Red else Palette.Ink,
                modifier = Modifier.align(Alignment.Center).offset(y = (-3).dp))
            Text("GB 已用", fontSize = 6.sp, color = Palette.Sub,
                modifier = Modifier.align(Alignment.Center).offset(y = 10.dp))
        }
    }
}

@Composable
private fun SpeedContent(meter: SpeedMeter, tick: Int) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("实时网速", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp, color = Palette.Ink)
            Spacer(Modifier.weight(1f))
            Text("1 s 采样", fontSize = 7.sp, color = Palette.Sub)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArrowDown(Modifier.size(13.dp), Palette.Cyan)
            Spacer(Modifier.size(8.dp))
            Text(fmtSpeed(meter.rxMbps), fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.size(4.dp))
            Text("Mbps", fontSize = 8.sp, color = Palette.Sub)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ArrowUp(Modifier.size(10.dp), Palette.Purple)
            Spacer(Modifier.size(6.dp))
            Text(fmtSpeed(meter.txMbps), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.size(4.dp))
            Text("Mbps", fontSize = 7.sp, color = Palette.Sub)
            Spacer(Modifier.weight(1f))
            Text("近 60 秒", fontSize = 7.sp, color = Palette.Sub)
        }
        Sparkline(meter.normalized(true), Modifier.fillMaxWidth().weight(1f))
    }
}

@Composable
private fun ArrowDown(modifier: Modifier, color: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawPath(
            Path().apply {
                moveTo(w * 0.5f, h)
                lineTo(0f, h * 0.55f)
                lineTo(w, h * 0.55f)
                close()
            },
            color
        )
        drawRect(color, topLeft = Offset(w * 0.32f, 0f), size = Size(w * 0.36f, h * 0.55f))
    }
}

@Composable
private fun ArrowUp(modifier: Modifier, color: Color) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        drawPath(
            Path().apply {
                moveTo(w * 0.5f, 0f)
                lineTo(0f, h * 0.45f)
                lineTo(w, h * 0.45f)
                close()
            },
            color
        )
        drawRect(color, topLeft = Offset(w * 0.32f, h * 0.45f), size = Size(w * 0.36f, h * 0.55f))
    }
}

@Composable
private fun Sparkline(values: FloatArray, modifier: Modifier) {
    Canvas(modifier) {
        drawLine(
            color = Palette.Grey,
            start = Offset(0f, size.height - 1f),
            end = Offset(size.width, size.height - 1f),
            strokeWidth = 1f
        )
        if (values.size < 2) return@Canvas
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            val y = size.height * (1f - v.coerceIn(0.18f, 1f))
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, Palette.Cyan, style = Stroke(1.8.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
private fun QuotaContent(quota: QuotaState) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("额度", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.2.sp, color = Palette.Ink)
            Spacer(Modifier.weight(1f))
            Text(
                when {
                    quota.stale -> "离线 · ${quota.updatedAt}"
                    quota.updatedAt.isEmpty() -> "网络同步中"
                    else -> "在线 · ${quota.updatedAt}"
                },
                fontSize = 6.5.sp,
                color = if (quota.stale) Color(0xFFD98324) else Palette.Sub
            )
        }
        Spacer(Modifier.height(3.dp))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            BrandIcon(Brands.DEEPSEEK, Color(0xFF4D6BFE), 22)
            Spacer(Modifier.width(7.dp))
            Text("DeepSeek", fontSize = 9.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (quota.dsError == null) {
                val cur = if (quota.dsCurrency == "USD") "$" else "¥"
                val bal = quota.dsBalance?.toDoubleOrNull() ?: 999.0
                val balColor = when {
                    bal < 5 -> Color(0xFFD9483B)
                    bal < 20 -> Color(0xFFD98324)
                    else -> Palette.Ink
                }
                Text("$cur${quota.dsBalance}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    color = balColor, letterSpacing = (-0.2).sp)
            } else {
                Text(quota.dsError ?: "", fontSize = 8.sp, color = Palette.Faint)
            }
        }

        Spacer(Modifier.height(4.dp))
        HorizontalDivider(color = Palette.Grey)
        Spacer(Modifier.height(4.dp))

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CodexIcon(22)
            Spacer(Modifier.width(7.dp))
            Text("Codex" + if (quota.cxPlan.isEmpty()) "" else " " + quota.cxPlan.replaceFirstChar { it.uppercase() },
                fontSize = 9.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            if (quota.cxPrimary != null) {
                val remain = 100 - quota.cxPrimary!!
                val remainColor = when {
                    remain < 20 -> Color(0xFFD9483B)
                    remain < 50 -> Color(0xFFD98324)
                    else -> Color(0xFF2F6BFF)
                }
                Text("剩余 $remain%", fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold, color = remainColor, letterSpacing = (-0.2).sp)
            } else {
                Text(quota.cxError ?: "", fontSize = 8.sp, color = Palette.Faint)
            }
        }

        if (quota.cxPrimary != null) {
            Spacer(Modifier.height(4.dp))
            CodexBars(
                primary = quota.cxPrimary!!,
                primaryReset = quota.cxPrimaryReset,
                secondary = quota.cxSecondary,
                secondaryReset = quota.cxSecondaryReset,
                modifier = Modifier.fillMaxWidth().height(30.dp)
            )
            if (quota.cxResetCredits > 0) {
                Spacer(Modifier.height(2.dp))
                Text("重置权益可用 ${quota.cxResetCredits} 次", fontSize = 5.5.sp, color = Palette.Faint)
            }
        }
    }
}

@Composable
private fun CodexBars(
    primary: Int,
    primaryReset: Long,
    secondary: Int?,
    secondaryReset: Long,
    modifier: Modifier = Modifier
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val labelPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF86868B.toInt() }
    }
    val pctPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF17171A.toInt(); isFakeBoldText = true
        }
    }
    val resetPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFB4B4B8.toInt() }
    }
    val rows = buildList {
        add(Triple("5h", primary, primaryReset))
        if (secondary != null) add(Triple("周", secondary, secondaryReset))
    }
    Canvas(modifier) {
        labelPaint.textSize = with(density) { 6.sp.toPx() }
        pctPaint.textSize = with(density) { 6.sp.toPx() }
        resetPaint.textSize = with(density) { 5.5.sp.toPx() }
        val rowH = size.height / rows.size
        val barLeft = with(density) { 17.dp.toPx() }
        val barRight = size.width - with(density) { 74.dp.toPx() }
        val barH = with(density) { 4.dp.toPx() }
        rows.forEachIndexed { i, r ->
            val cy = i * rowH + rowH / 2
            drawRoundRect(Palette.Grey, androidx.compose.ui.geometry.Offset(barLeft, cy - barH / 2),
                androidx.compose.ui.geometry.Size(barRight - barLeft, barH),
                androidx.compose.ui.geometry.CornerRadius(barH / 2))
            val w = (barRight - barLeft) * (r.second / 100f).coerceIn(0f, 1f)
            if (w > 0f) {
                drawRoundRect(Palette.Blue, androidx.compose.ui.geometry.Offset(barLeft, cy - barH / 2),
                    androidx.compose.ui.geometry.Size(w, barH),
                    androidx.compose.ui.geometry.CornerRadius(barH / 2))
            }
            drawIntoCanvas {
                val nc = it.nativeCanvas
                nc.drawText(r.first, 0f, cy + labelPaint.textSize / 3f, labelPaint)
                nc.drawText("${r.second}%", barRight + with(density) { 5.dp.toPx() },
                    cy + pctPaint.textSize / 3f, pctPaint)
                nc.drawText(QuotaRepo.resetText(r.third), barRight + with(density) { 30.dp.toPx() },
                    cy + resetPaint.textSize / 3f, resetPaint)
            }
        }
    }
}

@Composable
private fun QuotaBarRow(label: String, usedPercent: Int, resetSeconds: Long) {
    Row(Modifier.fillMaxWidth().height(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 5.8.sp, color = Palette.Sub, modifier = Modifier.width(16.dp))
        Box(
            Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(Palette.Grey)
        ) {
            Box(
                Modifier.fillMaxWidth((usedPercent / 100f).coerceIn(0f, 1f))
                    .fillMaxHeight().clip(RoundedCornerShape(2.dp)).background(Palette.Blue)
            )
        }
        Spacer(Modifier.width(5.dp))
        Text("$usedPercent%", fontSize = 5.8.sp, color = Palette.Ink, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.width(4.dp))
        Text(QuotaRepo.resetText(resetSeconds), fontSize = 5.5.sp, color = Palette.Faint)
    }
}

@Composable
private fun CodexIcon(size: Int = 22) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape(6.dp))) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.codex_icon),
            contentDescription = "Codex",
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun BrandIcon(pathData: String?, color: Color, size: Int = 30) {
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape(9.dp)).background(color),
        contentAlignment = Alignment.Center
    ) {
        if (pathData == null) {
            CodexMark(Modifier.size((size * 0.82f).dp), cloud = Color(0xFF3D6BFF), glyph = Color.White)
        } else {
            BrandMark(pathData, Color.White, Modifier.size((size * 0.6f).dp))
        }
    }
}

@Composable
private fun QuotaBar(label: String, ratio: Float, reset: String) {
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(label, fontSize = 6.5.sp, color = Palette.Sub)
            Spacer(Modifier.weight(1f))
            Text(reset, fontSize = 6.5.sp, color = Palette.Sub)
        }
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Palette.Grey)
        ) {
            Box(
                Modifier
                    .fillMaxWidth(ratio.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(Palette.Blue)
            )
        }
    }
}

@Composable
private fun TokenContent(quota: QuotaState) {
    val u = quota.usage
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text("Token 用量", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp, color = Palette.Ink)
            Spacer(Modifier.weight(1f))
            Text("今日 ", fontSize = 7.sp, color = Palette.Sub)
            Text(
                if (u == null) "—" else fmtTokens(u.today),
                fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                color = if (u == null) Palette.Faint else Color(0xFF6C5CE7),
                letterSpacing = (-0.3).sp
            )
        }
        Spacer(Modifier.height(2.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (u == null) "累计 —" else "累计 " + fmtTokens(u.total),
                fontSize = 6.5.sp, color = Palette.Sub
            )
            Spacer(Modifier.width(10.dp))
            Text(
                if (u == null) "本月 —" else "本月 " + fmtTokens(u.month),
                fontSize = 6.5.sp, color = Palette.Faint
            )
            Spacer(Modifier.weight(1f))
            Text(
                if (u == null) "" else "近 7 日 " + fmtTokens(u.week),
                fontSize = 6.5.sp, color = Palette.Sub
            )
        }
        Spacer(Modifier.height(4.dp))
        if (u != null && u.daily.isNotEmpty()) {
            val max = (u.daily.maxOrNull() ?: 1L).coerceAtLeast(1L)
            Row(
                Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                u.daily.forEachIndexed { i, v ->
                    val ratio = (v.toFloat() / max).coerceIn(0.10f, 1f)
                    Box(
                        Modifier.weight(1f).fillMaxHeight(ratio)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (i == u.daily.lastIndex) Color(0xFF6C5CE7) else Color(0xFFD8D3F8))
                    )
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
            Text("接入后显示近 7 日曲线", fontSize = 5.8.sp, color = Palette.Faint)
        }
    }
}

@Composable
private fun Stat(label: String, value: String, size: Int, color: Color) {
    Row(verticalAlignment = Alignment.Bottom) {
        Text(label + " ", fontSize = 6.5.sp, color = Palette.Sub, letterSpacing = 0.1.sp)
        Text(
            value, fontSize = size.sp, fontWeight = FontWeight.SemiBold, color = color,
            letterSpacing = (-0.2).sp
        )
    }
}

private fun fmtTokens(v: Long): String = when {
    v >= 1_000_000_000L -> String.format(Locale.US, "%.2fB", v / 1e9)
    v >= 1_000_000L -> String.format(Locale.US, "%.1fM", v / 1e6)
    v >= 1_000L -> String.format(Locale.US, "%.0fK", v / 1e3)
    else -> v.toString()
}

@Composable
private fun StatusTile(
    title: String,
    value: String,
    sub: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = Palette.Card,
        shadowElevation = 3.dp
    ) {
        Row(Modifier.fillMaxSize().padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) { Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(16.dp)) }
            Spacer(Modifier.width(8.dp))
            Column {
                Text(title, fontSize = 6.5.sp, color = Palette.Sub)
                Text(value, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink, letterSpacing = (-0.2).sp)
                Text(sub, fontSize = 5.5.sp, color = Palette.Faint)
            }
        }
    }
}

@Composable
private fun Tile(
    title: String,
    sub: String,
    icon: ImageVector,
    tint: Color,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = Palette.Card
    ) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(9.dp))
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 9.5.sp, fontWeight = FontWeight.Bold)
                Text(sub, fontSize = 6.sp, color = Palette.Sub)
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = Color(0xFFC6C6CC),
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private fun fmt(v: Double): String = String.format(Locale.US, "%.2f", v)

private fun fmtSpeed(v: Double): String = when {
    v >= 100 -> String.format(Locale.US, "%.0f", v)
    v >= 10 -> String.format(Locale.US, "%.1f", v)
    else -> String.format(Locale.US, "%.2f", v)
}

private fun gb(bytes: Long): String = fmt(bytes / 1e9)
