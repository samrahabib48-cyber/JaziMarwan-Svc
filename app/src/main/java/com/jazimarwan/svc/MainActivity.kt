package com.jazimarwan.svc

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.widget.Button
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : AppCompatActivity() {

    private lateinit var usbManager: UsbManager
    private lateinit var logView: TextView
    private lateinit var scroll: ScrollView
    private lateinit var frpHelper: AdbFrpHelper

    private var cdc: UsbCdcAcm? = null
    private var currentDevice: UsbDevice? = null
    private var unboundBinding: String? = null

    private val scope = CoroutineScope(Dispatchers.Main)
    private val tf = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val ACTION_PERM = "com.jazimarwan.svc.USB_PERM"

    private val permReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, i: Intent) {
            if (i.action != ACTION_PERM) return
            val ok = i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
            val dev = i.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
            if (ok && dev != null) { log("✓ مُنح إذن USB"); connectModem(dev) }
            else log("✗ رُفض إذن USB")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        usbManager = getSystemService(Context.USB_SERVICE) as UsbManager
        logView = findViewById(R.id.logView)
        scroll = findViewById(R.id.scrollView)
        frpHelper = AdbFrpHelper(::log)

        findViewById<Button>(R.id.btnRoot).setOnClickListener { checkRoot() }
        findViewById<Button>(R.id.btnScan).setOnClickListener { scanAndConnect() }
        findViewById<Button>(R.id.btnActivate).setOnClickListener { activateAdb() }
        findViewById<Button>(R.id.btnFrp).setOnClickListener { removeFrp() }
        findViewById<Button>(R.id.btnClear).setOnClickListener { logView.text = "" }

        val filter = IntentFilter(ACTION_PERM)
        ContextCompat.registerReceiver(this, permReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        log("Jazi Marwan Service — جاهز")
        if (!RootShell.isRooted()) log("⚠ التطبيق يحتاج صلاحيات Root للعمل الكامل")
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(permReceiver) } catch (_: Exception) {}
        cdc?.close()
        unboundBinding?.let { RootShell.bindCdc(it) }
    }

    private fun log(msg: String) {
        logView.append("[" + tf.format(Date()) + "] " + msg + "\n")
        scroll.post { scroll.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun checkRoot() {
        scope.launch(Dispatchers.IO) {
            val rooted = RootShell.isRooted()
            val bindings = RootShell.listCdcBindings()
            scope.launch(Dispatchers.Main) {
                log(if (rooted) "✓ Root متاح" else "✗ Root غير متاح")
                log("CDC bindings: " + bindings.joinToString(", ").ifEmpty { "(none)" })
            }
        }
    }

    private fun scanAndConnect() {
        val list = usbManager.deviceList.values
        if (list.isEmpty()) { log("لا توجد أجهزة USB"); return }
        list.forEach { log("• " + it.deviceName + " " + it.vendorId.toString(16) + ":" + it.productId.toString(16)) }

        val target = list.firstOrNull { findCdc(it) != null }
        if (target == null) { log("✗ لا توجد واجهة CDC ACM — تأكد من *#0*#"); return }

        if (!usbManager.hasPermission(target)) {
            val pi = PendingIntent.getBroadcast(
                this, 0, Intent(ACTION_PERM),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            usbManager.requestPermission(target, pi)
            log("… في انتظار إذن USB")
        } else connectModem(target)
    }

    private fun connectModem(device: UsbDevice) {
        currentDevice = device
        val iface = findCdc(device) ?: run { log("✗ لا CDC"); return }

        scope.launch(Dispatchers.IO) {
            val bindings = RootShell.listCdcBindings()
            if (bindings.isNotEmpty()) {
                scope.launch(Dispatchers.Main) { log("… فصل cdc_acm عن " + bindings[0]) }
                RootShell.unbindCdc(bindings[0])
                unboundBinding = bindings[0]
                Thread.sleep(300)
            }
            scope.launch(Dispatchers.Main) { doClaim(device, iface) }
        }
    }

    private fun doClaim(device: UsbDevice, iface: UsbInterface) {
        val conn = usbManager.openDevice(device) ?: run { log("✗ فشل فتح الجهاز"); return }
        val acm = UsbCdcAcm(conn, iface)
        if (!acm.open(force = true)) {
            log("✗ فشل claim — جرّب Root وفحص cdc_acm bindings")
            conn.close(); return
        }
        acm.setLineCoding(115200)
        acm.setControlLineState(0x03)
        cdc = acm
        log("✓ متصل بواجهة CDC ACM. اضغط «تفعيل ADB».")
    }

    private fun activateAdb() {
        val acm = cdc ?: run { log("✗ لا اتصال — اضغط «فحص»"); return }
        val runner = AtCommandRunner(acm, ::log)
        scope.launch(Dispatchers.IO) {
            try { runner.activateAdb() }
            catch (e: Exception) { scope.launch(Dispatchers.Main) { log("✗ " + e.message) } }
        }
    }

    private fun removeFrp() {
        scope.launch(Dispatchers.IO) { frpHelper.removeFrp() }
    }

    private fun findCdc(device: UsbDevice): UsbInterface? {
        for (i in 0 until device.interfaceCount) {
            val iface = device.getInterface(i)
            if (iface.interfaceClass == 2 && iface.interfaceSubclass == 2) return iface
        }
        return null
    }
}
