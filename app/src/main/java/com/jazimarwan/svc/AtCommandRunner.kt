package com.jazimarwan.svc

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AtCommandRunner(
    private val cdc: UsbCdcAcm,
    private val log: (String) -> Unit
) {
    suspend fun send(cmd: String, expectResponse: Boolean = true): String =
        withContext(Dispatchers.IO) {
            log("→ $cmd")
            val sent = cdc.write((cmd + "\r\n").toByteArray(Charsets.US_ASCII))
            if (sent < 0) { log("✗ فشل الإرسال"); return@withContext "" }
            if (!expectResponse) return@withContext ""

            Thread.sleep(200)
            val sb = StringBuilder()
            val deadline = System.currentTimeMillis() + 1600
            while (System.currentTimeMillis() < deadline) {
                val chunk = cdc.read(512, 400) ?: break
                if (chunk.isEmpty()) continue
                sb.append(String(chunk, Charsets.US_ASCII))
                if (sb.contains("OK") || sb.contains("ERROR")) break
            }
            val resp = sb.toString().trim()
            if (resp.isNotEmpty()) log("← $resp")
            resp
        }

    suspend fun activateAdb(): Boolean {
        log("== تفعيل ADB عبر المودم ==")
        val probe = send("AT")
        if (!probe.contains("OK")) {
            log("✗ المودم لا يستجيب — تأكد من *#0*#")
            return false
        }
        send("AT+DUMPCTRL=1,0")
        Thread.sleep(300)
        send("AT+DEBUGLVC=0,5", expectResponse = false)
        log("✓ أُرسلت الأوامر — اضغط «السماح» على الهاتف الهدف")
        return true
    }
}
