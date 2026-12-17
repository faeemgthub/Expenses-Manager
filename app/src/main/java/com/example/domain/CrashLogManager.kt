package com.example.domain

import android.content.Context
import android.os.Build
import com.example.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CrashLogEntry(
    val id: String,
    val timestampMs: Long,
    val timestampLabel: String,
    val versionName: String,
    val versionCode: Int,
    val androidApi: Int,
    val threadName: String,
    val exceptionType: String,
    val message: String,
    val stackTrace: String
)

/**
 * Privacy-preserving local crash & diagnostic logger.
 * - Never sends data off-device automatically.
 * - Redacts PINs, passphrases, keys, tokens, emails, PAN/Aadhaar/card/account numbers before writing.
 * - Caps stored history at 10 recent entries.
 */
object CrashLogManager {
    private const val DIR_NAME = "crash_logs"
    private const val FILE_NAME = "latest_crashes.json"
    private const val MAX_ENTRIES = 10
    private const val MAX_STACK_LINES = 25

    @Volatile
    private var installed = false

    fun install(context: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            val appCtx = context.applicationContext
            val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    recordThrowable(appCtx, thread.name, throwable)
                }
                previousHandler?.uncaughtException(thread, throwable)
            }
            installed = true
        }
    }

    fun recordThrowable(
        context: Context,
        threadName: String,
        throwable: Throwable
    ) {
        val appCtx = context.applicationContext
        val now = System.currentTimeMillis()
        val timeFmt = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.US).format(Date(now))
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val compactStack = sw.toString()
            .lineSequence()
            .take(MAX_STACK_LINES)
            .joinToString("\n")

        val entry = CrashLogEntry(
            id = "${now}_${throwable.javaClass.simpleName}",
            timestampMs = now,
            timestampLabel = timeFmt,
            versionName = BuildConfig.VERSION_NAME,
            versionCode = BuildConfig.VERSION_CODE,
            androidApi = Build.VERSION.SDK_INT,
            threadName = sanitizeText(threadName).ifBlank { "unknown" },
            exceptionType = throwable.javaClass.name,
            message = sanitizeText(throwable.message.orEmpty()).ifBlank { "(no detail)" },
            stackTrace = sanitizeText(compactStack)
        )

        val existing = readEntries(appCtx)
        val merged = (listOf(entry) + existing).take(MAX_ENTRIES)
        writeEntries(appCtx, merged)
    }

    fun readEntries(context: Context): List<CrashLogEntry> {
        val file = logFile(context.applicationContext)
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                CrashLogEntry(
                    id = obj.optString("id", "entry_$i"),
                    timestampMs = obj.optLong("timestampMs", 0L),
                    timestampLabel = obj.optString("timestampLabel", ""),
                    versionName = obj.optString("versionName", ""),
                    versionCode = obj.optInt("versionCode", 0),
                    androidApi = obj.optInt("androidApi", 0),
                    threadName = obj.optString("threadName", ""),
                    exceptionType = obj.optString("exceptionType", ""),
                    message = obj.optString("message", ""),
                    stackTrace = obj.optString("stackTrace", "")
                )
            }
        }.getOrDefault(emptyList())
    }

    fun clearLogs(context: Context) {
        runCatching {
            val file = logFile(context.applicationContext)
            if (file.exists()) file.delete()
        }
    }

    fun formatForCopy(context: Context): String {
        val entries = readEntries(context)
        if (entries.isEmpty()) {
            return "Expense Manager Diagnostics\nVersion: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\nNo recorded crashes."
        }
        return buildString {
            appendLine("Expense Manager Crash Diagnostics (${entries.size} entries, sanitized offline)")
            appendLine("====================================================")
            entries.forEachIndexed { idx, e ->
                appendLine("#${idx + 1} [${e.timestampLabel}] v${e.versionName} (${e.versionCode}) API ${e.androidApi} thread=${e.threadName}")
                appendLine("${e.exceptionType}: ${e.message}")
                appendLine(e.stackTrace)
                appendLine("----------------------------------------------------")
            }
        }
    }

    /**
     * Strips sensitive financial, identity, PIN, and credential patterns from arbitrary log strings.
     */
    fun sanitizeText(raw: String): String {
        if (raw.isEmpty()) return ""
        var out = raw
        // Key/value secrets (pin, password, passphrase, token, secret, cvv, otp)
        out = out.replace(
            Regex("""(?i)\b(pin|password|passphrase|token|secret|key|cvv|otp|bearer|auth)\b\s*[:=]\s*[^\s,;\]\)]+"""),
            "$1=[REDACTED]"
        )
        // Bearer / JWT tokens
        out = out.replace(Regex("""eyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{4,}"""), "[TOKEN_REDACTED]")
        // Email addresses
        out = out.replace(Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}"""), "[EMAIL_REDACTED]")
        // Indian PAN (ABCDE1234F)
        out = out.replace(Regex("""\b[A-Z]{5}[0-9]{4}[A-Z]\b"""), "[PAN_REDACTED]")
        // Long numeric identifiers >= 9 digits (card numbers, bank accounts, Aadhaar, phone numbers)
        out = out.replace(Regex("""\b\d{4}[\s-]?\d{4}[\s-]?\d{4}(?:[\s-]?\d{4})?\b"""), "[NUM_REDACTED]")
        out = out.replace(Regex("""\b\d{9,18}\b"""), "[NUM_REDACTED]")
        // Content/file URI query parameters
        out = out.replace(Regex("""\?[^\s]+"""), "?[QUERY_REDACTED]")
        return out
    }

    private fun writeEntries(context: Context, entries: List<CrashLogEntry>) {
        val dir = File(context.filesDir, DIR_NAME).apply { mkdirs() }
        val file = File(dir, FILE_NAME)
        val arr = JSONArray()
        entries.forEach { e ->
            val obj = JSONObject()
            obj.put("id", e.id)
            obj.put("timestampMs", e.timestampMs)
            obj.put("timestampLabel", e.timestampLabel)
            obj.put("versionName", e.versionName)
            obj.put("versionCode", e.versionCode)
            obj.put("androidApi", e.androidApi)
            obj.put("threadName", e.threadName)
            obj.put("exceptionType", e.exceptionType)
            obj.put("message", e.message)
            obj.put("stackTrace", e.stackTrace)
            arr.put(obj)
        }
        file.writeText(arr.toString(), Charsets.UTF_8)
    }

    private fun logFile(context: Context): File = File(File(context.filesDir, DIR_NAME), FILE_NAME)
}
