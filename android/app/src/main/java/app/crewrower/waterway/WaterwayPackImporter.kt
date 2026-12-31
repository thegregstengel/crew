package app.crewrower.waterway

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Imports community `.waterway` / `.zip` packs from either a local Android document
 * URI or an `https://` URL, enforcing zip-slip safety, size caps, and schema validation
 * before installing into the app's custom waterways folder.
 */
class WaterwayPackImporter(
    private val context: Context,
    private val repository: WaterwayRepository,
) {
    suspend fun importFromUri(uri: Uri): WaterwayPack = withContext(Dispatchers.IO) {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IOException("Could not open selected waterway pack")
        stream.use { importFromZipStream(it) }
    }

    suspend fun importFromUrl(urlString: String): WaterwayPack = withContext(Dispatchers.IO) {
        val trimmed = urlString.trim()
        require(trimmed.startsWith("https://")) { "Pack URL must start with https://" }
        val conn = URL(trimmed).openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("User-Agent", "Crew-WaterwayImporter/1.0")
        try {
            if (conn.responseCode !in 200..299) {
                throw IOException("Download failed: HTTP ${conn.responseCode}")
            }
            conn.inputStream.use { importFromZipStream(it) }
        } finally {
            conn.disconnect()
        }
    }

    internal fun importFromZipStream(input: InputStream): WaterwayPack {
        val staging = File(context.cacheDir, "waterway_import_${System.currentTimeMillis()}").apply {
            mkdirs()
        }
        try {
            extractSafely(input, staging)
            val packRoot = locatePackRoot(staging)
                ?: throw IOException("Archive does not contain a waterway.json file")
            val manifestFile = File(packRoot, WaterwayRepository.MANIFEST_NAME)
            val validated = WaterwayParser.parse(
                jsonText = manifestFile.readText(),
                source = WaterwaySource.Custom,
                rootLocation = packRoot.absolutePath,
            )

            val dest = File(repository.customWaterwaysDir(), validated.id)
            if (dest.exists()) dest.deleteRecursively()
            packRoot.copyRecursively(dest, overwrite = true)

            return validated.copy(rootLocation = dest.absolutePath)
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun extractSafely(input: InputStream, stagingRoot: File) {
        val canonicalRoot = stagingRoot.canonicalFile
        var entryCount = 0
        var totalBytes = 0L
        val buffer = ByteArray(16 * 1024)

        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                entryCount++
                if (entryCount > MAX_ENTRIES) {
                    throw IOException("Waterway pack exceeds $MAX_ENTRIES files")
                }
                val outFile = File(canonicalRoot, entry.name).canonicalFile
                if (!outFile.path.startsWith(canonicalRoot.path + File.separator)) {
                    throw IOException("Rejected unsafe path in archive: ${entry.name}")
                }
                if (entry.isDirectory) {
                    outFile.mkdirs()
                } else {
                    outFile.parentFile?.mkdirs()
                    outFile.outputStream().use { out ->
                        while (true) {
                            val n = zip.read(buffer)
                            if (n < 0) break
                            totalBytes += n
                            if (totalBytes > MAX_BYTES) {
                                throw IOException("Waterway pack exceeds 50 MB size limit")
                            }
                            out.write(buffer, 0, n)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
    }

    private fun locatePackRoot(staging: File): File? {
        if (File(staging, WaterwayRepository.MANIFEST_NAME).isFile) return staging
        val topDirs = staging.listFiles()?.filter { it.isDirectory && !it.name.startsWith("__MACOSX") }.orEmpty()
        for (dir in topDirs) {
            if (File(dir, WaterwayRepository.MANIFEST_NAME).isFile) return dir
        }
        return null
    }

    companion object {
        private const val MAX_ENTRIES = 250
        private const val MAX_BYTES = 50L * 1024L * 1024L
    }
}
