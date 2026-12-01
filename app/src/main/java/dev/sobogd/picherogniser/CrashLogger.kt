package dev.sobogd.picherogniser

import android.content.Context
import android.os.Looper
import android.os.Process
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashLogger {
    private const val LOG_FILE_NAME = "crash_log.txt"
    private const val MAX_BYTES = 512 * 1024

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        installed = true
        val logFile = logFile(context)
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                write(logFile, thread, throwable)
            } catch (_: Exception) {}
            if (prev != null) {
                try {
                    prev.uncaughtException(thread, throwable)
                } catch (_: Exception) {}
            } else {
                throwable.printStackTrace()
                if (Looper.getMainLooper().thread == thread) {
                    Process.killProcess(Process.myPid())
                }
            }
        }
    }

    fun logFile(context: Context): File {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        return File(dir, LOG_FILE_NAME)
    }

    private fun write(file: File, thread: Thread, throwable: Throwable) {
        file.parentFile?.mkdirs()
        if (file.exists() && file.length() > MAX_BYTES) {
            file.writeText(
                "--- лог очищен: файл превысил ${MAX_BYTES / 1024} КБ ---\n"
            )
        }
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val entry = StringBuilder()
            .append("=== ").append(ts).append(" ===\n")
            .append("Поток: ").append(thread.name).append("\n")
            .append(throwable.javaClass.name).append(": ").append(throwable.message).append("\n")
            .append(sw.toString())
            .append("\n")
        file.appendText(entry.toString())
    }
}
