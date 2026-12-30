package com.jazimarwan.svc

import android.hardware.usb.*

class UsbCdcAcm(
    private val connection: UsbDeviceConnection,
    private val iface: UsbInterface
) {
    private var epIn: UsbEndpoint? = null
    private var epOut: UsbEndpoint? = null
    private var claimed = false

    companion object { const val TIMEOUT_MS = 1500 }

    fun open(force: Boolean = true): Boolean {
        if (!connection.claimInterface(iface, force)) return false
        claimed = true
        for (i in 0 until iface.endpointCount) {
            val ep = iface.getEndpoint(i)
            if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep else epOut = ep
            }
        }
        return epIn != null && epOut != null
    }

    fun setLineCoding(baud: Int = 115200): Boolean {
        val buf = java.nio.ByteBuffer.allocate(7)
            .order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buf.putInt(baud); buf.put(0); buf.put(0); buf.put(8)
        return connection.controlTransfer(
            0x21, 0x20, 0, iface.id, buf.array(), 7, TIMEOUT_MS
        ) >= 0
    }

    fun setControlLineState(dtrRts: Int = 0x03): Boolean =
        connection.controlTransfer(
            0x21, 0x22, dtrRts, iface.id, null, 0, TIMEOUT_MS
        ) >= 0

    fun write(data: ByteArray): Int =
        epOut?.let { connection.bulkTransfer(it, data, data.size, TIMEOUT_MS) } ?: -1

    fun read(maxLen: Int = 512, timeoutMs: Int = TIMEOUT_MS): ByteArray? {
        val ep = epIn ?: return null
        val buf = ByteArray(maxLen)
        val n = connection.bulkTransfer(ep, buf, maxLen, timeoutMs)
        return if (n > 0) buf.copyOf(n) else ByteArray(0)
    }

    fun close() {
        if (claimed) {
            try { connection.releaseInterface(iface) } catch (_: Exception) {}
            claimed = false
        }
    }
}
