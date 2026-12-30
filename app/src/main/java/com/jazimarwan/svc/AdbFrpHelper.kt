package com.jazimarwan.svc

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AdbFrpHelper(private val log: (String) -> Unit) {

    private val frpCmds = listOf(
        "pm disable com.google.android.setupwizard",
        "pm clear com.sec.android.app.SecSetupWizard",
        "settings put secure user_setup_complete 1",
        "settings put global device_provisioned 1",
        "am start -n com.android.settings/com.android.settings.Settings"
    )

    suspend fun removeFrp(): Boolean = withContext(Dispatchers.IO) {
        val adb = RootShell.findAdbBinary()
        if (adb == null) {
            log("✗ لم يُعثر على ثنائي adb.")
            log("  ثبّت Termux ثم: pkg install android-tools")
            return@withContext false
        }
        log("✓ adb: $adb")

        log("… جارٍ قراءة قائمة الأجهزة…")
        var ready = false
        for (i in 1..6) {
            val r = RootShell.run("$adb devices -l")
            log("→ adb devices: " + r.output.replace("\n", " | "))
            if (r.output.lines().any { it.contains("device") && !it.contains("List of") }) {
                ready = true; break
            }
            Thread.sleep(1500)
        }
        if (!ready) {
            log("✗ لم يظهر جهاز ADB. تأكد من:")
            log("  1) تفعيل تصحيح USB على الهدف")
            log("  2) الضغط على «السماح» في نافذة المصادقة")
            return@withContext false
        }

        log("✓ الجهاز مصرح — تنفيذ أوامر FRP…")
        for (c in frpCmds) {
            log("→ $c")
            val r = RootShell.run("$adb shell $c", timeoutSec = 10)
            if (r.output.isNotBlank()) log("  ← " + r.output.replace("\n", " | "))
        }
        log("✓ تم. أعد تشغيل الهاتف الهدف للتحقق.")
        true
    }
}
