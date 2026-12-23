package org.jellyfin.mobile.nflix

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.nflix.data.NflixApi
import timber.log.Timber
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Keeps the last crash so a failure that the developer cannot reproduce still leaves a trace.
 *
 * - Java/Kotlin crashes: the uncaught-exception handler writes one small file synchronously, then
 *   hands control back to the platform.
 * - Native crashes (libVLC, decoders) and ANRs never reach that handler. From Android 11 the system
 *   keeps the reason of the previous process exits ([ApplicationExitInfo]); the newest one not yet
 *   reported is read on the next start.
 *
 * On the next start the trace is sent to Jellyfin (`POST /ClientLog/Document`), which stores it in
 * the server log folder (`upload_Nflix_*.log`), and the file is deleted. Credentials are removed
 * by [CrashScrubber] before anything leaves the device.
 */
object CrashLog {
    private const val PREFS = "nflix_crash_log"
    private const val KEY_LAST_EXIT = "last_reported_exit"
    private const val MAX_TRACE_CHARS = 60_000
    private const val FIRST_RUN_LOOKBACK_MS = 3L * 24 * 60 * 60 * 1000

    private var file: File? = null
    private var pending: String? = null

    /** Installs the handler and reads the trace left by a previous crash. Call from `Application`. */
    fun install(context: Context) {
        val target = File(context.filesDir, "nflix-crash.txt")
        file = target
        val javaTrace = runCatching {
            target.takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() }
        }.getOrNull()
        val exitTrace = runCatching { previousAbnormalExit(context) }
            .onFailure { Timber.w(it, "Exit reasons unavailable") }
            .getOrNull()
        pending = listOfNotNull(javaTrace, exitTrace).joinToString("\n\n").takeIf { it.isNotBlank() }

        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val buffer = StringWriter()
                error.printStackTrace(PrintWriter(buffer))
                target.writeText("thread=${thread.name}\n\n$buffer")
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /**
     * Newest native crash or ANR of this app that was not reported yet, as text, or null.
     * Java crashes are skipped: the handler above already recorded them with a readable trace.
     */
    private fun previousAbnormalExit(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val am = context.getSystemService(ActivityManager::class.java) ?: return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastReported = prefs.getLong(KEY_LAST_EXIT, 0L)
        val exits = am.getHistoricalProcessExitReasons(context.packageName, 0, 10)
        val newest = exits.maxOfOrNull { it.timestamp } ?: return null
        // First run with this reporter: the crashes of the last days are still worth a report
        // (the system keeps them), older history is not.
        val since = if (lastReported == 0L) System.currentTimeMillis() - FIRST_RUN_LOOKBACK_MS else lastReported
        val exit = exits
            .filter { it.timestamp > since }
            .filter { it.reason == ApplicationExitInfo.REASON_CRASH_NATIVE || it.reason == ApplicationExitInfo.REASON_ANR }
            .maxByOrNull { it.timestamp }
        prefs.edit().putLong(KEY_LAST_EXIT, newest).apply()
        exit ?: return null

        val kind = if (exit.reason == ApplicationExitInfo.REASON_ANR) "ANR" else "NATIVE CRASH"
        val trace = runCatching {
            exit.traceInputStream?.use { input ->
                val bytes = input.readBytes()
                // ANR traces are text; native crashes are a tombstone protobuf: keep its readable
                // strings (signal, abort message, backtrace frames with library and function names).
                if (exit.reason == ApplicationExitInfo.REASON_ANR) String(bytes) else CrashText.printableStrings(bytes)
            }
        }.getOrNull().orEmpty()
        return buildString {
            append("kind=").append(kind).append('\n')
            append("time=").append(java.time.Instant.ofEpochMilli(exit.timestamp)).append('\n')
            append("description=").append(exit.description.orEmpty()).append('\n')
            append("status=").append(exit.status).append(" importance=").append(exit.importance).append('\n')
            append("device=").append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(" android=").append(Build.VERSION.RELEASE).append('\n')
            append('\n').append(trace.take(MAX_TRACE_CHARS))
        }
    }

    /** Sends the stored trace once, then forgets it. Safe to call on every start; no-op when empty. */
    suspend fun upload(api: NflixApi) {
        val text = pending ?: return
        // Called from a Compose LaunchedEffect (main thread): the blocking call must leave it, or
        // Android throws NetworkOnMainThreadException and no report ever reaches the server.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { send(api, text) }
    }

    private fun send(api: NflixApi, text: String) {
        runCatching {
            val report = CrashScrubber.scrub("app=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n$text")
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("clientName", "Nflix")
                .addFormDataPart("deviceId", api.deviceId)
                .addFormDataPart("version", BuildConfig.VERSION_NAME)
                .addFormDataPart("name", "nflix-crash.txt")
                .addFormDataPart("file", "nflix-crash.txt", report.toRequestBody("text/plain".toMediaType()))
                .build()

            val request = Request.Builder()
                .url(api.baseUrl.trimEnd('/') + "/ClientLog/Document")
                .header("Authorization", api.authorization())
                .post(body)
                .build()

            val response = api.client.newCall(request).execute()
            response.use { if (!it.isSuccessful) error("HTTP ${it.code}") }
            pending = null
            file?.delete()
        }.onFailure {
            Timber.w(it, "Crash log upload failed")
        }
    }
}

/** Pure text helpers for crash reports, tested on the JVM. */
object CrashText {
    private const val MIN_RUN = 4

    /** Like `strings`: the printable ASCII runs of at least [MIN_RUN] characters, one per line. */
    fun printableStrings(bytes: ByteArray, minRun: Int = MIN_RUN): String {
        val out = StringBuilder()
        val run = StringBuilder()
        fun flush() {
            if (run.length >= minRun) out.append(run).append('\n')
            run.setLength(0)
        }
        for (b in bytes) {
            val c = b.toInt() and 0xFF
            if (c in 0x20..0x7E || c == 0x09) run.append(c.toChar()) else flush()
        }
        flush()
        return out.toString()
    }
}
