package app.crewrower.progression

/**
 * Compact ghost timeline recorder & linear interpolator so every completed
 * family row becomes a live 3D ghost shell and Race Map marker on that waterway.
 */
class GhostRecorder {
    private val points = ArrayList<Pair<Int, Float>>(256)
    private var lastRecordedSec = -5

    fun reset() {
        points.clear()
        lastRecordedSec = -5
    }

    fun record(elapsedSec: Int, distanceMeters: Float) {
        if (points.isEmpty() || elapsedSec - lastRecordedSec >= 3) {
            points.add(elapsedSec to distanceMeters)
            lastRecordedSec = elapsedSec
        }
    }

    fun serialize(finalSec: Int, finalMeters: Float): String {
        if (points.isEmpty() || points.last().first != finalSec) {
            points.add(finalSec to finalMeters)
        }
        return points.joinToString(";") { (t, d) -> "$t:${"%.1f".format(java.util.Locale.US, d)}" }
    }

    companion object {
        fun parse(csv: String): List<Pair<Int, Float>> {
            if (csv.isBlank()) return emptyList()
            return csv.split(';').mapNotNull { token ->
                val parts = token.split(':')
                if (parts.size != 2) return@mapNotNull null
                val t = parts[0].toIntOrNull() ?: return@mapNotNull null
                val d = parts[1].toFloatOrNull() ?: return@mapNotNull null
                t to d
            }.sortedBy { it.first }
        }

        /** Interpolates a ghost's distance at [elapsedSec]; falls back to average pace if empty. */
        fun distanceAt(
            timeline: List<Pair<Int, Float>>,
            elapsedSec: Float,
            fallbackTotalMeters: Float,
            fallbackTotalSec: Int,
        ): Float {
            if (elapsedSec <= 0f) return 0f
            if (timeline.size >= 2) {
                if (elapsedSec >= timeline.last().first) return timeline.last().second
                for (i in 0 until timeline.lastIndex) {
                    val (t0, d0) = timeline[i]
                    val (t1, d1) = timeline[i + 1]
                    if (elapsedSec >= t0 && elapsedSec <= t1) {
                        val span = (t1 - t0).coerceAtLeast(1).toFloat()
                        val frac = ((elapsedSec - t0) / span).coerceIn(0f, 1f)
                        return d0 + (d1 - d0) * frac
                    }
                }
            }
            val speed = fallbackTotalMeters / fallbackTotalSec.coerceAtLeast(1).toFloat()
            return (speed * elapsedSec).coerceAtMost(fallbackTotalMeters)
        }
    }
}
