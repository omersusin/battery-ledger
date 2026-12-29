package com.pildefteri.app.core

import android.util.Log
import com.pildefteri.app.ShizukuExec
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

enum class AccessMode(val label: String) {
    DIRECT("direct"),
    SHIZUKU("Shizuku"),
    ROOT("root"),
    NONE("none"),
}

data class ExecOutcome(
    val exitCode: Int,
    val stderr: String,
)

object ProcessSupport {
    private const val TAG = "PilDefteriAccess"
    private const val TIMEOUT_SECONDS = 75L

    fun run(process: Process, outFile: File, timeoutSeconds: Long = TIMEOUT_SECONDS): ExecOutcome {
        val stderr = AtomicReference("")
        val finished = AtomicBoolean(false)
        val stderrThread = Thread({
            try {
                stderr.set(process.errorStream.bufferedReader().use { it.readText() }.take(64_000))
            } catch (_: Throwable) {
                stderr.set("")
            }
        }, "pd-stderr").apply {
            isDaemon = true
            start()
        }
        val watchdog = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "pd-timeout").apply { isDaemon = true }
        }
        watchdog.schedule({
            if (!finished.get()) {
                try {
                    process.destroy()
                } catch (_: Throwable) {
                }
            }
        }, timeoutSeconds, TimeUnit.SECONDS)
        try {
            outFile.parentFile?.mkdirs()
            process.inputStream.use { input ->
                outFile.outputStream().buffered().use { output ->
                    input.copyTo(output, 64 * 1024)
                }
            }
            finished.set(true)
            val exit = try {
                process.waitFor()
            } catch (t: Throwable) {
                Log.w(TAG, "waitFor failed", t)
                process.destroy()
                -2
            }
            stderrThread.join(2_000)
            return ExecOutcome(exit, stderr.get())
        } catch (t: Throwable) {
            Log.w(TAG, "process failed: ${t.javaClass.simpleName}", t)
            try {
                process.destroy()
            } catch (_: Throwable) {
            }
            return ExecOutcome(-3, stderr.get())
        } finally {
            finished.set(true)
            watchdog.shutdownNow()
        }
    }

    fun startDirect(script: String): Process =
        ProcessBuilder("/system/bin/sh", "-c", script)
            .redirectErrorStream(false)
            .start()

    fun startRoot(script: String): Process {
        val su = "/system/bin/su"
        return ProcessBuilder(
            "/system/bin/sh",
            "-c",
            "exec $su -c \"\$1\"",
            "pd-su",
            script,
        )
            .redirectErrorStream(false)
            .start()
    }

    fun startShizuku(script: String): Process = ShizukuExec.start(script)
}
