package com.example.domain

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class AppUpdateInfo(
    val versionCode: Int,
    val versionName: String,
    val commitSha: String,
    val releaseNotes: String,
    val publishedAt: String,
    val downloadUrl: String,
    val releasePageUrl: String,
    val hasUpdate: Boolean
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
    private val ALLOWED_HOSTS = setOf("github.com", "objects.githubusercontent.com", "release-assets.githubusercontent.com")

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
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

    fun isSafeGitHubUrl(url: String): Boolean {
        val uri = try { Uri.parse(url) } catch (_: Exception) { return false }
        val host = uri.host?.lowercase() ?: return false
        return uri.scheme.equals("https", ignoreCase = true) && host in ALLOWED_HOSTS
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
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val name = a.optString("name", "")
                        val dl = a.optString("browser_download_url", "")
                        if (name.endsWith(".apk", ignoreCase = true) && isSafeGitHubUrl(dl)) {
                            apkUrl = dl
                        } else if (name.equals("update-manifest.json", ignoreCase = true) && isSafeGitHubUrl(dl)) {
                            manifestUrl = dl
                        }
                    }
                }

                var remoteVersionCode = 0
                var remoteVersionName = rel.optString("name", "Latest").removePrefix("Expense Manager ").trim()
                var remoteSha = ""
                var remoteNotes = relNotes
                var remotePublished = relPublished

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
                        hasUpdate = isNewer
                    )
                )
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error("Could not reach GitHub: ${e.localizedMessage ?: "Check internet connection"}")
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

    /** Opens the validated GitHub Release URL in the system browser so Android updates in-place safely. */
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
