package app.crewrower.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import app.crewrower.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

enum class UpdateChannel { Stable, Beta }

data class Release(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val apkSizeBytes: Long,
    val sha256: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val progress: Float) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String, val release: Release? = null) : UpdateState
}

class UpdatePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("crew_updates", Context.MODE_PRIVATE)

    var channel: UpdateChannel
        get() = if (prefs.getString("channel", null) == "beta") UpdateChannel.Beta else UpdateChannel.Stable
        set(value) = prefs.edit().putString("channel", value.name.lowercase()).apply()

    var autoDragEnabled: Boolean
        get() = prefs.getBoolean("auto_drag", true)
        set(value) = prefs.edit().putBoolean("auto_drag", value).apply()

    var forceMockRower: Boolean
        get() = prefs.getBoolean("force_mock", false)
        set(value) = prefs.edit().putBoolean("force_mock", value).apply()

    var soundEnabled: Boolean
        get() = prefs.getBoolean("sound_enabled", true)
        set(value) = prefs.edit().putBoolean("sound_enabled", value).apply()
}

/**
 * Checks GitHub Releases for `crew-<version>.apk` with SHA-256 verification.
 */
object UpdateChecker {
    suspend fun latest(
        channel: UpdateChannel,
        currentVersion: String = BuildConfig.VERSION_NAME,
    ): Release? = withContext(Dispatchers.IO) {
        pick(get("${BuildConfig.RELEASES_API}?per_page=20"), channel, currentVersion)
    }

    internal fun pick(releasesJson: String, channel: UpdateChannel, currentVersion: String): Release? {
        val releases = JSONArray(releasesJson)
        val eligible = (0 until releases.length())
            .map { releases.getJSONObject(it) }
            .filter { !it.optBoolean("draft") }
            .filter { channel == UpdateChannel.Beta || !it.optBoolean("prerelease") }
        if (eligible.isEmpty()) return null
        val best = eligible.map { it to (Version.code(it.optString("tag_name")) ?: -1) }
            .maxBy { it.second }
        if (best.second < 0) return null
        val version = best.first.optString("tag_name").removePrefix("v")
        if (!Version.isNewer(version, currentVersion)) return null
        return toRelease(best.first, version)
    }

    private fun toRelease(json: JSONObject, version: String): Release? {
        val assets = json.optJSONArray("assets") ?: return null
        val byName = (0 until assets.length()).associate {
            val a = assets.getJSONObject(it)
            a.optString("name") to a
        }
        val apkName = "crew-$version.apk"
        val apk = byName[apkName] ?: return null
        val sha256 = apk.optString("digest").removePrefix("sha256:").takeIf { it.length == 64 }
            ?: byName["SHA256SUMS"]?.let { checksumFrom(get(it.getString("browser_download_url")), apkName) }
            ?: return null
        return Release(
            version = version,
            notes = json.optString("body").trim(),
            apkUrl = apk.getString("browser_download_url"),
            apkSizeBytes = apk.optLong("size"),
            sha256 = sha256.lowercase(),
        )
    }

    internal fun checksumFrom(sums: String, fileName: String): String? =
        sums.lineSequence()
            .map { it.trim().split(Regex("\\s+\\*?")) }
            .firstOrNull { it.size == 2 && it[1] == fileName }
            ?.first()
            ?.takeIf { it.length == 64 }

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "Crew/${BuildConfig.VERSION_NAME}")
        try {
            if (conn.responseCode !in 200..299) throw IOException("GitHub returned HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}

object UpdateInstaller {
    private val _failure = MutableStateFlow<String?>(null)
    val failure: StateFlow<String?> = _failure.asStateFlow()

    suspend fun download(context: Context, release: Release, onProgress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { deleteRecursively(); mkdirs() }
            val file = File(dir, "crew-${release.version}.apk")
            val digest = MessageDigest.getInstance("SHA-256")
            val conn = URL(release.apkUrl).openConnection() as HttpURLConnection
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.setRequestProperty("User-Agent", "Crew/${BuildConfig.VERSION_NAME}")
            try {
                if (conn.responseCode !in 200..299) throw IOException("Download failed: HTTP ${conn.responseCode}")
                val total = release.apkSizeBytes.takeIf { it > 0 } ?: conn.contentLengthLong
                var read = 0L
                conn.inputStream.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            read += n
                            if (total > 0) onProgress(read.toFloat() / total)
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            if (actual != release.sha256) {
                file.delete()
                throw IOException("Checksum mismatch — download discarded.")
            }
            file
        }

    suspend fun install(context: Context, apk: File) = withContext(Dispatchers.IO) {
        _failure.value = null
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            .apply { setAppPackageName(context.packageName) }
        val sessionId = installer.createSession(params)
        installer.openSession(sessionId).use { session ->
            session.openWrite("crew.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val callback = PendingIntent.getBroadcast(
                context,
                sessionId,
                Intent(context, InstallResultReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or mutable,
            )
            session.commit(callback.intentSender)
        }
    }

    class InstallResultReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                PackageInstaller.STATUS_SUCCESS -> Unit
                else -> _failure.value =
                    intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "Update install failed."
            }
        }
    }
}
