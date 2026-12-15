package com.nixonshock.lordofthering

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

object Syncer {
    private val mutex = Mutex()
    private const val HOUR = 3_600_000L

    /** Connect to the ring, pull new data, store it, evaluate alert rules. Returns true on success. */
    suspend fun run(ctx: Context, forceSpot: Boolean = false): Boolean =
        mutex.withLock { withContext(Dispatchers.IO) { doRun(ctx.applicationContext, forceSpot) } }

    private suspend fun doRun(ctx: Context, forceSpot: Boolean): Boolean {
        val prefs = Prefs(ctx)
        val addr = prefs.deviceAddress
        if (addr == null) {
            AppLog.d("sync skipped: no ring paired")
            return false
        }
        if (!Perms.hasBle(ctx)) {
            AppLog.d("sync skipped: bluetooth permission missing")
            return false
        }
        val dao = AppDb.get(ctx).dao()
        val client = RingClient(ctx)
        try {
            var ok = client.connect(addr)
            if (!ok) {
                delay(2000)
                ok = client.connect(addr)
            }
            if (!ok) {
                AppLog.d("connect failed - is the ring still connected to the QRing app? Close/forget it there.")
                return false
            }

            val now = System.currentTimeMillis()
            val readings = mutableListOf<Reading>()

            client.send(RingProtocol.setTime())

            var charging = false
            client.request(RingProtocol.battery(), RingProtocol.CMD_BATTERY, idleMs = 800).firstOrNull()?.let {
                readings.add(Reading(type = "battery", ts = now, value = it[1].u().toDouble()))
                charging = it[2].u() != 0
                AppLog.d("battery ${it[1].u()}% charging=$charging")
            }

            // Heart-rate log (the ring records on its own, roughly every 5 minutes)
            val today = startOfDay()
            val yesterday = startOfDay(today - HOUR)
            val twoDays = prefs.lastSyncTs < today
            val days = if (twoDays) listOf(yesterday, today) else listOf(today)
            for (dayStart in days) {
                val pk = client.request(
                    RingProtocol.readHrLog(dayStart / 1000),
                    RingProtocol.CMD_READ_HR_LOG,
                    idleMs = 2000,
                    maxMs = 15_000,
                )
                val samples = RingProtocol.parseHrLog(pk)
                AppLog.d("hr log day=${fmtTime(dayStart)} packets=${pk.size} samples=${samples.size}")
                for (s in samples) {
                    val ts = dayStart + s.minuteOfDay * 60_000L
                    if (ts <= now + 5 * 60_000L) readings.add(Reading(type = "hr", ts = ts, value = s.bpm.toDouble()))
                }
            }

            // Steps
            val offsets = if (twoDays) listOf(1, 0) else listOf(0)
            for (off in offsets) {
                val pk = client.request(RingProtocol.readSteps(off), RingProtocol.CMD_STEPS, idleMs = 2000, maxMs = 12_000)
                val total = RingProtocol.parseSteps(pk)
                AppLog.d("steps offset=$off packets=${pk.size} total=$total")
                if (total != null) {
                    val dayStart = if (off == 0) today else yesterday
                    readings.add(Reading(type = "steps_day", ts = dayStart, value = total.toDouble()))
                }
            }

            // Spot checks (SpO2 isn't in the ring's passive log we can read yet, so measure it).
            if (!charging && (forceSpot || now - prefs.lastSpotTs > HOUR - 5 * 60_000L)) {
                val spo2 = measure(client, RingProtocol.TYPE_SPO2)
                AppLog.d("spot spo2=$spo2")
                if (spo2 != null) readings.add(Reading(type = "spo2", ts = System.currentTimeMillis(), value = spo2.toDouble()))
                val hr = measure(client, RingProtocol.TYPE_HR)
                AppLog.d("spot hr=$hr")
                if (hr != null) readings.add(Reading(type = "hr", ts = System.currentTimeMillis(), value = hr.toDouble()))
                prefs.lastSpotTs = System.currentTimeMillis()
            }

            dao.insertReadings(readings)
            prefs.lastSyncTs = System.currentTimeMillis()
            AppLog.d("sync ok: stored ${readings.size} readings")
            AlertEngine.evaluate(ctx, readings)
            return true
        } catch (e: Exception) {
            AppLog.d("sync error: ${e::class.simpleName} ${e.message}")
            return false
        } finally {
            client.close()
        }
    }

    /** Real-time measurement. Needs the ring worn; returns the median non-zero value or null. */
    private suspend fun measure(client: RingClient, type: Int, maxMs: Long = 40_000): Int? {
        client.send(RingProtocol.startRealtime(type))
        val values = mutableListOf<Int>()
        var failed = false
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < maxMs && values.size < 4) {
            val p = client.receive(3000) ?: continue
            if (p[0].u() != RingProtocol.CMD_REALTIME || p[1].u() != type) continue
            if (p[2].u() != 0) {
                failed = true
                break
            }
            val v = p[3].u()
            if (v > 0) values.add(v)
        }
        client.send(RingProtocol.stopRealtime(type))
        if (failed || values.isEmpty()) return null
        return values.sorted()[values.size / 2]
    }
}
