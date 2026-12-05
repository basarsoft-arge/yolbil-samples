package com.basarsoft.connectedyolbil.screens.map.support.vehicle

// Model indirme ve model metadata islemlerinde kullanilan yardimci siniflari icerir.

import android.content.Context
import com.basarsoft.connectedyolbil.constants.BaseSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import java.util.zip.ZipInputStream
import org.json.JSONObject

class VehicleDownloadManager(
    private val httpClient: OkHttpClient = OkHttpClient()
) {

    suspend fun downloadVehiclePackage(context: Context, downloadUrl: String): Result<List<VehicleModel>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val tempFile = File.createTempFile("vehicle_pkg_", ".zip", context.cacheDir)
                val request = Request.Builder().url(downloadUrl).build()
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw IllegalStateException("HTTP ${response.code}")
                    }
                    val body = response.body ?: throw IllegalStateException("Empty response body")
                    body.byteStream().use { inputStream ->
                        FileOutputStream(tempFile).use { outputStream ->
                            inputStream.copyTo(outputStream)
                        }
                    }
                }

                val targetDir = BaseSettings.vehicleAssetsDir(context)
                extractArchive(tempFile, targetDir)
                tempFile.delete()
                loadInstalledModels(targetDir)
            }
        }

    fun loadInstalledModels(context: Context): List<VehicleModel> =
        loadInstalledModels(BaseSettings.vehicleAssetsDir(context))

    private fun loadInstalledModels(directory: File): List<VehicleModel> {
        if (!directory.exists()) return emptyList()
        val manifestEntries = runCatching { loadManifestMetadata(directory) }
            .onFailure { /* ignore malformed manifests */ }
            .getOrDefault(emptyMap())
        val locale = Locale.getDefault()
        return directory
            .walkTopDown()
            .filter { it.isFile && it.extension.equals("nml", ignoreCase = true) }
            .map { file ->
                val id = file.nameWithoutExtension
                val manifestEntry = manifestEntries[id.lowercase(locale)]
                VehicleModel(
                    id = id,
                    displayName = manifestEntry?.displayName ?: formatDisplayName(id),
                    filePath = file.absolutePath,
                    scale = manifestEntry?.scale
                )
            }
            .sortedBy { it.displayName.lowercase(Locale.getDefault()) }
            .toList()
    }

    private fun extractArchive(zipFile: File, targetDir: File) {
        if (targetDir.exists()) {
            targetDir.deleteRecursively()
        }
        targetDir.mkdirs()

        ZipInputStream(zipFile.inputStream()).use { zipStream ->
            var entry = zipStream.nextEntry
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (entry != null) {
                if (!entry.name.startsWith("__MACOSX")) {
                    val outFile = File(targetDir, entry.name)
                    if (entry.isDirectory) {
                        outFile.mkdirs()
                    } else {
                        outFile.parentFile?.mkdirs()
                        FileOutputStream(outFile).use { output ->
                            while (true) {
                                val read = zipStream.read(buffer)
                                if (read == -1) break
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                }
                zipStream.closeEntry()
                entry = zipStream.nextEntry
            }
        }
    }

    private fun formatDisplayName(rawName: String): String {
        return rawName
            .replace('_', ' ')
            .replace('-', ' ')
            .split(' ')
            .filter { it.isNotBlank() }
            .joinToString(" ") { part ->
                part.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.getDefault()) else ch.toString()
                }
            }
    }

    private fun loadManifestMetadata(directory: File): Map<String, ManifestEntry> {
        val manifestFile = File(directory, VEHICLE_MANIFEST_FILE)
        if (!manifestFile.exists()) return emptyMap()
        val manifestJson = JSONObject(manifestFile.readText())
        val modelsArray = manifestJson.optJSONArray("models") ?: return emptyMap()
        val locale = Locale.getDefault()
        val manifestMap = mutableMapOf<String, ManifestEntry>()
        for (i in 0 until modelsArray.length()) {
            val modelObj = modelsArray.optJSONObject(i) ?: continue
            val id = modelObj.optString("id").takeIf { it.isNotBlank() } ?: continue
            val displayName = modelObj.optString("displayName").takeIf { it.isNotBlank() }
            val scaleValue = if (modelObj.has("scale")) modelObj.optDouble("scale") else Double.NaN
            val scale = scaleValue.takeIf { !it.isNaN() }?.toFloat()
            manifestMap[id.lowercase(locale)] = ManifestEntry(displayName, scale)
        }
        return manifestMap
    }

    private data class ManifestEntry(
        val displayName: String?,
        val scale: Float?
    )

    companion object {
        private const val VEHICLE_MANIFEST_FILE = "version.json"
    }
}
