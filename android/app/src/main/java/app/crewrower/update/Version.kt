package app.crewrower.update

/**
 * Date-based version parsing matching `app/build.gradle.kts` (`2026.12.30`, `2026.12.30.2`,
 * `2026.12.30-beta.1`, `2026.12.30.2-dev`).
 */
object Version {
    private val PATTERN =
        Regex("""^v?(\d{4})\.(\d{1,2})\.(\d{1,2})(?:\.(\d))?(?:-(dev|(?:alpha|beta|rc)\.(\d{1,2})))?$""")

    fun code(name: String): Int? {
        val match = PATTERN.matchEntire(name.trim()) ?: return null
        val (year, month, day, sameDay, suffix, pre) = match.destructured
        val preRelease = when {
            suffix == "dev" -> 0
            suffix.isEmpty() -> 99
            else -> pre.toInt().coerceIn(1, 98)
        }
        val date = (year.toInt() - 2000) * 10_000 + month.toInt() * 100 + day.toInt()
        return date * 1_000 + (sameDay.toIntOrNull() ?: 1) * 100 + preRelease
    }

    fun isNewer(candidate: String, current: String): Boolean {
        val a = code(candidate) ?: return false
        val b = code(current) ?: return true
        return a > b
    }
}
