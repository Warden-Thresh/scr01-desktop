package com.scr01.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.app.usage.NetworkStatsManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.TrafficStats
import android.os.SystemClock
import android.provider.Settings
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class UsageState(
    val ok: Boolean = false,
    val monthUsed: Long = 0,
    val monthLimit: Long = 0,
    val daysUsed: Long = 0,
    val daysLimit: Long = 0,
    val todayUsed: Long = 0,
    val startLabel: String = "--.--",
    val monthRange: String = "",
    val daysRange: String = "",
    val error: String = ""
)

object UsageRepo {
    fun load(ctx: Context): UsageState {
        return try {
            val cr = ctx.contentResolver
            val startDay = Settings.System.getInt(cr, "mhs_data_usage_month_start_billing", 1)
            val monthGb = Settings.System.getFloat(cr, "mhs_data_usage_month_max", 0f)
            val daysGb = Settings.System.getFloat(cr, "mhs_data_usage_days_max", 0f)

            val now = Calendar.getInstance()
            val start = (now.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                val sd = startDay.coerceIn(1, 28)
                if (get(Calendar.DAY_OF_MONTH) >= sd) set(Calendar.DAY_OF_MONTH, sd)
                else { add(Calendar.MONTH, -1); set(Calendar.DAY_OF_MONTH, sd) }
            }
            val end = (start.clone() as Calendar).apply {
                add(Calendar.MONTH, 1); add(Calendar.DAY_OF_MONTH, -1)
            }
            val d0 = (now.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
                add(Calendar.DAY_OF_MONTH, -2)
            }
            val t0 = (now.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }

            val nsm = ctx.getSystemService(NetworkStatsManager::class.java)
            val nowMs = System.currentTimeMillis()
            val monthUsed = query(nsm, start.timeInMillis, nowMs)
            val daysUsed = query(nsm, d0.timeInMillis, nowMs)
            val todayUsed = query(nsm, t0.timeInMillis, nowMs)
            val f = SimpleDateFormat("MM.dd", Locale.CHINA)

            UsageState(
                ok = true,
                monthUsed = monthUsed,
                monthLimit = (monthGb * 1e9).toLong(),
                daysUsed = daysUsed,
                daysLimit = (daysGb * 1e9).toLong(),
                todayUsed = todayUsed,
                startLabel = f.format(start.time),
                monthRange = "${f.format(start.time)} ~ ${f.format(end.time)}",
                daysRange = "${f.format(d0.time)} ~ ${f.format(now.time)}"
            )
        } catch (e: SecurityException) {
            UsageState(ok = false, error = "需要「使用情况访问」权限")
        } catch (t: Throwable) {
            UsageState(ok = false, error = "读取失败：${t.javaClass.simpleName}")
        }
    }

    private fun query(nsm: NetworkStatsManager?, from: Long, to: Long): Long {
        if (nsm == null) return 0
        val b = nsm.querySummaryForDevice(ConnectivityManager.TYPE_MOBILE, null, from, to)
        return b.rxBytes + b.txBytes
    }
}

data class UsageTotals(
    val today: Long = 0,
    val week: Long = 0,
    val month: Long = 0,
    val total: Long = 0,
    val cost: Double = 0.0,
    val daily: List<Long> = emptyList()
)

data class QuotaState(
    val dsBalance: String? = null,
    val dsCurrency: String = "CNY",
    val dsError: String? = "未配置",
    val cxPrimary: Int? = null,
    val cxSecondary: Int? = null,
    val cxPrimaryReset: Long = 0,
    val cxSecondaryReset: Long = 0,
    val cxPlan: String = "",
    val cxResetCredits: Int = 0,
    val cxError: String? = "未配置",
    val updatedAt: String = "",
    val usage: UsageTotals? = null,
    val stale: Boolean = false
)

object QuotaRepo {
    fun load(ctx: Context): QuotaState {
        readPushedQuota(ctx)?.let { return it }
        fetchNetwork(ctx)?.let { return it }
        val cfg = loadConfig(ctx) ?: return QuotaState()
        val dsKey = cfg.optString("deepseekKey", "")
        val cxToken = cfg.optString("codexToken", "")
        val cxAccount = cfg.optString("codexAccountId", "")

        var state = QuotaState(dsError = "未配置 Key", cxError = "未配置 Token")

        if (dsKey.isNotEmpty()) {
            state = try {
                val o = get("https://api.deepseek.com/user/balance", dsKey, null)
                val infos = o.optJSONArray("balance_infos")
                if (infos != null && infos.length() > 0) {
                    val b = infos.getJSONObject(0)
                    state.copy(
                        dsBalance = b.optString("total_balance", "0"),
                        dsCurrency = b.optString("currency", "CNY"),
                        dsError = null
                    )
                } else state.copy(dsError = "无余额数据")
            } catch (t: Throwable) {
                state.copy(dsError = shortErr(t))
            }
        }

        if (cxToken.isNotEmpty() && cxAccount.isNotEmpty()) {
            state = try {
                val o = get("https://chatgpt.com/backend-api/wham/usage", cxToken, cxAccount)
                val rl = o.optJSONObject("rate_limit")
                val p = rl?.optJSONObject("primary_window")
                val s = rl?.optJSONObject("secondary_window")
                state.copy(
                    cxPlan = o.optString("plan_type", ""),
                    cxPrimary = p?.optInt("used_percent", -1)?.takeIf { it >= 0 },
                    cxPrimaryReset = p?.optLong("reset_after_seconds", 0) ?: 0,
                    cxSecondary = s?.optInt("used_percent", -1)?.takeIf { it >= 0 },
                    cxSecondaryReset = s?.optLong("reset_after_seconds", 0) ?: 0,
                    cxError = if (p == null) "无额度字段" else null
                )
            } catch (t: Throwable) {
                state.copy(cxError = shortErr(t))
            }
        }
        return state.copy(updatedAt = SimpleDateFormat("HH:mm", Locale.CHINA).format(Date()))
    }

    /** Mac 侧推送/缓存/网络拉取的结果统一解析。 */
    private fun parseQuota(o: JSONObject, stale: Boolean = false): QuotaState {
        var out = QuotaState(stale = stale)
        val cx = o.optJSONObject("codex")
        if (cx != null) {
            val cxErr = cx.optString("error", "").takeIf { it.isNotEmpty() && it != "null" }
            out = out.copy(
                cxPlan = cx.optString("plan", ""),
                cxResetCredits = cx.optInt("resetCredits", 0),
                cxPrimary = cx.optInt("primary", -1).takeIf { it >= 0 },
                cxPrimaryReset = cx.optLong("primaryReset", 0),
                cxSecondary = cx.optInt("secondary", -1).takeIf { it >= 0 },
                cxSecondaryReset = cx.optLong("secondaryReset", 0),
                cxError = cxErr
            )
        }
        val ds = o.optJSONObject("deepseek")
        if (ds != null) {
            val err = ds.optString("error", "").takeIf { it.isNotEmpty() && it != "null" }
            val bal = ds.optString("balance", "").takeIf { it.isNotEmpty() && it != "null" }
            out = out.copy(
                dsBalance = bal,
                dsCurrency = ds.optString("currency", "CNY"),
                dsError = err ?: if (bal == null) "无余额数据" else null
            )
        }
        val us = o.optJSONObject("usage")
        if (us != null && us.optString("error", "").isEmpty()) {
            val arr = us.optJSONArray("daily")
            val daily = ArrayList<Long>()
            if (arr != null) for (i in 0 until arr.length()) daily.add(arr.optLong(i))
            out = out.copy(
                usage = UsageTotals(
                    today = us.optLong("today", 0),
                    week = us.optLong("week", 0),
                    month = us.optLong("month", 0),
                    total = us.optLong("total", 0),
                    cost = us.optDouble("cost", 0.0),
                    daily = daily
                )
            )
        }
        val gen = o.optString("generatedAt", "")
        if (gen.length >= 16) out = out.copy(updatedAt = gen.substring(11, 16))
        return out
    }

    private fun readPushedQuota(ctx: Context): QuotaState? {
        return try {
            val f = File(ctx.getExternalFilesDir(null), "quota.json")
            if (!f.exists()) return null
            parseQuota(JSONObject(f.readText()))
        } catch (t: Throwable) {
            android.util.Log.e("SCR01", "quota.json parse failed: $t")
            null
        }
    }

    /** 网络优先：配置地址 → 缓存地址 → UDP 发现，逐个尝试；失败时用缓存并标记 stale。 */
    private fun fetchNetwork(ctx: Context): QuotaState? {
        val prefs = ctx.getSharedPreferences("quota_net", Context.MODE_PRIVATE)
        val cfg = loadConfig(ctx)
        val token = cfg?.optString("quotaToken", "") ?: ""
        val bases = LinkedHashSet<String>()
        cfg?.optString("quotaUrl", "")?.takeIf { it.isNotEmpty() }?.let { bases.add(it) }
        prefs.getString("base", "")?.takeIf { it.isNotEmpty() }?.let { bases.add(it) }
        for (base in bases) {
            httpFetch(base, token)?.let { (state, text) ->
                prefs.edit().putString("base", base).putString("cache", text).apply()
                android.util.Log.i("SCR01", "quota fetched from $base")
                return state
            }
        }
        val discovered = discoverBase()
        if (discovered.isNotEmpty() && discovered !in bases) {
            httpFetch(discovered, token)?.let { (state, text) ->
                prefs.edit().putString("base", discovered).putString("cache", text).apply()
                android.util.Log.i("SCR01", "quota fetched from $discovered (discovered)")
                return state
            }
        }
        val cached = prefs.getString("cache", "") ?: ""
        return if (cached.isEmpty()) null
        else runCatching { parseQuota(JSONObject(cached), stale = true) }.getOrNull()
    }

    private fun httpFetch(base: String, token: String): Pair<QuotaState, String>? {
        return try {
            val url = base.trimEnd('/') + "/quota"
            val conn = java.net.URL(url).openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 3000
            conn.readTimeout = 4000
            if (token.isNotEmpty()) conn.setRequestProperty("X-Scr01-Token", token)
            if (conn.responseCode != 200) throw RuntimeException("HTTP ${conn.responseCode}")
            val text = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()
            parseQuota(JSONObject(text)) to text
        } catch (t: Throwable) {
            android.util.Log.w("SCR01", "quota fetch failed ($base): ${t.message}")
            null
        }
    }

    /** UDP 广播发现 Mac（监听 9099，收到探测包后回 IP:port）。 */
    private fun discoverBase(): String {
        return try {
            val s = java.net.DatagramSocket()
            s.soTimeout = 1500
            s.broadcast = true
            val probe = "SCR01_DISCOVER".toByteArray()
            s.send(java.net.DatagramPacket(probe, probe.size, java.net.InetAddress.getByName("255.255.255.255"), 9099))
            val buf = ByteArray(512)
            val pkt = java.net.DatagramPacket(buf, buf.size)
            s.receive(pkt)
            s.close()
            val o = JSONObject(String(pkt.data, 0, pkt.length))
            val ip = o.optString("ip", "")
            val port = o.optInt("port", 8787)
            if (ip.isEmpty()) "" else "http://$ip:$port"
        } catch (t: Throwable) {
            ""
        }
    }

    private fun loadConfig(ctx: Context): JSONObject? {
        val candidates = listOfNotNull(
            ctx.getExternalFilesDir(null)?.let { File(it, "config.json") },
            File(ctx.filesDir, "config.json")
        )
        for (f in candidates) {
            try {
                android.util.Log.i("SCR01", "config candidate=${f.absolutePath} exists=${f.exists()} len=${if (f.exists()) f.length() else -1}")
                if (!f.exists()) continue
                val text = BufferedReader(InputStreamReader(FileInputStream(f), "UTF-8")).use { it.readText() }
                val o = JSONObject(text)
                android.util.Log.i("SCR01", "config loaded, keys=${o.keys().asSequence().toList()}")
                return o
            } catch (t: Throwable) {
                android.util.Log.e("SCR01", "config parse failed: ${t}")
            }
        }
        android.util.Log.e("SCR01", "config not found")
        return null
    }

    private fun get(url: String, token: String, account: String?): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 10000
        c.setRequestProperty("Authorization", "Bearer $token")
        c.setRequestProperty("Accept", "application/json")
        if (account != null) c.setRequestProperty("ChatGPT-Account-Id", account)
        if (c.responseCode != 200) throw RuntimeException("HTTP ${c.responseCode}")
        return BufferedReader(InputStreamReader(c.inputStream, "UTF-8")).use { JSONObject(it.readText()) }
    }

    private fun shortErr(t: Throwable): String {
        val m = (t.message ?: "").lowercase()
        return when {
            m.contains("401") -> "Key 无效"
            m.contains("403") -> "无权限"
            m.contains("429") -> "请求过多"
            m.contains("failed to connect") || m.contains("unable to resolve") -> "网络不可达"
            m.contains("timeout") -> "连接超时"
            else -> "请求失败"
        }
    }

    fun resetText(seconds: Long): String {
        if (seconds <= 0) return ""
        val d = seconds / 86400
        val h = (seconds % 86400) / 3600
        val m = (seconds % 3600) / 60
        return when {
            d > 0 -> "$d 天后重置"
            h > 0 -> "${h}h${if (m > 0) "${m}m" else ""} 后重置"
            else -> "${m.coerceAtLeast(1)}m 后重置"
        }
    }
}

data class StatusState(
    val signalDbm: Int? = null,
    val signalLevel: Int? = null,
    val netType: String = "",
    val battery: Int = -1,
    val batteryTemp: Float = 0f,
    val charging: Boolean = false,
    val uptimeMin: Long = 0,
    val memAvailMb: Long = 0,
    val storageFreeGb: Double = 0.0,
    val latencyMs: Int? = null
)

object StatusRepo {
    fun load(ctx: Context, latency: Int?): StatusState {
        var signalDbm: Int? = null
        var level: Int? = null
        var net = ""
        try {
            val tm = ctx.getSystemService(android.telephony.TelephonyManager::class.java)
            net = when (tm?.dataNetworkType) {
                android.telephony.TelephonyManager.NETWORK_TYPE_NR -> "NR SA"
                android.telephony.TelephonyManager.NETWORK_TYPE_LTE -> "LTE"
                android.telephony.TelephonyManager.NETWORK_TYPE_HSPAP -> "HSPA+"
                else -> "—"
            }
            val ss = tm?.signalStrength
            if (ss != null) {
                level = ss.level
                runCatching {
                    val dbm = ss.javaClass.getMethod("getDbm").invoke(ss) as Int
                    if (dbm != Int.MAX_VALUE && dbm != 0) signalDbm = dbm
                }
                runCatching {
                    val nr = ss.javaClass.getMethod("getCellSignalStrengthNr").invoke(ss) ?: return@runCatching
                    val rsrp = nr.javaClass.getMethod("getSsRsrp").invoke(nr) as Int
                    android.util.Log.i("SCR01", "NR ssRsrp=$rsrp level=" + ss.level)
                    if (rsrp != Int.MAX_VALUE && rsrp != 0) {
                        signalDbm = rsrp
                        level = nr.javaClass.getMethod("getLevel").invoke(nr) as Int
                    }
                }.onFailure { android.util.Log.e("SCR01", "nr signal failed: $it") }
            }
        } catch (_: Throwable) {
        }

        var battery = -1
        var temp = 0f
        var charging = false
        try {
            val bm = ctx.getSystemService(android.os.BatteryManager::class.java)
            val i = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            if (i != null) {
                battery = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
                temp = i.getIntExtra(android.os.BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
                val st = i.getIntExtra(android.os.BatteryManager.EXTRA_STATUS, -1)
                charging = st == android.os.BatteryManager.BATTERY_STATUS_CHARGING ||
                        st == android.os.BatteryManager.BATTERY_STATUS_FULL
            }
            bm?.let { if (battery < 0) battery = it.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) }
        } catch (_: Throwable) {
        }

        var mem = 0L
        try {
            val am = ctx.getSystemService(android.app.ActivityManager::class.java)
            val mi = android.app.ActivityManager.MemoryInfo()
            am?.getMemoryInfo(mi)
            mem = mi.availMem / (1024 * 1024)
        } catch (_: Throwable) {
        }

        var storage = 0.0
        try {
            val sf = android.os.StatFs(android.os.Environment.getDataDirectory().path)
            storage = sf.availableBytes / 1e9
        } catch (_: Throwable) {
        }

        return StatusState(
            signalDbm = signalDbm,
            signalLevel = level,
            netType = net,
            battery = battery,
            batteryTemp = temp,
            charging = charging,
            uptimeMin = android.os.SystemClock.elapsedRealtime() / 60000,
            memAvailMb = mem,
            storageFreeGb = storage,
            latencyMs = latency
        )
    }

    /** 用 TCP connect 近似 RTT（Java 层无 ICMP）。 */
    fun probeLatency(timeoutMs: Int = 800): Int? {
        return try {
            val t0 = android.os.SystemClock.elapsedRealtime()
            java.net.Socket().use {
                it.connect(java.net.InetSocketAddress("223.5.5.5", 53), timeoutMs)
            }
            (android.os.SystemClock.elapsedRealtime() - t0).toInt()
        } catch (_: Throwable) {
            null
        }
    }
}

class SpeedMeter {
    private var lastRx = -1L
    private var lastTx = -1L
    private var lastT = 0L
    val rx = FloatArray(60)
    val tx = FloatArray(60)
    var count = 0
    var rxMbps by androidx.compose.runtime.mutableStateOf(0.0)
        private set
    var txMbps by androidx.compose.runtime.mutableStateOf(0.0)
        private set

    private var logged = false

    fun sample() {
        // 优先 /proc/net/dev：TrafficStats 不含热点转发流量
        var r = -1L
        var t = -1L
        val proc = readProcNetDev()
        if (proc != null) {
            r = proc.first
            t = proc.second
        } else {
            r = TrafficStats.getTotalRxBytes()
            t = TrafficStats.getTotalTxBytes()
        }
        val now = SystemClock.elapsedRealtime()
        if (!logged) {
            logged = true
            android.util.Log.i("SCR01", "speed sample rx=$r tx=$t")
        }
        if (r < 0 || t < 0) return
        if (lastRx >= 0 && now > lastT) {
            val dt = (now - lastT) / 1000.0
            rxMbps = ((r - lastRx) * 8.0 / dt / 1e6).coerceAtLeast(0.0)
            txMbps = ((t - lastTx) * 8.0 / dt / 1e6).coerceAtLeast(0.0)
            push(rx, rxMbps.toFloat())
            push(tx, txMbps.toFloat())
        }
        lastRx = r; lastTx = t; lastT = now
    }

    private fun readProcNetDev(): Pair<Long, Long>? {
        return try {
            val f = java.io.File("/proc/net/dev")
            if (!f.canRead()) return null
            var rx = 0L
            var tx = 0L
            f.forEachLine { line ->
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val parts = line.substring(idx + 1).trim().split(Regex("\\s+"))
                    if (parts.size >= 9) {
                        rx += parts[0].toLongOrNull() ?: 0L
                        tx += parts[8].toLongOrNull() ?: 0L
                    }
                }
            }
            rx to tx
        } catch (_: Throwable) {
            null
        }
    }

    private fun push(a: FloatArray, v: Float) {
        if (count < a.size) a[count] = v else { System.arraycopy(a, 1, a, 0, a.size - 1); a[a.size - 1] = v }
        if (count < a.size) count++
    }

    fun normalized(down: Boolean): FloatArray {
        val src = if (down) rx else tx
        val n = count.coerceAtMost(src.size)
        var max = 1e-3f
        for (i in 0 until n) max = maxOf(max, src[i])
        return FloatArray(n) { src[it] / max }
    }
}

object Lunar {
    private val MONTHS = arrayOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊")
    private val DAYS = arrayOf(
        "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
        "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
        "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"
    )

    fun of(date: Date, full: Boolean = false): String {
        val cc = android.icu.util.ChineseCalendar()
        cc.time = date
        val m = cc.get(android.icu.util.ChineseCalendar.MONTH) + 1
        val d = cc.get(android.icu.util.ChineseCalendar.DAY_OF_MONTH)
        if (m !in 1..12 || d !in 1..30) return ""
        return when {
            full -> "${MONTHS[m - 1]}月${DAYS[d - 1]}"
            d == 1 -> "${MONTHS[m - 1]}月"
            else -> DAYS[d - 1]
        }
    }
}

object History {
    fun record(ctx: Context, usedBytes: Long) {
        if (usedBytes <= 0) return
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        ctx.getSharedPreferences("hist", Context.MODE_PRIVATE).edit().putLong("d_$day", usedBytes).apply()
    }

    fun last7(ctx: Context, todayBytes: Long): FloatArray {
        val sp = ctx.getSharedPreferences("hist", Context.MODE_PRIVATE)
        val out = FloatArray(7)
        val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val cal = Calendar.getInstance()
        var prev = -1L
        for (i in 6 downTo 1) {
            val d = (cal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -i) }
            val v = sp.getLong("d_${f.format(d.time)}", -1L)
            if (v < 0) { out[6 - i] = 0f; prev = -1L }
            else { out[6 - i] = if (prev > 0 && v >= prev) (v - prev) / 1e9f else 0f; prev = v }
        }
        out[6] = (todayBytes / 1e9f).coerceAtLeast(0f)
        return out
    }
}
