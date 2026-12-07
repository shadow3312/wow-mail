package work.flamme.wouahmail

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Keeps the last crash, plus a short journal of what the app was doing, on the
 * phone, so that the next launch can offer to share it. Nothing leaves the
 * phone unless the user shares the report.
 */
object CrashLog {
    private const val JOURNAL_LINES = 80
    private lateinit var dir: File
    private val journal = ArrayDeque<String>()
    private val clock = SimpleDateFormat("HH:mm:ss.SSS", Locale.FRANCE)

    private fun crashFile() = File(dir, "last-crash.txt")

    fun install(context: Context) {
        dir = context.applicationContext.filesDir
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, "Plantage (thread ${thread.name})", error) }
            previous?.uncaughtException(thread, error)
        }
    }

    /** One line of what the app is doing (kept in memory, joined to a report). */
    fun note(line: String) {
        Log.i("Wouah", line)
        synchronized(journal) {
            journal.addLast("${clock.format(Date())} $line")
            while (journal.size > JOURNAL_LINES) journal.removeFirst()
        }
    }

    /** An error that did not crash the app but stopped something (a sync…). */
    fun recordNonFatal(context: Context, what: String, error: Throwable) {
        Log.w("Wouah", what, error)
        note("ERREUR $what : $error")
        runCatching { write(context.applicationContext, what, error) }
    }

    private fun write(app: Context, title: String, error: Throwable) {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val version = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull()
        val lines = synchronized(journal) { journal.joinToString("\n") }
        crashFile().writeText(
            "Wouah Mail $version · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                "${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.FRANCE).format(Date())} · $title\n\n" +
                trace.take(16_000) + "\n\n--- Journal ---\n" + lines,
        )
    }

    /** The saved report, if any (kept until [clear]). */
    fun peek(): String? = crashFile().takeIf { it.exists() }?.let { runCatching { it.readText() }.getOrNull() }

    fun clear() { crashFile().delete() }

    /** The recent notes (sync, real time, notifications), oldest first. */
    fun journal(): String = synchronized(journal) { journal.joinToString("\n") }
}
