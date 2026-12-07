package com.scr01.desktop

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.IBinder

/** 亮屏时拉起自定义锁屏（需要悬浮窗权限获得后台启动豁免）。 */
class LockService : Service() {
    private var screenOn: BroadcastReceiver? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel("scrdesk", "SCR01 桌面", NotificationManager.IMPORTANCE_MIN)
        )
        val notification = Notification.Builder(this, "scrdesk")
            .setContentTitle("SCR01 桌面服务")
            .setContentText("亮屏时显示自定义锁屏")
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setOngoing(true)
            .build()
        startForeground(1, notification)

        screenOn = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val i = Intent(context, LockActivity::class.java)
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                runCatching { context.startActivity(i) }
            }
        }
        registerReceiver(screenOn, IntentFilter(Intent.ACTION_SCREEN_ON))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        super.onDestroy()
        screenOn?.let { runCatching { unregisterReceiver(it) } }
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
