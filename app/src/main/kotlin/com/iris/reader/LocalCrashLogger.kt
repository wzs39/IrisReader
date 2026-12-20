package com.iris.reader

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LocalCrashLogger {
    private const val DIR_NAME = "crash_logs"
    private const val MAX_LOG_FILES = 10

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            val appContext = context.applicationContext
            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching { writeCrashReport(appContext, thread, throwable) }
                previous?.uncaughtException(thread, throwable)
            }
            installed = true
        }
    }

    fun crashLogCount(context: Context): Int {
        val dir = File(context.filesDir, DIR_NAME)
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }?.size ?: 0
    }

    private fun writeCrashReport(context: Context, thread: Thread, throwable: Throwable) {
        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val file = File(dir, "crash_$stamp.log")

        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val sanitizedTrace = sanitize(sw.toString())

        val content = buildString {
            appendLine("IrisReader Crash Report")
            appendLine("version=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("sdk=${Build.VERSION.SDK_INT} model=${Build.MODEL}")
            appendLine("thread=${thread.name}")
            appendLine("timestamp=$stamp")
            appendLine("---")
            appendLine(sanitizedTrace)
        }
        file.writeText(content, Charsets.UTF_8)

        val logs = dir.listFiles { f -> f.isFile && f.name.endsWith(".log") }
            ?.sortedByDescending { it.lastModified() }
            ?: return
        logs.drop(MAX_LOG_FILES).forEach { runCatching { it.delete() } }
    }

    private fun sanitize(raw: String): String = raw
        .replace(Regex("content://[^\\s\"']+"), "content://[REDACTED]")
        .replace(Regex("file://[^\\s\"']+"), "file://[REDACTED]")
        .replace(Regex("/storage/[^\\s\"']+"), "/storage/[REDACTED]")
}
