package com.nixonshock.lordofthering

import android.content.Context
import android.os.Build
import android.Manifest
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

fun startOfDay(ts: Long = System.currentTimeMillis()): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = ts
    c.set(Calendar.HOUR_OF_DAY, 0)
    c.set(Calendar.MINUTE, 0)
    c.set(Calendar.SECOND, 0)
    c.set(Calendar.MILLISECOND, 0)
    return c.timeInMillis
}

fun fmtTime(ts: Long): String =
    SimpleDateFormat("EEE d MMM HH:mm", Locale.getDefault()).format(Date(ts))

/** In-memory + on-disk log so we can see exactly what the ring sent, even from background syncs. */
object AppLog {
    private val lines = ArrayDeque<String>()
    private val _flow = MutableStateFlow<List<String>>(emptyList())
    val flow: StateFlow<List<String>> = _flow
    private var file: File? = null
    private val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)

    @Synchronized
    fun init(ctx: Context) {
        val f = File(ctx.filesDir, "ring.log")
        file = f
        if (f.exists()) {
            f.readLines().takeLast(300).forEach { lines.addLast(it) }
            _flow.value = lines.toList()
        }
    }

    @Synchronized
    fun d(msg: String) {
        val line = "${fmt.format(Date())} $msg"
        lines.addLast(line)
        while (lines.size > 400) lines.removeFirst()
        _flow.value = lines.toList()
        val f = file ?: return
        try {
            f.appendText(line + "\n")
            if (f.length() > 200_000) f.writeText(lines.joinToString("\n") + "\n")
        } catch (_: Exception) {
        }
    }
}

object Perms {
    fun required(): Array<String> {
        val l = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 31) {
            l.add(Manifest.permission.BLUETOOTH_SCAN)
            l.add(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            l.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (Build.VERSION.SDK_INT >= 33) l.add(Manifest.permission.POST_NOTIFICATIONS)
        return l.toTypedArray()
    }

    private fun granted(ctx: Context, p: String) =
        ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun hasBle(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= 31)
            granted(ctx, Manifest.permission.BLUETOOTH_SCAN) && granted(ctx, Manifest.permission.BLUETOOTH_CONNECT)
        else granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)

    fun hasAll(ctx: Context): Boolean = required().all { granted(ctx, it) }
}
