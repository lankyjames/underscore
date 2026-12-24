package com.lankyjames.underscore.diag

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import com.lankyjames.underscore.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * A small rolling diagnostic log in the app's own storage, for problems that happen hours before
 * anyone looks (logcat's buffer holds minutes). Key events only, each timestamped.
 *
 * Two files of up to [MAX_FILE_BYTES]: `files/diagnostics.log` and the previous
 * `files/diagnostics.1.log`; when the current one fills, it becomes the previous and the oldest
 * is dropped. Stays on the device. Never write tokens, server names, addresses, account names,
 * the weather town or Spotify track titles here.
 *
 * Safe from any thread; writes happen on one background thread. Lines logged before [init]
 * (there shouldn't be any) are dropped.
 */
object DiagLog {
    private const val TAG = "Underscore"
    const val FILE_NAME = "diagnostics.log"
    const val OLD_FILE_NAME = "diagnostics.1.log"
    const val EXPORT_NAME = "underscore-diagnostics.log"
    private const val MAX_FILE_BYTES = 1_000_000L

    private val executor = Executors.newSingleThreadExecutor { r -> Thread(r, "diag-log").apply { isDaemon = true } }
    private val stamp = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
    }

    @Volatile private var dir: File? = null
    private var written = 0L // only touched on the executor
    private var header = ""

    /** Call once from Application.onCreate: writes the header and the process-start line. */
    fun init(context: Context) {
        val files = context.applicationContext.filesDir
        dir = files
        val bootAgeS = SystemClock.elapsedRealtime() / 1000
        executor.execute {
            written = File(files, FILE_NAME).takeIf { it.exists() }?.length() ?: 0L
            header =
                "==== Underscore ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})" +
                    "${if (BuildConfig.DEBUG) " debug" else ""}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), " +
                    "${Build.MANUFACTURER} ${Build.MODEL} ===="
            append(header)
        }
        log("app", "process start (cold start; device up ${bootAgeS / 3600}h${bootAgeS / 60 % 60}m)")
    }

    /** One event line: `time [area] message`. [area] is a short lowercase word ("activity", "player"…). */
    fun log(area: String, message: String) {
        val line = "${stamp.get()!!.format(Date())} [$area] $message"
        if (BuildConfig.DEBUG) Log.d(TAG, "diag: $line")
        val files = dir ?: return
        executor.execute { append(line, files) }
    }

    /** The "something just went wrong" marker: easy to search for later. */
    fun mark(where: String) {
        log("MARK", ">>>>>>>> USER REPORTED A PROBLEM HERE (from $where) <<<<<<<<")
    }

    /** Copies both files, oldest first, to [target]; returns true on success. Blocks briefly. */
    fun exportTo(target: File): Boolean {
        val files = dir ?: return false
        return runCatching {
            executor.submit<Boolean> {
                target.parentFile?.mkdirs()
                target.outputStream().use { out ->
                    for (name in listOf(OLD_FILE_NAME, FILE_NAME)) {
                        val f = File(files, name)
                        if (f.exists()) f.inputStream().use { it.copyTo(out) }
                    }
                }
                true
            }.get()
        }.getOrDefault(false)
    }

    private fun append(line: String, files: File? = dir) {
        files ?: return
        runCatching {
            val current = File(files, FILE_NAME)
            val bytes = line.toByteArray()
            if (written + bytes.size > MAX_FILE_BYTES) {
                val old = File(files, OLD_FILE_NAME)
                old.delete()
                current.renameTo(old)
                written = 0
                if (line != header) append(header, files) // each file starts with the header
            }
            current.appendBytes(bytes + '\n'.code.toByte())
            written += bytes.size + 1
        }
    }
}
