package com.fossdown.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.fossdown.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

sealed class InstallPrepResult {
    data class Ready(val apkFile: File) : InstallPrepResult()
    data class Failed(val message: String) : InstallPrepResult()
    data object NeedsPermission : InstallPrepResult()
}

sealed class InstallOutcome {
    data object Succeeded : InstallOutcome()
    data class Failed(val message: String) : InstallOutcome()
}

object ApkInstaller {
    private const val USER_AGENT = "Fossdown/${BuildConfig.VERSION_NAME}"
    const val ACTION_INSTALL_STATUS = "com.fossdown.UPDATE_INSTALL_STATUS"
    private const val UPDATE_DIR = "updates"
    private const val UPDATE_APK = "fossdown-update.apk"

    private val _installOutcomes = MutableSharedFlow<InstallOutcome>(extraBufferCapacity = 4)
    val installOutcomes: SharedFlow<InstallOutcome> = _installOutcomes.asSharedFlow()

    internal fun emitOutcome(outcome: InstallOutcome) {
        _installOutcomes.tryEmit(outcome)
    }

    fun canInstallPackages(context: Context): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    fun installPermissionSettingsIntent(context: Context): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun clearCachedUpdates(context: Context) {
        updatesDir(context).listFiles()?.forEach { it.delete() }
    }

    suspend fun downloadApk(
        context: Context,
        downloadUrl: String,
        onProgress: (Float) -> Unit = {}
    ): InstallPrepResult = withContext(Dispatchers.IO) {
        if (!canInstallPackages(context)) return@withContext InstallPrepResult.NeedsPermission
        try {
            val dir = updatesDir(context)
            dir.mkdirs()
            clearCachedUpdates(context)
            val target = File(dir, UPDATE_APK)
            val connection = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 20_000
                readTimeout = 60_000
                setRequestProperty("User-Agent", USER_AGENT)
                setRequestProperty("Accept", "application/octet-stream")
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    return@withContext InstallPrepResult.Failed("Download failed (HTTP $code)")
                }
                val total = connection.contentLengthLong.takeIf { it > 0 } ?: -1L
                var lastReported = -1f
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        var readTotal = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            output.write(buffer, 0, read)
                            readTotal += read
                            if (total > 0) {
                                val progress = (readTotal.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                                if (progress - lastReported >= 0.01f || progress >= 1f) {
                                    lastReported = progress
                                    onProgress(progress)
                                }
                            }
                        }
                        output.flush()
                    }
                }
                if (!target.exists() || target.length() < 1_000L) {
                    target.delete()
                    return@withContext InstallPrepResult.Failed("Downloaded file was empty")
                }
                onProgress(1f)
                InstallPrepResult.Ready(target)
            } finally {
                connection.disconnect()
            }
        } catch (e: CancellationException) {
            clearCachedUpdates(context)
            throw e
        } catch (e: Exception) {
            clearCachedUpdates(context)
            InstallPrepResult.Failed(e.message ?: "Download failed")
        }
    }

    suspend fun startInstall(context: Context, apkFile: File): Boolean = withContext(Dispatchers.IO) {
        if (!apkFile.exists()) return@withContext false
        try {
            installWithSession(context, apkFile)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (!apkFile.exists()) return@withContext false
            try {
                installWithIntent(context, apkFile)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun installWithSession(context: Context, apkFile: File) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        val sessionId = installer.createSession(params)
        var committed = false
        try {
            installer.openSession(sessionId).use { session ->
                apkFile.inputStream().use { input ->
                    session.openWrite("base.apk", 0, apkFile.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val callbackIntent = Intent(context, InstallResultReceiver::class.java).apply {
                    action = ACTION_INSTALL_STATUS
                }
                val callback = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
                session.commit(callback.intentSender)
                committed = true
            }
            // Only remove our cached APK after the session has committed cleanly.
            apkFile.delete()
            clearCachedUpdates(context)
        } catch (e: Exception) {
            if (!committed) {
                runCatching { installer.abandonSession(sessionId) }
            }
            throw e
        }
    }

    private fun installWithIntent(context: Context, apkFile: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(intent)
    }

    private fun updatesDir(context: Context): File = File(context.cacheDir, UPDATE_DIR)
}

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        ApkInstaller.clearCachedUpdates(context)
        val status = intent?.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
            ?: return
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                confirm?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (confirm != null) {
                    runCatching { context.startActivity(confirm) }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                ApkInstaller.emitOutcome(InstallOutcome.Succeeded)
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> {
                // User cancelled the system install prompt; no error dialog needed.
            }
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                    ?.takeIf { it.isNotBlank() }
                    ?: "Installation failed (status $status)"
                ApkInstaller.emitOutcome(InstallOutcome.Failed(message))
            }
        }
    }
}
