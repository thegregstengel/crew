package app.crewrower.waterway

import android.content.Context
import android.util.Log
import java.io.File
import java.io.InputStream

/**
 * Discovers and loads Waterway Packs from both APK-bundled packs (`assets/waterways/`)
 * and user-installed custom packs (`<externalFilesDir>/waterways/` and `/sdcard/Crew/waterways/`).
 * Custom packs with the same id override bundled packs so creators can iterate easily.
 */
class WaterwayRepository(private val context: Context) {

    fun customWaterwaysDir(): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "waterways").apply { mkdirs() }

    fun loadAll(): List<WaterwayPack> {
        val byId = linkedMapOf<String, WaterwayPack>()

        // 1. Bundled packs synced from /waterways/ at build time
        runCatching {
            val entries = context.assets.list(ASSET_ROOT).orEmpty().sorted()
            for (folder in entries) {
                val jsonPath = "$ASSET_ROOT/$folder/$MANIFEST_NAME"
                runCatching {
                    val text = context.assets.open(jsonPath).bufferedReader().use { it.readText() }
                    val pack = WaterwayParser.parse(
                        jsonText = text,
                        source = WaterwaySource.Bundled,
                        rootLocation = "$ASSET_ROOT/$folder",
                    )
                    byId[pack.id] = pack
                }.onFailure {
                    Log.w(TAG, "Skipping invalid bundled waterway $folder", it)
                }
            }
        }

        // 2. Custom imported packs (app external files dir)
        loadFromDirectory(customWaterwaysDir(), byId)

        // 3. Optional public drop-in folder (/sdcard/Crew/waterways) if readable
        val dropIn = File("/sdcard/Crew/waterways")
        if (dropIn.exists() && dropIn.isDirectory && dropIn.canRead()) {
            loadFromDirectory(dropIn, byId)
        }

        return byId.values.sortedWith(
            compareBy<WaterwayPack>({ it.source == WaterwaySource.Bundled }, { it.category.ordinal }, { it.name.lowercase() }),
        )
    }

    fun openPackResource(pack: WaterwayPack, relativePath: String): InputStream? {
        if (relativePath.contains("..") || relativePath.startsWith("/")) return null
        return when (pack.source) {
            WaterwaySource.Bundled -> runCatching {
                context.assets.open("${pack.rootLocation}/$relativePath")
            }.getOrNull()
            WaterwaySource.Custom -> {
                val root = File(pack.rootLocation).canonicalFile
                val target = File(root, relativePath).canonicalFile
                if (!target.path.startsWith(root.path + File.separator) || !target.isFile) {
                    null
                } else {
                    runCatching { target.inputStream() }.getOrNull()
                }
            }
        }
    }

    fun deleteCustomPack(pack: WaterwayPack): Boolean {
        if (pack.source != WaterwaySource.Custom) return false
        val dir = File(pack.rootLocation)
        return dir.exists() && dir.deleteRecursively()
    }

    private fun loadFromDirectory(dir: File, out: MutableMap<String, WaterwayPack>) {
        val children = dir.listFiles()?.filter { it.isDirectory }?.sortedBy { it.name } ?: return
        for (folder in children) {
            val manifest = File(folder, MANIFEST_NAME)
            if (!manifest.isFile) continue
            runCatching {
                val pack = WaterwayParser.parse(
                    jsonText = manifest.readText(),
                    source = WaterwaySource.Custom,
                    rootLocation = folder.absolutePath,
                )
                out[pack.id] = pack
            }.onFailure {
                Log.w(TAG, "Skipping invalid custom waterway ${folder.name}", it)
            }
        }
    }

    companion object {
        private const val TAG = "WaterwayRepository"
        private const val ASSET_ROOT = "waterways"
        const val MANIFEST_NAME = "waterway.json"
    }
}
