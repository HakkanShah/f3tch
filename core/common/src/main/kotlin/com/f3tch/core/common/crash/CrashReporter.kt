package com.f3tch.core.common.crash

import android.content.Context
import android.os.Build
import com.f3tch.core.common.log.F3tchLog
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Captures uncaught exceptions to a local file so a crash can be diagnosed
 * without adb.
 *
 * ### Why this exists
 *
 * f3tch has no crash reporting service and is not going to get one — the
 * privacy position is that nothing leaves the device. But "the app keeps
 * closing" is unactionable feedback, and asking a user to install platform
 * tools and capture a logcat is not reasonable.
 *
 * So the handler writes the stack trace to app-private storage and the
 * settings screen offers it on the next launch with a copy button. The user
 * decides whether to share it. That keeps the diagnosis local, which is both
 * the privacy-preserving option and the one that actually works for someone
 * holding a phone.
 *
 * ### What it does not do
 *
 * It does not swallow the crash. The previous handler is always invoked, so
 * the process still dies and Android still records it. Suppressing a crash
 * leaves the app in an unknown state, which is worse than restarting.
 *
 * The trace is a stack trace, not a memory dump: no indexed content, no query
 * text, no tokens.
 */
object CrashReporter {

    private const val FILE_NAME = "last-crash.txt"
    private const val MAX_BYTES = 64 * 1024

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching { write(appContext, thread, throwable) }
            // Always hand back to the platform: the process must still die.
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun write(context: Context, thread: Thread, throwable: Throwable) {
        val stack = StringWriter().also { sw ->
            PrintWriter(sw).use(throwable::printStackTrace)
        }.toString()

        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
        val report = buildString {
            appendLine("f3tch crash report")
            appendLine("time:    $timestamp")
            appendLine("thread:  ${thread.name}")
            appendLine("device:  ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine()
            append(stack)
        }.take(MAX_BYTES)

        File(context.filesDir, FILE_NAME).writeText(report)
    }

    /** The last captured crash, or null. */
    fun lastCrash(context: Context): String? {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists()) return null
        return runCatching { file.readText() }
            .onFailure { F3tchLog.w("CrashReporter", "could not read crash file", it) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

    fun clear(context: Context) {
        runCatching { File(context.applicationContext.filesDir, FILE_NAME).delete() }
    }
}
