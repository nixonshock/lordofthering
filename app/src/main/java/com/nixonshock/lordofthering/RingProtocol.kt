package com.nixonshock.lordofthering

import java.util.Calendar
import java.util.UUID

fun Byte.u(): Int = toInt() and 0xFF

/**
 * Colmi R02-family ("QRing") protocol. Every packet is 16 bytes:
 * byte 0 = command, bytes 1..14 = payload, byte 15 = sum(bytes 0..14) & 0xFF.
 *
 * Based on the community reverse-engineering in tahnok/colmi_r02_client. The R09 should behave
 * the same, but any command whose response looks wrong shows up in the in-app log.
 */
object RingProtocol {
    val SERVICE: UUID = UUID.fromString("6e40fff0-b5a3-f393-e0a9-e50e24dcca9e")
    val RX: UUID = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e") // we write here
    val TX: UUID = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e") // ring notifies here
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val CMD_SET_TIME = 0x01
    const val CMD_BATTERY = 0x03
    const val CMD_READ_HR_LOG = 0x15
    const val CMD_STEPS = 0x43
    const val CMD_REALTIME = 0x69
    const val CMD_STOP_REALTIME = 0x6A

    const val TYPE_HR = 1
    const val TYPE_SPO2 = 3

    fun packet(cmd: Int, vararg payload: Int): ByteArray {
        val p = ByteArray(16)
        p[0] = cmd.toByte()
        for (i in payload.indices) {
            if (i < 14) p[i + 1] = payload[i].toByte()
        }
        var sum = 0
        for (i in 0 until 15) sum += p[i].u()
        p[15] = (sum and 0xFF).toByte()
        return p
    }

    private fun bcd(v: Int): Int = ((v / 10) shl 4) or (v % 10)

    fun setTime(c: Calendar = Calendar.getInstance()): ByteArray = packet(
        CMD_SET_TIME,
        bcd(c.get(Calendar.YEAR) % 100),
        bcd(c.get(Calendar.MONTH) + 1),
        bcd(c.get(Calendar.DAY_OF_MONTH)),
        bcd(c.get(Calendar.HOUR_OF_DAY)),
        bcd(c.get(Calendar.MINUTE)),
        bcd(c.get(Calendar.SECOND)),
        1, // language: English
    )

    fun battery(): ByteArray = packet(CMD_BATTERY)

    fun startRealtime(type: Int): ByteArray = packet(CMD_REALTIME, type, 1)
    fun stopRealtime(type: Int): ByteArray = packet(CMD_STOP_REALTIME, type, 0, 0)

    /** Request the heart-rate log for the day starting at [dayStartEpochSec] (local midnight). */
    fun readHrLog(dayStartEpochSec: Long): ByteArray = packet(
        CMD_READ_HR_LOG,
        (dayStartEpochSec and 0xFF).toInt(),
        ((dayStartEpochSec shr 8) and 0xFF).toInt(),
        ((dayStartEpochSec shr 16) and 0xFF).toInt(),
        ((dayStartEpochSec shr 24) and 0xFF).toInt(),
    )

    /** dayOffset 0 = today, 1 = yesterday. */
    fun readSteps(dayOffset: Int): ByteArray = packet(CMD_STEPS, dayOffset, 0x0f, 0x00, 0x5f, 0x01)

    data class HrSample(val minuteOfDay: Int, val bpm: Int)

    /**
     * HR log response: packet[1]==0 header (packet[2]=count, packet[3]=interval minutes),
     * packet[1]==1 first data (timestamp in 2..5, 9 values in 6..14), later packets 13 values in 2..14.
     * A value of 0 means "no reading". packet[1]==0xFF means no data.
     */
    fun parseHrLog(pkts: List<ByteArray>): List<HrSample> {
        val out = mutableListOf<HrSample>()
        var interval = 5
        var idx = 0
        for (p in pkts) {
            val sub = p[1].u()
            if (sub == 0xFF) return emptyList()
            if (sub == 0) {
                val i = p[3].u()
                if (i > 0) interval = i
                continue
            }
            val start = if (sub == 1) 6 else 2
            if (sub == 1) idx = 0
            for (i in start..14) {
                val v = p[i].u()
                if (v > 0) out.add(HrSample(idx * interval, v))
                idx++
            }
        }
        return out
    }

    /**
     * Steps response: packet[1]==0xFF no data, packet[1]==0xF0 header, otherwise a 15-minute slot:
     * [1..3]=BCD y/m/d, [4]=slot index, [7..8]=calories, [9..10]=steps, [11..12]=distance (LE).
     * Returns total steps for the day, or null when there is nothing usable.
     */
    fun parseSteps(pkts: List<ByteArray>): Int? {
        var steps = 0
        var any = false
        val seen = HashSet<Int>()
        for (p in pkts) {
            val sub = p[1].u()
            if (sub == 0xFF) return null
            if (sub == 0xF0) continue
            val slot = p[4].u()
            if (!seen.add(slot)) continue
            steps += p[9].u() or (p[10].u() shl 8)
            any = true
        }
        return if (any) steps else null
    }

    fun hex(b: ByteArray): String = b.joinToString(" ") { "%02x".format(it) }
}
