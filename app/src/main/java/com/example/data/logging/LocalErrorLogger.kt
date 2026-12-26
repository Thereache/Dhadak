package com.example.data.logging

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Small, size-capped local error logger stored strictly inside app-private files.
 * Entries are never uploaded automatically and are shared only when the user taps Share.
 * Any coordinate-like values are redacted before writing to disk.
 */
object LocalErrorLogger {
    const val MAX_LOG_BYTES: Long = 64L * 1024L
    private const val LOG_DIR_NAME = "logs"
    private const val LOG_FILE_NAME = "dhadak_errors.log"
    private const val SHARE_DIR_NAME = "shares"
    private const val SHARE_FILE_NAME = "dhadak_error_log.txt"
    private const val MAX_MESSAGE_CHARS = 500
    private const val MAX_TRACE_CHARS = 1400

    private val lock = Any()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var uncaughtHandlerInstalled = false

    private val keyedCoordRegex = Regex(
        pattern = """(?i)["']?\b(lat|latitude|lon|lng|longitude|la|lo|coord|coords|coordinates|north|south|east|west)\b["']?\s*([=:])\s*(-?\d+(?:\.\d+)?)"""
    )

    private val coordPairRegex = Regex(
        pattern = """(?<!\w)-?\d{1,3}\.\d+(?:\s*,\s*|\s+)-?\d{1,3}\.\d+(?!\w)"""
    )

    private val tilePathRegex = Regex(
        pattern = """/\d{1,2}/\d{1,7}/\d{1,7}(?=[.?/#\s]|$)"""
    )

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (!uncaughtHandlerInstalled) {
            synchronized(lock) {
                if (!uncaughtHandlerInstalled) {
                    val previous = Thread.getDefaultUncaughtExceptionHandler()
                    Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                        runCatching {
                            error(
                                tag = "Uncaught",
                                message = "Unhandled exception on thread=${thread.name}",
                                throwable = throwable
                            )
                        }
                        previous?.uncaughtException(thread, throwable)
                    }
                    uncaughtHandlerInstalled = true
                }
            }
        }
    }

    fun warn(tag: String, message: String, throwable: Throwable? = null) {
        val ctx = appContext ?: return
        appendToFile(getLogFile(ctx), "W", tag, message, throwable)
    }

    fun error(tag: String, message: String, throwable: Throwable? = null) {
        val ctx = appContext ?: return
        appendToFile(getLogFile(ctx), "E", tag, message, throwable)
    }

    fun getLogFile(context: Context): File {
        val dir = File(context.applicationContext.filesDir, LOG_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, LOG_FILE_NAME)
    }

    fun getLogSizeBytes(context: Context): Long = runCatching {
        val file = getLogFile(context)
        if (file.exists()) file.length() else 0L
    }.getOrDefault(0L)

    fun readLog(context: Context): String = synchronized(lock) {
        runCatching {
            val file = getLogFile(context)
            if (file.exists()) file.readText(Charsets.UTF_8) else ""
        }.getOrDefault("")
    }

    fun clear(context: Context) = synchronized(lock) {
        runCatching {
            val file = getLogFile(context)
            if (file.exists()) file.delete()
        }
        runCatching {
            val shareCopy = File(File(context.applicationContext.cacheDir, SHARE_DIR_NAME), SHARE_FILE_NAME)
            if (shareCopy.exists()) shareCopy.delete()
        }
    }

    /**
     * Copies the local log into cacheDir/shares/ and builds an ACTION_SEND chooser intent
     * using the existing FileProvider authority. Returns null if there are no log entries.
     */
    fun createShareIntent(context: Context): Intent? {
        val content = readLog(context)
        if (content.isBlank()) return null

        val shareDir = File(context.cacheDir, SHARE_DIR_NAME)
        if (!shareDir.exists()) shareDir.mkdirs()
        val outFile = File(shareDir, SHARE_FILE_NAME)
        val header = buildString {
            appendLine("Dhadak v${BuildConfig.VERSION_NAME} local error log (coordinates redacted)")
            appendLine("---")
            append(content)
        }
        outFile.writeText(header, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Dhadak error log")
            clipData = ClipData.newUri(context.contentResolver, "Dhadak error log", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, "Share error log").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    internal fun sanitize(input: String): String {
        val withoutKeyed = keyedCoordRegex.replace(input) { match ->
            "${match.groupValues[1]}${match.groupValues[2]}<redacted>"
        }
        val withoutPairs = coordPairRegex.replace(withoutKeyed, "[coords-redacted]")
        return tilePathRegex.replace(withoutPairs, "/<tile>")
    }

    internal fun appendToFile(
        file: File,
        level: String,
        tag: String,
        message: String,
        throwable: Throwable? = null,
        maxBytes: Long = MAX_LOG_BYTES
    ) = synchronized(lock) {
        runCatching {
            file.parentFile?.let { if (!it.exists()) it.mkdirs() }
            val timestamp = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }.format(Date())

            val safeTag = tag.take(32).replace('\n', ' ')
            val safeMessage = sanitize(message).replace('\r', ' ').take(MAX_MESSAGE_CHARS)
            val entry = buildString {
                append("$timestamp $level/$safeTag: $safeMessage\n")
                if (throwable != null) {
                    val traceText = sanitize(throwable.stackTraceToString()).take(MAX_TRACE_CHARS)
                    append(traceText)
                    if (!traceText.endsWith('\n')) append('\n')
                }
            }
            val entryBytes = entry.toByteArray(Charsets.UTF_8)
            val cap = maxBytes.coerceAtLeast(512L)

            val existing = if (file.exists()) file.readBytes() else ByteArray(0)
            if (existing.size + entryBytes.size <= cap) {
                file.appendBytes(entryBytes)
            } else {
                val combined = if (entryBytes.size >= cap) {
                    entryBytes.copyOfRange(entryBytes.size - cap.toInt(), entryBytes.size)
                } else {
                    val merged = ByteArray(existing.size + entryBytes.size)
                    System.arraycopy(existing, 0, merged, 0, existing.size)
                    System.arraycopy(entryBytes, 0, merged, existing.size, entryBytes.size)
                    val targetKeep = (cap * 3 / 4).toInt().coerceAtLeast(entryBytes.size)
                    val dropCount = (merged.size - targetKeep).coerceAtLeast(0)
                    val newlineIdx = (dropCount until merged.size).firstOrNull { merged[it] == '\n'.code.toByte() }
                    val start = if (newlineIdx != null && newlineIdx + 1 < merged.size) newlineIdx + 1 else dropCount
                    merged.copyOfRange(start, merged.size)
                }
                file.writeBytes(combined)
            }
        }
    }
}
