package app.crewrower.waterway

import org.json.JSONArray
import org.json.JSONObject

/**
 * Parses and validates `waterway.json` (schemaVersion 1) for both bundled and
 * user-imported community Waterway Packs.
 */
object WaterwayParser {
    const val SUPPORTED_SCHEMA_VERSION = 1
    private val ID_REGEX = Regex("^[a-z0-9][a-z0-9-]{1,48}$")

    fun parse(
        jsonText: String,
        source: WaterwaySource = WaterwaySource.Bundled,
        rootLocation: String = "",
    ): WaterwayPack {
        val root = JSONObject(jsonText)
        val schemaVersion = root.optInt("schemaVersion", -1)
        require(schemaVersion == SUPPORTED_SCHEMA_VERSION) {
            "Unsupported waterway schemaVersion: $schemaVersion (expected $SUPPORTED_SCHEMA_VERSION)"
        }

        val id = root.getString("id").trim()
        require(ID_REGEX.matches(id)) {
            "Invalid waterway id '$id'. Use lowercase letters, numbers, and hyphens."
        }
        val name = root.getString("name").trim()
        require(name.isNotEmpty()) { "Waterway name cannot be empty" }

        val lengthMeters = root.getDouble("lengthMeters").toFloat()
        require(lengthMeters in 200f..100_000f) {
            "lengthMeters must be between 200 and 100,000 (was $lengthMeters)"
        }

        val category = when (root.optString("category", "custom").lowercase()) {
            "real" -> WaterwayCategory.Real
            "fantasy" -> WaterwayCategory.Fantasy
            else -> WaterwayCategory.Custom
        }

        val skyObj = root.getJSONObject("sky")
        val sky = SkyPalette(
            zenith = ColorRgb.fromHex(skyObj.getString("zenith")),
            horizon = ColorRgb.fromHex(skyObj.getString("horizon")),
            fog = ColorRgb.fromHex(skyObj.optString("fog", skyObj.getString("horizon"))),
            sun = ColorRgb.fromHex(skyObj.optString("sun", "#FFF6DC")),
            fogDensity = skyObj.optDouble("fogDensity", 0.0045).toFloat().coerceIn(0.0005f, 0.03f),
        )

        val waterObj = root.getJSONObject("water")
        val water = WaterConfig(
            shallow = ColorRgb.fromHex(waterObj.getString("shallow")),
            deep = ColorRgb.fromHex(waterObj.getString("deep")),
            foam = ColorRgb.fromHex(waterObj.optString("foam", "#EAF9FF")),
            flowSpeed = waterObj.optDouble("flowSpeed", 1.3).toFloat().coerceIn(0.2f, 5f),
            waveHeight = waterObj.optDouble("waveHeight", 0.18).toFloat().coerceIn(0.02f, 1.0f),
        )

        val terrainObj = root.getJSONObject("terrain")
        val terrain = TerrainPalette(
            bankLow = ColorRgb.fromHex(terrainObj.getString("bankLow")),
            bankMid = ColorRgb.fromHex(terrainObj.getString("bankMid")),
            bankHigh = ColorRgb.fromHex(terrainObj.getString("bankHigh")),
            snowCap = ColorRgb.fromHex(terrainObj.optString("snowCap", "#EEF5FA")),
            roughness = terrainObj.optDouble("roughness", 1.0).toFloat().coerceIn(0.2f, 2.5f),
        )

        val waypoints = parseWaypoints(root.getJSONArray("waypoints"))
        require(waypoints.size >= 2) { "Waterway must have at least 2 waypoints" }
        for (i in 1 until waypoints.size) {
            require(waypoints[i].distanceM > waypoints[i - 1].distanceM) {
                "Waypoints must have strictly increasing distanceM"
            }
        }

        val zones = root.optJSONArray("zones")?.let(::parseZones).orEmpty()
        val landmarks = root.optJSONArray("landmarks")?.let(::parseLandmarks).orEmpty()
        val scenery = root.optJSONObject("scenery")?.let(::parseScenery) ?: SceneryConfig()

        return WaterwayPack(
            id = id,
            name = name,
            subtitle = root.optString("subtitle", "").trim(),
            author = root.optString("author", "Community").trim().ifEmpty { "Community" },
            version = root.optString("version", "1.0.0").trim(),
            category = category,
            difficulty = root.optString("difficulty", "moderate").trim(),
            lengthMeters = lengthMeters,
            description = root.optString("description", "").trim(),
            sky = sky,
            water = water,
            terrain = terrain,
            waypoints = waypoints,
            zones = zones,
            landmarks = landmarks.sortedBy { it.distanceM },
            scenery = scenery,
            source = source,
            rootLocation = rootLocation,
        )
    }

    private fun parseWaypoints(arr: JSONArray): List<RiverWaypoint> =
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            RiverWaypoint(
                distanceM = o.getDouble("distanceM").toFloat(),
                x = o.getDouble("x").toFloat(),
                width = o.optDouble("width", 32.0).toFloat().coerceIn(12f, 120f),
                bankHeight = o.optDouble("bankHeight", 32.0).toFloat().coerceIn(6f, 120f),
            )
        }

    private fun parseZones(arr: JSONArray): List<RiverZone> =
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val type = when (o.optString("type", "calm").lowercase()) {
                "rapids" -> ZoneType.Rapids
                "headwind" -> ZoneType.Headwind
                "tailwind" -> ZoneType.Tailwind
                "sprint" -> ZoneType.Sprint
                else -> ZoneType.Calm
            }
            RiverZone(
                startM = o.getDouble("startM").toFloat(),
                endM = o.getDouble("endM").toFloat(),
                type = type,
                label = o.optString("label", type.defaultLabel).trim().ifEmpty { type.defaultLabel },
                dragDelta = o.optInt("dragDelta", 0).coerceIn(-40, 50),
            )
        }.sortedBy { it.startM }

    private fun parseLandmarks(arr: JSONArray): List<WaterwayLandmark> =
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val rawModel = o.optString("model", "").trim().takeIf { it.isNotEmpty() }
            if (rawModel != null) {
                require(!rawModel.contains("..") && !rawModel.startsWith("/") && rawModel.endsWith(".glb", true)) {
                    "Landmark model must be a relative .glb path inside the pack (was '$rawModel')"
                }
            }
            val type = when (o.optString("type", "boulder").lowercase()) {
                "waterfall" -> LandmarkType.Waterfall
                "stone_monument" -> LandmarkType.StoneMonument
                "stone_arch" -> LandmarkType.StoneArch
                "castle_tower" -> LandmarkType.CastleTower
                "mountain_peak" -> LandmarkType.MountainPeak
                "lantern" -> LandmarkType.Lantern
                "dock" -> LandmarkType.Dock
                "buoy" -> LandmarkType.Buoy
                "custom_glb" -> LandmarkType.CustomGlb
                else -> if (rawModel != null) LandmarkType.CustomGlb else LandmarkType.Boulder
            }
            WaterwayLandmark(
                name = o.getString("name").trim(),
                distanceM = o.getDouble("distanceM").toFloat(),
                side = o.optInt("side", 1).coerceIn(-1, 1),
                lateralOffset = o.optDouble("lateralOffset", 4.0).toFloat(),
                type = type,
                modelPath = rawModel,
                scale = o.optDouble("scale", 1.0).toFloat().coerceIn(0.2f, 10f),
                yawDeg = o.optDouble("yawDeg", 0.0).toFloat(),
                color = ColorRgb.fromHex(o.optString("color", "#A0ABB5")),
                announce = o.optBoolean("announce", true),
            )
        }

    private fun parseScenery(o: JSONObject): SceneryConfig {
        val style = when (o.optString("treeStyle", "pine").lowercase()) {
            "birch" -> TreeStyle.Birch
            "mixed" -> TreeStyle.Mixed
            else -> TreeStyle.Pine
        }
        return SceneryConfig(
            treeDensity = o.optDouble("treeDensity", 0.8).toFloat().coerceIn(0f, 2f),
            treeStyle = style,
            rockDensity = o.optDouble("rockDensity", 0.7).toFloat().coerceIn(0f, 2f),
            lanternSpacingM = o.optDouble("lanternSpacingM", 0.0).toFloat().coerceIn(0f, 1000f),
        )
    }
}
