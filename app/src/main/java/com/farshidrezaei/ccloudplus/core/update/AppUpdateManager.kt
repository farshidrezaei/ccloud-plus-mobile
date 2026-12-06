package com.farshidrezaei.ccloudplus.core.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.farshidrezaei.ccloudplus.core.network.OkHttpClientProvider
import com.farshidrezaei.ccloudplus.core.utils.DownloadUtils
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

data class UpdateInfo(
    val latestVersion: String,
    val downloadUrl: String?,
    val releasePageUrl: String,
    val releaseNotes: String = ""
)

sealed class UpdateDownloadState {
    object Idle : UpdateDownloadState()
    object Checking : UpdateDownloadState()
    data class UpToDate(val currentVersion: String) : UpdateDownloadState()
    data class UpdateAvailable(val info: UpdateInfo) : UpdateDownloadState()
    data class Downloading(
        val info: UpdateInfo,
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateDownloadState()
    data class ReadyToInstall(val info: UpdateInfo, val apkFile: File) : UpdateDownloadState()
    data class Error(val message: String, val info: UpdateInfo? = null) : UpdateDownloadState()
}

object AppUpdateManager {
    private const val LATEST_RELEASE_API =
        "https://api.github.com/repos/farshidrezaei/ccloud-plus-mobile/releases/latest"
    private const val RELEASES_PAGE_URL =
        "https://github.com/farshidrezaei/ccloud-plus-mobile/releases/latest"
    private const val APK_FILE_NAME = "ccloud-plus-update.apk"
    private const val NOTIFICATION_CHANNEL_ID = "ccloud_app_updates"
    private const val NOTIFICATION_ID = 9001

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null

    private val _updateState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val updateState: StateFlow<UpdateDownloadState> = _updateState.asStateFlow()

    suspend fun checkForUpdate(context: Context, userInitiated: Boolean = false): UpdateInfo? =
        withContext(Dispatchers.IO) {
            if (_updateState.value is UpdateDownloadState.Downloading) {
                return@withContext (_updateState.value as UpdateDownloadState.Downloading).info
            }
            if (userInitiated) {
                _updateState.value = UpdateDownloadState.Checking
            }

            try {
                val request = Request.Builder()
                    .url(LATEST_RELEASE_API)
                    .header("Accept", "application/vnd.github+json")
                    .build()

                val response = OkHttpClientProvider.getClient().newCall(request).execute()
                if (!response.isSuccessful) {
                    response.close()
                    if (userInitiated) {
                        _updateState.value = UpdateDownloadState.Error("خطا در بررسی نسخه جدید")
                    }
                    return@withContext null
                }

                val body = response.body?.string() ?: run {
                    if (userInitiated) {
                        _updateState.value = UpdateDownloadState.Error("پاسخ نامعتبر از سرور")
                    }
                    return@withContext null
                }

                val json = JSONObject(body)
                val rawTag = json.optString("tag_name", "").trim()
                val latestVersion = rawTag.removePrefix("v").removePrefix("V").trim()
                if (latestVersion.isEmpty()) {
                    if (userInitiated) {
                        _updateState.value = UpdateDownloadState.UpToDate(getCurrentVersionName(context))
                    }
                    return@withContext null
                }

                val currentVersion = getCurrentVersionName(context)
                if (!isNewerVersion(latestVersion, currentVersion)) {
                    _updateState.value = UpdateDownloadState.UpToDate(currentVersion)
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

                val info = UpdateInfo(
                    latestVersion = latestVersion,
                    downloadUrl = apkUrl,
                    releasePageUrl = htmlUrl,
                    releaseNotes = releaseNotes
                )

                val existingState = _updateState.value
                if (existingState !is UpdateDownloadState.ReadyToInstall ||
                    existingState.info.latestVersion != latestVersion ||
                    !existingState.apkFile.exists()
                ) {
                    _updateState.value = UpdateDownloadState.UpdateAvailable(info)
                }

                info
            } catch (_: Exception) {
                if (userInitiated) {
                    _updateState.value = UpdateDownloadState.Error("عدم دسترسی به اینترنت یا گیت‌هاب")
                }
                null
            }
        }

    fun downloadAndInstall(context: Context, updateInfo: UpdateInfo) {
        val apkUrl = updateInfo.downloadUrl
        if (apkUrl.isNullOrBlank()) {
            DownloadUtils.openUrl(context, updateInfo.releasePageUrl)
            return
        }

        if (downloadJob?.isActive == true) return

        val appContext = context.applicationContext
        ensureNotificationChannel(appContext)

        downloadJob = scope.launch {
            val downloadDir = appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            val tempFile = File(downloadDir, "$APK_FILE_NAME.tmp")
            val targetFile = File(downloadDir, APK_FILE_NAME)

            try {
                if (tempFile.exists()) tempFile.delete()
                if (targetFile.exists()) targetFile.delete()

                _updateState.value = UpdateDownloadState.Downloading(updateInfo, 0, 0L, 0L)
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        appContext,
                        "در حال دانلود نسخه ${updateInfo.latestVersion}...",
                        Toast.LENGTH_SHORT
                    ).show()
                }
                showProgressNotification(appContext, updateInfo.latestVersion, 0, 0L, 0L)

                val request = Request.Builder().url(apkUrl).build()
                val response = OkHttpClientProvider.getClient().newCall(request).execute()
                if (!response.isSuccessful) {
                    response.close()
                    throw IllegalStateException("HTTP ${response.code}")
                }

                val responseBody = response.body ?: throw IllegalStateException("Empty body")
                val totalBytes = responseBody.contentLength()
                var downloadedBytes = 0L
                var lastProgress = -1
                var lastNotifyTime = 0L

                responseBody.byteStream().use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var read: Int
                        while (input.read(buffer).also { read = it } != -1) {
                            output.write(buffer, 0, read)
                            downloadedBytes += read
                            val percent = if (totalBytes > 0) {
                                ((downloadedBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            val now = System.currentTimeMillis()
                            if (percent != lastProgress && (now - lastNotifyTime >= 350 || percent == 100)) {
                                lastProgress = percent
                                lastNotifyTime = now
                                _updateState.value = UpdateDownloadState.Downloading(
                                    info = updateInfo,
                                    progressPercent = percent,
                                    downloadedBytes = downloadedBytes,
                                    totalBytes = totalBytes
                                )
                                showProgressNotification(
                                    appContext,
                                    updateInfo.latestVersion,
                                    percent,
                                    downloadedBytes,
                                    totalBytes
                                )
                            }
                        }
                    }
                }

                if (!tempFile.renameTo(targetFile)) {
                    tempFile.copyTo(targetFile, overwrite = true)
                    tempFile.delete()
                }

                _updateState.value = UpdateDownloadState.ReadyToInstall(updateInfo, targetFile)
                showReadyToInstallNotification(appContext, updateInfo.latestVersion, targetFile)

                withContext(Dispatchers.Main) {
                    installApk(appContext, targetFile)
                }
            } catch (_: Exception) {
                if (tempFile.exists()) tempFile.delete()
                cancelNotification(appContext)
                _updateState.value = UpdateDownloadState.Error("دانلود ناموفق بود", updateInfo)
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        appContext,
                        "خطا در دانلود مستقیم، باز کردن صفحه ریلیز...",
                        Toast.LENGTH_SHORT
                    ).show()
                    DownloadUtils.openUrl(appContext, updateInfo.releasePageUrl)
                }
            }
        }
    }

    fun installApk(context: Context, apkFile: File) {
        if (!apkFile.exists()) {
            Toast.makeText(context, "فایل نصب یافت نشد.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val installIntent = createInstallIntent(context, apkFile)
            context.startActivity(installIntent)
        } catch (_: Exception) {
            Toast.makeText(context, "فایل دانلود شد، اما نصب خودکار باز نشد.", Toast.LENGTH_LONG).show()
        }
    }

    private fun createInstallIntent(context: Context, apkFile: File): Intent {
        val apkUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(NOTIFICATION_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    "به‌روزرسانی برنامه",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "نمایش پیشرفت دانلود نسخه جدید CCloud+"
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun showProgressNotification(
        context: Context,
        version: String,
        percent: Int,
        downloadedBytes: Long,
        totalBytes: Long
    ) {
        if (!canPostNotifications(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val sizeText = if (totalBytes > 0) {
            String.format(
                "%d%% (%.1f / %.1f MB)",
                percent,
                downloadedBytes / (1024f * 1024f),
                totalBytes / (1024f * 1024f)
            )
        } else {
            String.format("%.1f MB", downloadedBytes / (1024f * 1024f))
        }

        val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("دانلود CCloud+ $version")
            .setContentText(sizeText)
            .setProgress(100, percent, totalBytes <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

        nm.notify(NOTIFICATION_ID, notification)
    }

    private fun showReadyToInstallNotification(context: Context, version: String, apkFile: File) {
        if (!canPostNotifications(context)) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            createInstallIntent(context, apkFile),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("CCloud+ $version آماده نصب است")
            .setContentText("برای شروع نصب ضربه بزنید")
            .setProgress(0, 0, false)
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        nm.notify(NOTIFICATION_ID, notification)
    }

    private fun cancelNotification(context: Context) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)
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
