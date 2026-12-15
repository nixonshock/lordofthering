package com.nixonshock.lordofthering

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object Notifier {
    private const val CH = "alerts"

    fun init(ctx: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(NotificationChannel(CH, "Health alerts", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    @SuppressLint("MissingPermission")
    fun alert(ctx: Context, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val n = NotificationCompat.Builder(ctx, CH)
            .setSmallIcon(android.R.drawable.ic_dialog_alert)
            .setContentTitle("Ring alert")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build()
        NotificationManagerCompat.from(ctx).notify((System.currentTimeMillis() % 100_000).toInt(), n)
    }
}

object AlertEngine {
    private const val RECENT_MS = 90 * 60_000L
    private const val COOLDOWN_MS = 15 * 60_000L

    /** Only looks at readings newer than the last evaluated one, so old log data never re-alerts. */
    suspend fun evaluate(ctx: Context, readings: List<Reading>) {
        val p = Prefs(ctx)
        val dao = AppDb.get(ctx).dao()
        val now = System.currentTimeMillis()

        fun fresh(type: String): List<Reading> {
            val cursor = p.getLong("eval_$type")
            val list = readings.filter { it.type == type && it.ts > cursor && now - it.ts < RECENT_MS }
            val maxTs = readings.filter { it.type == type }.maxOfOrNull { it.ts }
            if (maxTs != null && maxTs > cursor) p.putLong("eval_$type", maxTs)
            return list
        }

        suspend fun fire(key: String, msg: String) {
            if (now - p.getLong("last_$key") < COOLDOWN_MS) return
            p.putLong("last_$key", now)
            AppLog.d("ALERT: $msg")
            Notifier.alert(ctx, msg)
            dao.insertAlert(AlertEvent(ts = now, message = msg))
        }

        val hr = fresh("hr")
        if (p.hrHighOn) {
            val worst = hr.maxOfOrNull { it.value }
            if (worst != null && worst > p.hrHigh) fire("hrHigh", "Heart rate ${worst.toInt()} bpm is above ${p.hrHigh}")
        }
        if (p.hrLowOn) {
            val worst = hr.minOfOrNull { it.value }
            if (worst != null && worst < p.hrLow) fire("hrLow", "Heart rate ${worst.toInt()} bpm is below ${p.hrLow}")
        }
        if (p.spo2LowOn) {
            val worst = fresh("spo2").minOfOrNull { it.value }
            if (worst != null && worst < p.spo2Low) fire("spo2Low", "Blood oxygen ${worst.toInt()}% is below ${p.spo2Low}%")
        }
        if (p.battLowOn) {
            val b = readings.filter { it.type == "battery" }.minOfOrNull { it.value }
            if (b != null && b < p.battLow) fire("battLow", "Ring battery is at ${b.toInt()}%")
        }
    }
}
