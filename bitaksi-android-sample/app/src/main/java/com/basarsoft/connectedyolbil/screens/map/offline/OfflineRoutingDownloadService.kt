package com.basarsoft.connectedyolbil.screens.map.offline

// Offline routing veri dosyasının indirme, doğrulama ve kurulum akışını yürütür.

import com.basarsoft.connectedyolbil.screens.map.logic.*

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.basarsoft.connectedyolbil.R
import com.basarsoft.connectedyolbil.application.AppSession
import com.basarsoft.connectedyolbil.application.MyApplication
import com.basarsoft.connectedyolbil.constants.BaseSettings
import com.basarsoft.connectedyolbil.support.feedback.ToastUtils.show
import com.basarsoft.connectedyolbil.screens.map.logic.restartApp
import com.basarsoft.connectedyolbil.screens.map.viewmodel.MapViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

object OfflineRoutingDownloadService {

    private const val TAG = "OfflineRoutingDownload"
    private const val OFFLINE_MODE_PREF_KEY = "auto_download_map"

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.MINUTES)
            .writeTimeout(5, TimeUnit.MINUTES)
            .callTimeout(6, TimeUnit.MINUTES)
            .retryOnConnectionFailure(true)
            .build()
    }

    private val downloadInProgress = AtomicBoolean(false)
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeCall = AtomicReference<Call?>(null)
    private val cancelRequested = AtomicBoolean(false)

    fun confirmDownload(mapViewModel: MapViewModel, forceDownload: Boolean = false) {
        scope.launch {
            val context = MyApplication.instance.applicationContext
            val targetFile = BaseSettings.offlineDataFile(context)
            if (targetFile.exists() && !forceDownload) {
                val diff = resolveVersionDifference(context)
                if (diff != null) {
                    handler.post {
                        mapViewModel.showOfflineUpdatePrompt(diff.localVersion, diff.remoteVersion)
                    }
                }
                return@launch
            }
            handler.post {
                startDownload(mapViewModel, overwriteExisting = forceDownload)
            }
        }
    }

    fun startDownload(mapViewModel: MapViewModel, overwriteExisting: Boolean = false) {
        val context = MyApplication.instance.applicationContext
        val targetFile = BaseSettings.offlineDataFile(context)
        if (targetFile.exists()) {
            if (overwriteExisting) {
                targetFile.delete()
            } else {
                handler.post {
                    show(context, context.getString(R.string.txt_offline_download_ready), Toast.LENGTH_SHORT)
                }
                return
            }
        }

        if (!downloadInProgress.compareAndSet(false, true)) {
            handler.post {
                show(context, context.getString(R.string.txt_offline_download_already_running), Toast.LENGTH_SHORT)
            }
            return
        }

        cancelRequested.set(false)
        BaseSettings.ensureOfflineDir(context)
        mapViewModel.updateOfflineDownloadRunning(true)
        mapViewModel.updateOfflineDownloadProgress(0)
        Log.d(TAG, "Offline download started -> ${BaseSettings.OFFLINE_MAP_DOWNLOAD_URL}")

        handler.post {
            show(context, context.getString(R.string.txt_offline_download_started), Toast.LENGTH_SHORT)
        }

        scope.launch {
            val tempFile = File(targetFile.parentFile, "${targetFile.name}.download")
            if (tempFile.exists()) {
                tempFile.delete()
            }
            val metadata = fetchMetadata()
            val expectedSize = metadata.sizeBytes
            val expectedChecksum = metadata.sha256

            expectedSize?.let {
                val mb = it / (1024.0 * 1024.0)
                Log.d(TAG, "Offline download size: ${String.format(Locale.US, "%.2f MB", mb)}")
            }

            handler.post {
                mapViewModel.updateOfflineDownloadBytes(0L, expectedSize)
                if (expectedSize == null) {
                    mapViewModel.updateOfflineDownloadProgress(null)
                } else {
                    mapViewModel.updateOfflineDownloadProgress(0)
                }
            }

            var downloadCompleted = false
            try {
                val request = Request.Builder()
                    .url(BaseSettings.OFFLINE_MAP_DOWNLOAD_URL)
                    .header("Accept-Encoding", "identity")
                    .build()
                val call = client.newCall(request)
                activeCall.set(call)
                call.execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IOException("HTTP ${response.code}")
                    }
                    val responseBody = response.body ?: throw IOException("Empty response body")
                    val totalBytes = expectedSize ?: responseBody.contentLength().takeIf { it > 0 } ?: -1L
                    if (totalBytes <= 0) {
                        handler.post {
                            mapViewModel.updateOfflineDownloadProgress(null)
                            mapViewModel.updateOfflineDownloadBytes(0L, null)
                        }
                    }
                    FileOutputStream(tempFile).use { output ->
                        responseBody.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            var downloaded = 0L
                            var read: Int
                            var lastProgress = -1
                            while (input.read(buffer).also { read = it } != -1) {
                                output.write(buffer, 0, read)
                                downloaded += read
                                if (totalBytes > 0) {
                                    val progress = ((downloaded * 100) / totalBytes).toInt().coerceIn(0, 100)
                                    val progressChanged = progress != lastProgress
                                    if (progressChanged) {
                                        lastProgress = progress
                                        Log.d(TAG, "Offline download progress: $progress% ($downloaded/$totalBytes)")
                                    }
                                    handler.post {
                                        if (progressChanged) {
                                            mapViewModel.updateOfflineDownloadProgress(progress)
                                        }
                                        mapViewModel.updateOfflineDownloadBytes(downloaded, totalBytes)
                                    }
                                } else {
                                    handler.post {
                                        mapViewModel.updateOfflineDownloadProgress(null)
                                        mapViewModel.updateOfflineDownloadBytes(downloaded, null)
                                    }
                                }
                            }
                            output.flush()
                        }
                    }
                }

                val finalBytes = expectedSize ?: tempFile.length()
                if (!verifyChecksumIfNeeded(tempFile, expectedChecksum)) {
                    throw ChecksumMismatchException("Offline package checksum mismatch")
                }
                completeDownload(tempFile, targetFile, mapViewModel, context, finalBytes)
                downloadCompleted = true
            } catch (e: Exception) {
                tempFile.delete()
                targetFile.delete()
                handler.post {
                    if (cancelRequested.get()) {
                        Log.i(TAG, "Offline download cancelled by user", e)
                        show(context, context.getString(R.string.txt_offline_download_cancelled), Toast.LENGTH_SHORT)
                    } else {
                        val message = e.localizedMessage ?: context.getString(R.string.txt_offline_download_generic_error)
                        Log.e(TAG, "Offline download failed", e)
                        show(context, context.getString(R.string.txt_offline_download_error, message), Toast.LENGTH_LONG)
                    }
                }
            } finally {
                handler.post {
                    mapViewModel.updateOfflineDownloadRunning(false)
                    mapViewModel.updateOfflineDownloadProgress(null)
                    mapViewModel.updateOfflineDownloadBytes(null, null)
                }
                if (downloadCompleted) {
                    tempFile.delete()
                }
                activeCall.set(null)
                cancelRequested.set(false)
                downloadInProgress.set(false)
            }
        }
    }

    fun cancelDownload() {
        if (!downloadInProgress.get()) {
            return
        }
        cancelRequested.set(true)
        activeCall.getAndSet(null)?.cancel()
    }

    suspend fun promptUpdateIfNeeded(mapViewModel: MapViewModel): Boolean {
        val context = MyApplication.instance.applicationContext
        val diff = withContext(Dispatchers.IO) { resolveVersionDifference(context) } ?: return false
        withContext(Dispatchers.Main) {
            if (!mapViewModel.isOfflineDownloadPromptVisible.value && !mapViewModel.isOfflineDownloadRunning.value) {
                mapViewModel.showOfflineUpdatePrompt(diff.localVersion, diff.remoteVersion)
            }
        }
        return true
    }

    fun checkForUpdates(mapViewModel: MapViewModel) {
        scope.launch {
            promptUpdateIfNeeded(mapViewModel)
        }
    }

    private fun fetchMetadata(): OfflineDownloadMetadata {
        val headRequest = Request.Builder()
            .url(BaseSettings.OFFLINE_MAP_DOWNLOAD_URL)
            .head()
            .header("Accept-Encoding", "identity")
            .build()
        return try {
            client.newCall(headRequest).execute().use { headResponse ->
                val size = if (headResponse.isSuccessful) {
                    headResponse.header("Content-Length")?.toLongOrNull()
                } else null
                val checksum = when {
                    headResponse.header("X-Checksum-Sha256") != null -> headResponse.header("X-Checksum-Sha256")
                    headResponse.header("x-checksum-sha256") != null -> headResponse.header("x-checksum-sha256")
                    headResponse.header("X-Checksum-SHA256") != null -> headResponse.header("X-Checksum-SHA256")
                    else -> null
                }
                OfflineDownloadMetadata(size, checksum)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch offline download metadata: ${e.localizedMessage}")
            OfflineDownloadMetadata(null, null)
        }
    }

    private fun verifyChecksumIfNeeded(file: File, expectedChecksum: String?): Boolean {
        if (expectedChecksum.isNullOrBlank()) return true
        val actual = calculateSha256(file)
        val matches = actual.equals(expectedChecksum, ignoreCase = true)
        if (!matches) {
            Log.e(TAG, "Checksum mismatch. expected=$expectedChecksum actual=$actual")
        }
        return matches
    }

    private fun calculateSha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(128 * 1024)
            var read: Int
            while (input.read(buffer).also { read = it } != -1) {
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun completeDownload(
        tempFile: File,
        targetFile: File,
        mapViewModel: MapViewModel,
        context: Context,
        finalSize: Long
    ) {
        if (targetFile.exists()) {
            targetFile.delete()
        }
        if (!tempFile.renameTo(targetFile)) {
            throw IOException("Failed to move downloaded file")
        }
        handler.post {
            if (mapViewModel.offlineDownloadProgress.value != null) {
                mapViewModel.updateOfflineDownloadProgress(100)
            }
            mapViewModel.updateOfflineDownloadBytes(finalSize, finalSize)
            show(context, context.getString(R.string.txt_offline_download_complete), Toast.LENGTH_SHORT)
            val prefs = AppSession.getSharedPreferencesManager()
            val wasOfflineEnabled = prefs?.getMapState(OFFLINE_MODE_PREF_KEY) == true
            if (prefs != null && !wasOfflineEnabled) {
                prefs.saveMapState(true, OFFLINE_MODE_PREF_KEY)
                show(context, context.getString(R.string.txt_offline_mode_auto_enabled), Toast.LENGTH_SHORT)
                restartApp(MyApplication.instance)
            }
        }
        Log.d(TAG, "Offline download finished -> ${targetFile.absolutePath}")
    }

    private data class OfflineDownloadMetadata(
        val sizeBytes: Long?,
        val sha256: String?
    )

    private data class VersionDifference(
        val localVersion: String?,
        val remoteVersion: String
    )

    private class ChecksumMismatchException(message: String) : IOException(message)

    private fun fetchRemoteVersionCode(): String? {
        val request = Request.Builder()
            .url(BaseSettings.OFFLINE_TILE_VERSION_URL)
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    Log.w(TAG, "Offline version metadata request failed: HTTP ${response.code}")
                    return null
                }
                val body = response.body?.string() ?: return null
                val json = JSONObject(body)
                json.optString("version").takeIf { it.isNotBlank() }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to fetch offline version metadata: ${e.localizedMessage}")
            null
        }
    }

    private fun readOfflinePackageVersion(file: File): String? {
        return try {
            SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.rawQuery("SELECT value FROM metadata WHERE name = 'version' LIMIT 1", null).use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to read offline package version: ${e.localizedMessage}")
            null
        }
    }

    private fun resolveVersionDifference(context: Context): VersionDifference? {
        val targetFile = BaseSettings.offlineDataFile(context)
        if (!targetFile.exists()) {
            return null
        }
        val remoteVersion = fetchRemoteVersionCode() ?: return null
        val localVersion = readOfflinePackageVersion(targetFile)
        if (localVersion != null && localVersion.equals(remoteVersion, ignoreCase = true)) {
            return null
        }
        return VersionDifference(localVersion, remoteVersion)
    }
}
