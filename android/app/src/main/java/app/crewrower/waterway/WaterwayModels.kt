package app.crewrower.waterway

enum class WaterwaySource {
    Bundled,
    Custom,
}

enum class WaterwayCategory(val label: String) {
    Real("Real River"),
    Fantasy("Fantasy"),
    Custom("Community"),
}

enum class ZoneType(val defaultLabel: String) {
    Calm("CALM"),
    Rapids("RAPIDS"),
    Headwind("HEADWIND"),
    Tailwind("TAILWIND"),
    Sprint("SPRINT"),
}

enum class LandmarkType {
    Waterfall,
    StoneMonument,
    StoneArch,
    CastleTower,
    MountainPeak,
    Lantern,
    Dock,
    Buoy,
    Boulder,
    CustomGlb,
}

enum class TreeStyle {
    Pine,
    Birch,
    Mixed,
}

data class ColorRgb(val r: Float, val g: Float, val b: Float) {
    companion object {
        fun fromHex(hex: String, fallback: ColorRgb = ColorRgb(0.5f, 0.5f, 0.5f)): ColorRgb {
            val clean = hex.trim().removePrefix("#")
            if (clean.length != 6) return fallback
            val value = clean.toIntOrNull(16) ?: return fallback
            return ColorRgb(
                r = ((value shr 16) and 0xFF) / 255f,
                g = ((value shr 8) and 0xFF) / 255f,
                b = (value and 0xFF) / 255f,
            )
        }
    }
}

data class SkyPalette(
    val zenith: ColorRgb,
    val horizon: ColorRgb,
    val fog: ColorRgb,
    val sun: ColorRgb,
    val fogDensity: Float,
)

data class WaterConfig(
    val shallow: ColorRgb,
    val deep: ColorRgb,
    val foam: ColorRgb,
    val flowSpeed: Float,
    val waveHeight: Float,
)

data class TerrainPalette(
    val bankLow: ColorRgb,
    val bankMid: ColorRgb,
    val bankHigh: ColorRgb,
    val snowCap: ColorRgb,
    val roughness: Float,
)

data class RiverWaypoint(
    val distanceM: Float,
    val x: Float,
    val width: Float,
    val bankHeight: Float,
)

data class RiverZone(
    val startM: Float,
    val endM: Float,
    val type: ZoneType,
    val label: String,
    val dragDelta: Int,
)

data class WaterwayLandmark(
    val name: String,
    val distanceM: Float,
    val side: Int,
    val lateralOffset: Float,
    val type: LandmarkType,
    val modelPath: String? = null,
    val scale: Float = 1f,
    val yawDeg: Float = 0f,
    val color: ColorRgb = ColorRgb(0.7f, 0.7f, 0.7f),
    val announce: Boolean = true,
)

data class SceneryConfig(
    val treeDensity: Float = 0.8f,
    val treeStyle: TreeStyle = TreeStyle.Pine,
    val rockDensity: Float = 0.7f,
    val lanternSpacingM: Float = 0f,
)

/**
 * A complete, self-contained waterway course loaded from either a bundled
 * asset pack or a user-installed `.waterway` pack.
 */
data class WaterwayPack(
    val id: String,
    val name: String,
    val subtitle: String,
    val author: String,
    val version: String,
    val category: WaterwayCategory,
    val difficulty: String,
    val lengthMeters: Float,
    val description: String,
    val sky: SkyPalette,
    val water: WaterConfig,
    val terrain: TerrainPalette,
    val waypoints: List<RiverWaypoint>,
    val zones: List<RiverZone>,
    val landmarks: List<WaterwayLandmark>,
    val scenery: SceneryConfig,
    val source: WaterwaySource = WaterwaySource.Bundled,
    /** Asset prefix (e.g. `waterways/norwegian-fjords`) or filesystem directory path. */
    val rootLocation: String = "",
)
