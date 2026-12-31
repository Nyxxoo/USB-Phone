package com.volty.drive.shizuku

import android.os.Process
import com.volty.drive.IShellService
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Runs inside a Shizuku user-service process with the shell uid (2000).
 * Nothing here may touch the Android UI: there is no Activity in this process.
 */
class ShellService : IShellService.Stub() {

    override fun exec(cmd: String): String {
        val command = cmd.trim()
        if (command.isEmpty()) return ""
        val out = StringBuilder()
        val err = StringBuilder()
        var note: String? = null
        try {
            val process = Runtime.getRuntime().exec(arrayOf("sh", "-c", command))
            val outReader = Thread { readStream(process.inputStream, out) }
            val errReader = Thread { readStream(process.errorStream, err) }
            outReader.start()
            errReader.start()
            val finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                runCatching { process.destroy() }
                note = "[timeout after ${TIMEOUT_SECONDS}s]"
            }
            outReader.join(1000)
            errReader.join(1000)
        } catch (e: Throwable) {
            return "exec failed: ${e.javaClass.simpleName}: ${e.message}"
        }
        return join(out, err, note)
    }

    override fun uid(): Int = Process.myUid()

    private fun readStream(stream: InputStream, target: StringBuilder) {
        try {
            BufferedReader(InputStreamReader(stream)).use { reader ->
                var line = reader.readLine()
                while (line != null && target.length < MAX_OUTPUT_CHARS) {
                    target.append(line).append('\n')
                    line = reader.readLine()
                }
            }
        } catch (_: Throwable) {
            // A closed stream only means the process ended.
        }
    }

    private fun join(out: StringBuilder, err: StringBuilder, note: String?): String {
        val text = StringBuilder()
        text.append(out)
        if (err.isNotEmpty()) {
            if (text.isNotEmpty()) text.append('\n')
            text.append(err)
        }
        if (note != null) {
            if (text.isNotEmpty()) text.append('\n')
            text.append(note)
        }
        if (text.isEmpty()) text.append("(no output)")
        return text.toString()
    }

    private companion object {
        const val TIMEOUT_SECONDS = 10L
        const val MAX_OUTPUT_CHARS = 12000
    }
}
