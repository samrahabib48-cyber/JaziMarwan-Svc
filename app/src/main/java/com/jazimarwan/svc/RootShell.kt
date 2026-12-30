package com.jazimarwan.svc

import java.io.BufferedReader
import java.io.InputStreamReader

object RootShell {
    data class Result(val exit: Int, val output: String)

    fun isRooted(): Boolean = run("id").output.contains("uid=0")

    fun run(command: String, timeoutSec: Int = 8): Result {
        return try {
            val p = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true).start()
            val reader = BufferedReader(InputStreamReader(p.inputStream))
            val sb = StringBuilder()
            var line: String?
            val t = Thread {
                try {
                    while (reader.readLine().also { line = it } != null)
                        sb.append(line).append('\n')
                } catch (_: Exception) {}
            }
            t.start()
            val ok = p.waitFor(timeoutSec.toLong(), java.util.concurrent.TimeUnit.SECONDS)
            if (!ok) p.destroyForcibly()
            t.join(500)
            Result(if (ok) p.exitValue() else -1, sb.toString().trim())
        } catch (e: Exception) {
            Result(-1, "ERR: " + e.message)
        }
    }

    fun listCdcBindings(): List<String> {
        val out = run("ls /sys/bus/usb/drivers/cdc_acm/ 2>/dev/null").output
        return out.lines().map { it.trim() }
            .filter { it.matches(Regex("\\d+-\\d+:[\\d.]+")) }
    }

    fun unbindCdc(binding: String): Boolean {
        val r = run("echo '$binding' > /sys/bus/usb/drivers/cdc_acm/unbind 2>&1")
        return r.output.isBlank() || !r.output.contains("Invalid")
    }

    fun bindCdc(binding: String) {
        run("echo '$binding' > /sys/bus/usb/drivers/cdc_acm/bind 2>&1")
    }

    fun findAdbBinary(): String? {
        val list = listOf(
            "/data/data/com.termux/files/usr/bin/adb",
            "/system/bin/adb",
            "/system/xbin/adb",
            "/su/bin/adb"
        )
        for (c in list) {
            val r = run("[ -x '$c' ] && echo OK || echo NO").output
            if (r.contains("OK")) return c
        }
        return null
    }
}
