package id.tapumi.pos.printing

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Sends raw bytes to one printer; each job opens and closes its own connection. */
fun interface Transport {
    /** Throws IOException when the printer cannot be reached; the sale is never affected. */
    suspend fun send(bytes: ByteArray)
}

class LanTransport(
    private val host: String,
    private val port: Int
) : Transport {
    override suspend fun send(bytes: ByteArray): Unit =
        withContext(Dispatchers.IO) {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), TIMEOUT_MILLIS)
                s.soTimeout = TIMEOUT_MILLIS
                s.getOutputStream().apply {
                    write(bytes)
                    flush()
                }
            }
        }

    private companion object {
        const val TIMEOUT_MILLIS = 5_000
    }
}

/** Bluetooth classic SPP; the built-in printer of most POS terminals appears here as a paired device. */
class BluetoothTransport(
    private val context: Context,
    private val address: String
) : Transport {
    @SuppressLint("MissingPermission")
    override suspend fun send(bytes: ByteArray): Unit =
        withContext(Dispatchers.IO) {
            if (!Permissions.bluetooth(context)) throw IOException("bluetooth permission")
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: throw IOException("no bluetooth")
            if (!adapter.isEnabled) throw IOException("bluetooth off")
            val device = adapter.getRemoteDevice(address)
            device.createRfcommSocketToServiceRecord(SPP).use { s ->
                adapter.cancelDiscovery()
                s.connect()
                s.outputStream.apply {
                    write(bytes)
                    flush()
                }
                // some printers drop the tail when the socket closes right after the last write
                Thread.sleep(CLOSE_DELAY_MILLIS)
            }
        }

    companion object {
        val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        private const val CLOSE_DELAY_MILLIS = 300L
    }
}

/** USB printer class (7) bulk OUT endpoint; asks the user for access the first time. */
class UsbTransport(
    private val context: Context,
    private val vendorId: Int,
    private val productId: Int
) : Transport {
    override suspend fun send(bytes: ByteArray) {
        val usb = context.getSystemService(UsbManager::class.java) ?: throw IOException("no usb host")
        val device =
            usb.deviceList.values.firstOrNull { it.vendorId == vendorId && it.productId == productId }
                ?: throw IOException("usb printer not connected")
        if (!usb.hasPermission(device) && !requestPermission(usb, device)) throw IOException("usb permission denied")
        withContext(Dispatchers.IO) {
            val (intf, out) =
                (0 until device.interfaceCount)
                    .map { device.getInterface(it) }
                    .firstNotNullOfOrNull { i ->
                        (0 until i.endpointCount)
                            .map { i.getEndpoint(it) }
                            .firstOrNull { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == UsbConstants.USB_DIR_OUT }
                            ?.let { i to it }
                    } ?: throw IOException("no bulk out endpoint")
            val conn = usb.openDevice(device) ?: throw IOException("usb open failed")
            try {
                if (!conn.claimInterface(intf, true)) throw IOException("usb claim failed")
                var offset = 0
                while (offset < bytes.size) {
                    val n = minOf(CHUNK, bytes.size - offset)
                    val sent = conn.bulkTransfer(out, bytes, offset, n, TIMEOUT_MILLIS)
                    if (sent <= 0) throw IOException("usb write failed")
                    offset += sent
                }
                conn.releaseInterface(intf)
            } finally {
                conn.close()
            }
        }
    }

    private suspend fun requestPermission(
        usb: UsbManager,
        device: UsbDevice
    ): Boolean =
        withTimeoutOrNull(PERMISSION_TIMEOUT_MILLIS) {
            suspendCancellableCoroutine { cont ->
                val receiver =
                    object : BroadcastReceiver() {
                        override fun onReceive(
                            c: Context,
                            intent: Intent
                        ) {
                            context.unregisterReceiver(this)
                            if (cont.isActive) cont.resume(intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false))
                        }
                    }
                val filter = IntentFilter(ACTION)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    context.registerReceiver(receiver, filter)
                }
                val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pi = PendingIntent.getBroadcast(context, 0, Intent(ACTION).setPackage(context.packageName), flags)
                usb.requestPermission(device, pi)
                cont.invokeOnCancellation { runCatching { context.unregisterReceiver(receiver) } }
            }
        } ?: false

    companion object {
        private const val ACTION = "id.tapumi.pos.USB_PRINTER_PERMISSION"
        private const val CHUNK = 4096
        private const val TIMEOUT_MILLIS = 5_000
        private const val PERMISSION_TIMEOUT_MILLIS = 60_000L

        /** USB devices that look like printers, for the settings list. */
        fun printers(context: Context): List<UsbDevice> =
            context
                .getSystemService(UsbManager::class.java)
                ?.deviceList
                ?.values
                ?.filter { d -> (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_PRINTER } }
                .orEmpty()
    }
}

object Permissions {
    fun bluetooth(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Paired devices as (name, address); empty without permission or Bluetooth. */
    @SuppressLint("MissingPermission")
    fun pairedDevices(context: Context): List<Pair<String, String>> {
        if (!bluetooth(context)) return emptyList()
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
        return runCatching { adapter.bondedDevices.map { (it.name ?: it.address) to it.address } }.getOrDefault(emptyList())
    }
}
