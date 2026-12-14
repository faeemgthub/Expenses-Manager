package com.example.domain

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val commitSha: String,
    val releaseNotes: String,
    val publishedAt: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val hasUpdate: Boolean,
    val signingSha256: String = "",
    val apkSha256: String = ""
)

data class ApkInspection(
    val packageName: String,
    val packageMatches: Boolean,
    val installedVersionCode: Long,
    val apkVersionCode: Long,
    val isDowngrade: Boolean,
    val installedSha256: String,
    val apkSha256: String,
    val signatureMatches: Boolean
)

sealed class UpdateCheckResult {
    data class Success(val info: AppUpdateInfo) : UpdateCheckResult()
    data class Error(val message: String) : UpdateCheckResult()
}

object AppUpdateManager {
    const val CHANNEL_ID = "app_updates"
    const val EXTRA_OPEN_UPDATE = "com.example.EXTRA_OPEN_UPDATE"
    private const val NOTIFICATION_ID = 7042
    private val REPO_SLUG_REGEX = Regex("""^[A-Za-z0-9_.-]{1,100}/[A-Za-z0-9_.-]{1,100}$""")
    private val ALLOWED_HOSTS = setOf(
        "github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    /** Accepts either "owner/repo" or "https://github.com/owner/repo" and returns validated "owner/repo" or null. */
    fun normalizeRepoSlug(raw: String): String? {
        val cleaned = raw.trim()
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removePrefix("github.com/")
            .removeSuffix(".git")
            .trim('/')
        val parts = cleaned.split("/")
        if (parts.size < 2) return null
        val slug = "${parts[0]}/${parts[1]}"
        return if (REPO_SLUG_REGEX.matches(slug)) slug else null
    }

    /**
     * Resolves the trusted repository owner for app updates.
     * Uses BuildConfig.GITHUB_REPO owner when configured, otherwise pins to the already-configured repo owner.
     */
    fun allowedRepoOwner(currentConfiguredRepo: String, defaultRepo: String = BuildConfig.GITHUB_REPO): String {
        val defSlug = normalizeRepoSlug(defaultRepo)
        if (defSlug != null) return defSlug.substringBefore('/')
        val curSlug = normalizeRepoSlug(currentConfiguredRepo)
        return curSlug?.substringBefore('/').orEmpty()
    }

    /**
     * Validates that a configured repository slug belongs to the allowed owner (when pinned),
     * preventing accidental or malicious redirection to arbitrary third-party repositories.
     */
    fun validateAllowedRepo(raw: String, allowedOwner: String): Result<String> {
        val slug = normalizeRepoSlug(raw)
            ?: return Result.failure(IllegalArgumentException("Enter a valid GitHub repo like username/expense-manager."))
        if (allowedOwner.isNotBlank()) {
            val owner = slug.substringBefore('/')
            if (!owner.equals(allowedOwner, ignoreCase = true)) {
                return Result.failure(
                    SecurityException("Only repositories owned by '$allowedOwner' are allowed for in-app updates.")
                )
            }
        }
        return Result.success(slug)
    }

    /** Extracts a 64-character hex SHA-256 digest from release notes or .sha256 text files. */
    fun extractSha256FromText(text: String): String {
        if (text.isBlank()) return ""
        val match = Regex("""\b([0-9A-Fa-f]{64})\b""").find(text)
        return match?.groupValues?.get(1)?.uppercase().orEmpty()
    }

    /** Computes the SHA-256 hex digest of a downloaded APK file. */
    fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val r = input.read(buf)
                if (r <= 0) break
                md.update(buf, 0, r)
            }
        }
        return md.digest().joinToString("") { "%02X".format(it) }
    }

    /** Verifies a downloaded file against an expected 64-hex SHA-256 checksum (constant-time comparison). */
    fun verifyFileSha256(file: File, expectedSha256: String): Boolean {
        val expected = expectedSha256.trim().replace(":", "").uppercase()
        if (expected.length != 64 || !expected.all { it in '0'..'9' || it in 'A'..'F' }) return false
        val actual = try { computeFileSha256(file) } catch (_: Exception) { return false }
        return MessageDigest.isEqual(actual.toByteArray(), expected.toByteArray())
    }

    fun isSafeGitHubUrl(url: String): Boolean {
        val uri = try { Uri.parse(url) } catch (_: Exception) { return false }
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) &&
            (host in ALLOWED_HOSTS || host.endsWith(".githubusercontent.com"))
    }

    fun shortFingerprint(sha256: String): String {
        val clean = sha256.trim().uppercase()
        if (clean.isEmpty()) return "Unknown"
        return clean.take(17)
    }

    /** Reads the SHA-256 signing certificate fingerprint of the currently installed app. */
    fun getInstalledSignatureSha256(context: Context): String {
        return try {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
            }
            extractSha256(pkgInfo)
        } catch (_: Exception) {
            ""
        }
    }

    fun getInstalledVersionCode(context: Context): Long {
        return try {
            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
        } catch (_: Exception) {
            BuildConfig.VERSION_CODE.toLong()
        }
    }

    private fun extractSha256(pkgInfo: PackageInfo?): String {
        if (pkgInfo == null) return ""
        val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = pkgInfo.signingInfo
            val signers = if (si?.hasMultipleSigners() == true) si.apkContentsSigners else si?.signingCertificateHistory
            signers?.firstOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.signatures?.firstOrNull()?.toByteArray()
        }
        if (certBytes == null || certBytes.isEmpty()) return ""
        val digest = MessageDigest.getInstance("SHA-256").digest(certBytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    /** Inspects a downloaded APK before installation to detect signature mismatches or version downgrades upfront. */
    fun inspectDownloadedApk(context: Context, apkFile: File): ApkInspection? {
        return try {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                @Suppress("DEPRECATION")
                PackageManager.GET_SIGNATURES
            }
            @Suppress("DEPRECATION")
            val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return null
            val apkPkg = archiveInfo.packageName.orEmpty()
            val apkVer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                archiveInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                archiveInfo.versionCode.toLong()
            }
            val installedVer = getInstalledVersionCode(context)
            val installedSha = getInstalledSignatureSha256(context)
            val apkSha = extractSha256(archiveInfo)
            // Fail closed: both signing certificates MUST be readable and match exactly
            val sigMatches = installedSha.isNotBlank() && apkSha.isNotBlank() &&
                installedSha.equals(apkSha, ignoreCase = true)

            ApkInspection(
                packageName = apkPkg,
                packageMatches = apkPkg == context.packageName,
                installedVersionCode = installedVer,
                apkVersionCode = apkVer,
                isDowngrade = apkVer in 1 until installedVer,
                installedSha256 = installedSha,
                apkSha256 = apkSha,
                signatureMatches = sigMatches
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun checkForUpdate(rawRepo: String): UpdateCheckResult = withContext(Dispatchers.IO) {
        val repoSlug = normalizeRepoSlug(rawRepo)
            ?: return@withContext UpdateCheckResult.Error("Enter your GitHub repo as username/repo-name.")

        try {
            val apiUrl = "https://api.github.com/repos/$repoSlug/releases/tags/latest"
            val req = Request.Builder()
                .url(apiUrl)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "ExpenseManager-Android/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.code == 404) {
                    return@withContext UpdateCheckResult.Error("No release found yet for $repoSlug. Push a commit to trigger GitHub Actions.")
                }
                if (!resp.isSuccessful) {
                    return@withContext UpdateCheckResult.Error("GitHub check failed (HTTP ${resp.code}).")
                }
                val body = resp.body?.string().orEmpty()
                if (body.isBlank()) {
                    return@withContext UpdateCheckResult.Error("Empty response from GitHub.")
                }

                val rel = JSONObject(body)
                val htmlUrl = rel.optString("html_url", "https://github.com/$repoSlug/releases/tag/latest")
                val relNotes = rel.optString("body", "").trim()
                val relPublished = rel.optString("published_at", "")
                val assets = rel.optJSONArray("assets")

                var apkUrl = htmlUrl
                var manifestUrl: String? = null
                var checksumUrl: String? = null
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name", "")
                        val dl = a.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) && isSafeGitHubUrl(dl)) {
                            apkUrl = dl
                        } else if (name.equals("update-manifest.json", ignoreCase = true) && isSafeGitHubUrl(dl)) {
                            manifestUrl = dl
                        } else if ((name.endsWith(".sha256", ignoreCase = true) || name.equals("SHA256SUMS", ignoreCase = true)) && isSafeGitHubUrl(dl)) {
                            checksumUrl = dl
                        }
                    }
                }

                var remoteVersionCode = 0
                var remoteVersionName = rel.optString("name", "Latest").removePrefix("Expense Manager ").trim()
                var remoteSha = ""
                var remoteNotes = relNotes
                var remotePublished = relPublished
                var remoteSigningSha256 = ""
                var remoteApkSha256 = extractSha256FromText(relNotes)

                if (manifestUrl != null) {
                    try {
                        val mReq = Request.Builder()
                            .url(manifestUrl)
                            .header("User-Agent", "ExpenseManager-Android/${BuildConfig.VERSION_NAME}")
                            .build()
                        client.newCall(mReq).execute().use { mResp ->
                            if (mResp.isSuccessful) {
                                val mStr = mResp.body?.string().orEmpty()
                                if (mStr.length in 2..65_536) {
                                    val mJson = JSONObject(mStr)
                                    remoteVersionCode = mJson.optInt("versionCode", 0)
                                    remoteVersionName = mJson.optString("versionName", remoteVersionName)
                                    remoteSha = mJson.optString("commitSha", "")
                                    remoteSigningSha256 = mJson.optString("signingSha256", "")
                                    val mApkSha = mJson.optString("apkSha256", "").trim()
                                    if (mApkSha.length == 64) remoteApkSha256 = mApkSha.uppercase()
                                    val msg = mJson.optString("commitMessage", "").trim()
                                    if (msg.isNotEmpty()) remoteNotes = msg
                                    remotePublished = mJson.optString("publishedAt", remotePublished)
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // Fall back cleanly to GitHub release metadata
                    }
                }

                if (remoteApkSha256.isBlank() && checksumUrl != null) {
                    try {
                        val cReq = Request.Builder()
                            .url(checksumUrl)
                            .header("User-Agent", "ExpenseManager-Android/${BuildConfig.VERSION_NAME}")
                            .build()
                        client.newCall(cReq).execute().use { cResp ->
                            if (cResp.isSuccessful) {
                                val cStr = cResp.body?.string().orEmpty()
                                if (cStr.length in 64..4096) {
                                    remoteApkSha256 = extractSha256FromText(cStr)
                                }
                            }
                        }
                    } catch (_: Exception) {
                        // Optional checksum sidecar
                    }
                }

                val currentCode = BuildConfig.VERSION_CODE
                val currentSha = BuildConfig.APP_COMMIT_SHA
                val isNewer = when {
                    remoteVersionCode > currentCode -> true
                    remoteVersionCode == currentCode && remoteSha.isNotBlank() &&
                        currentSha.isNotBlank() && currentSha != "local" &&
                        !remoteSha.equals(currentSha, ignoreCase = true) -> true
                    remoteVersionCode == 0 && currentSha == "local" && assets != null && assets.length() > 0 -> true
                    else -> false
                }

                val safeDownload = if (isSafeGitHubUrl(apkUrl)) apkUrl else "https://github.com/$repoSlug/releases/tag/latest"
                val safePage = if (isSafeGitHubUrl(htmlUrl)) htmlUrl else "https://github.com/$repoSlug/releases/tag/latest"

                UpdateCheckResult.Success(
                    AppUpdateInfo(
                        versionCode = remoteVersionCode,
                        versionName = remoteVersionName.ifBlank { "Latest" },
                        commitSha = remoteSha,
                        releaseNotes = remoteNotes.ifBlank { "New GitHub build is ready to install without losing your data." },
                        publishedAt = remotePublished,
                        downloadUrl = safeDownload,
                        releasePageUrl = safePage,
                        hasUpdate = isNewer,
                        signingSha256 = remoteSigningSha256,
                        apkSha256 = remoteApkSha256
                    )
                )
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error("Could not reach GitHub: ${e.localizedMessage ?: "Check internet connection"}")
        }
    }

    /** Downloads the APK directly inside app cache with live percentage progress (bypasses Chrome download issues). */
    suspend fun downloadApkWithProgress(
        context: Context,
        info: AppUpdateInfo,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val url = info.downloadUrl
            if (!isSafeGitHubUrl(url) || !url.contains(".apk", ignoreCase = true)) {
                return@withContext Result.failure(IllegalArgumentException("Release does not have a direct APK asset yet."))
            }
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            // Clean previous cached APKs so storage stays tidy
            updatesDir.listFiles()?.forEach { it.delete() }
            val safeName = "ExpenseManager-v${info.versionName.replace(Regex("[^A-Za-z0-9._-]"), "_")}.apk"
            val targetFile = File(updatesDir, safeName)

            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "ExpenseManager-Android/${BuildConfig.VERSION_NAME}")
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("Download failed (HTTP ${resp.code})."))
                }
                val finalUrl = resp.request.url.toString()
                if (!isSafeGitHubUrl(finalUrl)) {
                    return@withContext Result.failure(SecurityException("Unexpected redirect host."))
                }
                val body = resp.body ?: return@withContext Result.failure(IllegalStateException("Empty APK response."))
                val totalBytes = body.contentLength()
                var downloaded = 0L
                var lastPct = -1

                body.byteStream().use { input ->
                    FileOutputStream(targetFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                if (targetFile.length() < 100_000L) {
                    targetFile.delete()
                    return@withContext Result.failure(IllegalStateException("Downloaded APK is incomplete."))
                }
                onProgress(100)
                Result.success(targetFile)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else true
    }

    fun openInstallUnknownAppsSettings(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(intent)
                true
            } catch (_: Exception) {
                false
            }
        } else true
    }

    /**
     * Installs the downloaded APK directly via Android's official PackageInstaller Session API.
     * Results and exact error codes are delivered to UpdateInstallReceiver.
     */
    suspend fun installApkInApp(context: Context, apkFile: File): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apkFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            val sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                FileInputStream(apkFile).use { input ->
                    session.openWrite("expense_manager_update.apk", 0L, apkFile.length()).use { out ->
                        input.copyTo(out, bufferSize = 32 * 1024)
                        session.fsync(out)
                    }
                }
                val callbackIntent = Intent(context, UpdateInstallReceiver::class.java).apply {
                    action = UpdateInstallReceiver.ACTION_INSTALL_RESULT
                }
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
                val pi = PendingIntent.getBroadcast(context, sessionId, callbackIntent, flags)
                session.commit(pi.intentSender)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /** Fallback: opens the already-downloaded local APK via FileProvider with Android's package installer. */
    fun openApkWithSystemInstaller(context: Context, apkFile: File): Boolean {
        return try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "App Updates",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Notifies when a new Expense Manager build is pushed to GitHub."
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun postUpdateNotification(context: Context, info: AppUpdateInfo) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }
        ensureNotificationChannel(context)
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_UPDATE, true)
        }
        val pi = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Update available: v${info.versionName}")
            .setContentText(info.releaseNotes)
            .setStyle(NotificationCompat.BigTextStyle().bigText("${info.releaseNotes}\nTap to update safely with no data loss."))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked
        }
    }

    /** Opens the validated GitHub Release URL in the system browser as a manual fallback. */
    fun openUpdateInBrowser(context: Context, info: AppUpdateInfo): Boolean {
        val target = if (isSafeGitHubUrl(info.downloadUrl)) info.downloadUrl else info.releasePageUrl
        if (!isSafeGitHubUrl(target)) return false
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(target)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }
}
