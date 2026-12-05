package com.farshidrezaei.ccloudplus.core.update

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.farshidrezaei.ccloudplus.core.network.OkHttpClientProvider
import com.farshidrezaei.ccloudplus.core.utils.DownloadUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File

data class UpdateInfo(
    val latestVersion: String,
    val downloadUrl: String?,
    val releasePageUrl: String,
    val releaseNotes: String = ""
)

object AppUpdateManager {
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/farshidrezaei/ccloud-plus-mobile/releases/latest"
    private const val RELEASES_PAGE_URL =
        "https://github.com/farshidrezaei/ccloud-plus-mobile/releases/latest"
    private const val APK_FILE_NAME = "ccloud-plus-update.apk"

    suspend fun checkForUpdate(context: Context): UpdateInfo? = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(LATEST_RELEASE_API)
                .header("Accept", "application/vnd.github+json")
                .build()

            val response = OkHttpClientProvider.getClient().newCall(request).execute()
            if (!response.isSuccessful) {
                response.close()
                return@withContext null
            }

            val body = response.body?.string() ?: return@withContext null
            val json = JSONObject(body)
            val rawTag = json.optString("tag_name", "").trim()
            val latestVersion = rawTag.removePrefix("v").removePrefix("V").trim()
            if (latestVersion.isEmpty()) return@withContext null

            val currentVersion = getCurrentVersionName(context)
            if (!isNewerVersion(latestVersion, currentVersion)) {
                return@withContext null
            }

            val htmlUrl = json.optString("html_url", RELEASES_PAGE_URL).ifBlank { RELEASES_PAGE_URL }
            val releaseNotes = json.optString("body", "")

            var universalApkUrl: String? = null
            var fallbackApkUrl: String? = null
            val assets = json.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        val url = asset.optString("browser_download_url", "").ifBlank { null }
                        if (name.contains("universal", ignoreCase = true)) {
                            universalApkUrl = url
                            break
                        } else if (fallbackApkUrl == null) {
                            fallbackApkUrl = url
                        }
                    }
                }
            }
            val apkUrl = universalApkUrl ?: fallbackApkUrl

            UpdateInfo(
                latestVersion = latestVersion,
                downloadUrl = apkUrl,
                releasePageUrl = htmlUrl,
                releaseNotes = releaseNotes
            )
        } catch (_: Exception) {
            null
        }
    }

    fun downloadAndInstall(context: Context, updateInfo: UpdateInfo) {
        val apkUrl = updateInfo.downloadUrl
        if (apkUrl.isNullOrBlank()) {
            DownloadUtils.openUrl(context, updateInfo.releasePageUrl)
            return
        }

        val appContext = context.applicationContext
        try {
            val downloadDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            val targetFile = File(downloadDir, APK_FILE_NAME)
            if (targetFile.exists()) {
                targetFile.delete()
            }

            val dm = appContext.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val request = DownloadManager.Request(Uri.parse(apkUrl))
                .setTitle("CCloud+ ${updateInfo.latestVersion}")
                .setDescription("در حال دانلود نسخه جدید...")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setMimeType("application/vnd.android.package-archive")
                .setDestinationInExternalFilesDir(appContext, Environment.DIRECTORY_DOWNLOADS, APK_FILE_NAME)
                .setAllowedOverMetered(true)
                .setAllowedOverRoaming(true)

            val downloadId = dm.enqueue(request)
            Toast.makeText(appContext, "در حال دانلود نسخه ${updateInfo.latestVersion}...", Toast.LENGTH_SHORT).show()

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    val completedId = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                    if (completedId != downloadId) return
                    try {
                        appContext.unregisterReceiver(this)
                    } catch (_: Exception) {
                    }
                    if (targetFile.exists()) {
                        installApk(appContext, targetFile)
                    } else {
                        DownloadUtils.openUrl(appContext, updateInfo.releasePageUrl)
                    }
                }
            }

            ContextCompat.registerReceiver(
                appContext,
                receiver,
                IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
                ContextCompat.RECEIVER_EXPORTED
            )
        } catch (_: Exception) {
            DownloadUtils.openUrl(appContext, updateInfo.releasePageUrl)
        }
    }

    private fun installApk(context: Context, apkFile: File) {
        try {
            val apkUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(installIntent)
        } catch (_: Exception) {
            Toast.makeText(context, "فایل دانلود شد، اما نصب خودکار باز نشد.", Toast.LENGTH_LONG).show()
        }
    }

    private fun getCurrentVersionName(context: Context): String {
        return try {
            val pkgInfo = context.packageManager.getPackageInfo(context.packageName, 0)
            (pkgInfo.versionName ?: "0.0.0").removePrefix("v").removePrefix("V").trim()
        } catch (_: Exception) {
            "0.0.0"
        }
    }

    internal fun isNewerVersion(latest: String, current: String): Boolean {
        val latestParts = latest.split("-", limit = 2)[0].split(".").map { it.toIntOrNull() ?: 0 }
        val currentParts = current.split("-", limit = 2)[0].split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(latestParts.size, currentParts.size)
        for (i in 0 until maxLen) {
            val l = latestParts.getOrElse(i) { 0 }
            val c = currentParts.getOrElse(i) { 0 }
            if (l > c) return true
            if (l < c) return false
        }
        return false
    }
}
