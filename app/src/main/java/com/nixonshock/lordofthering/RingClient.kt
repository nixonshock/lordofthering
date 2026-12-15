package com.nixonshock.lordofthering

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

data class Found(val name: String, val address: String, val rssi: Int)

@SuppressLint("MissingPermission")
suspend fun scanDevices(ctx: Context, ms: Long = 10_000): List<Found> {
    val mgr = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    val scanner = mgr.adapter?.bluetoothLeScanner ?: return emptyList()
    val found = LinkedHashMap<String, Found>()
    val cb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val name = result.scanRecord?.deviceName ?: result.device.name ?: return
            synchronized(found) { found[result.device.address] = Found(name, result.device.address, result.rssi) }
        }
    }
    scanner.startScan(cb)
    delay(ms)
    scanner.stopScan(cb)
    return synchronized(found) { found.values.toList() }
}

@SuppressLint("MissingPermission")
@Suppress("DEPRECATION")
class RingClient(private val ctx: Context) {
    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private val inbox = Channel<ByteArray>(Channel.UNLIMITED)
    private var ready = CompletableDeferred<Boolean>()

    private fun handle(v: ByteArray?) {
        if (v == null) return
        AppLog.d("<- ${RingProtocol.hex(v)}")
        inbox.trySend(v.copyOf())
    }

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            AppLog.d("gatt state=$newState status=$status")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices()
            } else {
                ready.complete(false)
                g.close()
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val svc = g.getService(RingProtocol.SERVICE)
            val tx = svc?.getCharacteristic(RingProtocol.TX)
            rx = svc?.getCharacteristic(RingProtocol.RX)
            if (svc == null || tx == null || rx == null) {
                AppLog.d("ring service not found (status=$status)")
                ready.complete(false)
                return
            }
            g.setCharacteristicNotification(tx, true)
            val d = tx.getDescriptor(RingProtocol.CCCD)
            d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            g.writeDescriptor(d)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            ready.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        // Called on Android 13+
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            handle(value)
        }

        // Called on Android 12 and below
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            handle(c.value)
        }
    }

    suspend fun connect(address: String, timeoutMs: Long = 20_000): Boolean {
        val mgr = ctx.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = mgr.adapter
        if (adapter == null || !adapter.isEnabled) {
            AppLog.d("bluetooth is off")
            return false
        }
        ready = CompletableDeferred()
        AppLog.d("connecting to $address")
        gatt = adapter.getRemoteDevice(address).connectGatt(ctx, false, cb, BluetoothDevice.TRANSPORT_LE)
        val ok = withTimeoutOrNull(timeoutMs) { ready.await() } ?: false
        if (!ok) close()
        return ok
    }

    suspend fun send(p: ByteArray) {
        val c = rx ?: return
        AppLog.d("-> ${RingProtocol.hex(p)}")
        c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        c.value = p
        gatt?.writeCharacteristic(c)
        delay(40)
    }

    suspend fun receive(timeoutMs: Long): ByteArray? = withTimeoutOrNull(timeoutMs) { inbox.receive() }

    /** Send a request and collect every response packet for [cmd] until the ring goes quiet. */
    suspend fun request(p: ByteArray, cmd: Int, idleMs: Long = 1500, maxMs: Long = 10_000): List<ByteArray> {
        while (inbox.tryReceive().isSuccess) { /* drop stale packets */ }
        send(p)
        val out = mutableListOf<ByteArray>()
        val start = System.currentTimeMillis()
        while (System.currentTimeMillis() - start < maxMs) {
            val pkt = receive(idleMs) ?: break
            if (pkt[0].u() == cmd) out.add(pkt)
        }
        return out
    }

    fun close() {
        try {
            gatt?.disconnect()
            gatt?.close()
        } catch (_: Exception) {
        }
        gatt = null
    }
}
