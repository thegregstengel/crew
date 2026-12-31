package app.crewrower.waterway

import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Smooth Catmull-Rom river spline sampled in world meters (distance along -Z,
 * lateral meander along X). Shared by both the 3D river renderer and the
 * Regatta Cockpit right-hand Race Map.
 */
class RiverSpline(private val pack: WaterwayPack) {
    private val pts = pack.waypoints

    data class Sample(
        val distanceM: Float,
        val x: Float,
        val z: Float,
        val tangentX: Float,
        val tangentZ: Float,
        val headingRad: Float,
        val width: Float,
        val bankHeight: Float,
    )

    data class UpcomingLandmark(
        val landmark: WaterwayLandmark,
        val distanceRemainingM: Float,
    )

    fun sampleAt(distanceM: Float): Sample {
        val d = distanceM.coerceIn(0f, pack.lengthMeters)
        val x = interpolateField(d) { it.x }
        val width = interpolateField(d) { it.width }
        val bankHeight = interpolateField(d) { it.bankHeight }

        val step = 1.5f
        val xAhead = interpolateField((d + step).coerceAtMost(pack.lengthMeters)) { it.x }
        val dx = xAhead - x
        val dz = -step
        val len = hypot(dx, dz).coerceAtLeast(0.0001f)
        val tx = dx / len
        val tz = dz / len
        val heading = atan2(dx, step)
        return Sample(
            distanceM = d,
            x = x,
            z = -d,
            tangentX = tx,
            tangentZ = tz,
            headingRad = heading,
            width = width,
            bankHeight = bankHeight,
        )
    }

    fun zoneAt(distanceM: Float): RiverZone? =
        pack.zones.firstOrNull { distanceM >= it.startM && distanceM <= it.endM }

    fun nextLandmarkAfter(distanceM: Float): UpcomingLandmark? {
        val lm = pack.landmarks.firstOrNull { it.announce && it.distanceM > distanceM + 5f } ?: return null
        return UpcomingLandmark(lm, (lm.distanceM - distanceM).coerceAtLeast(0f))
    }

    /** Normalized [0..1] polyline (x centered around 0.5, y = 0 start to 1 finish) for the Race Map. */
    fun normalizedPolyline(steps: Int = 64): List<Pair<Float, Float>> {
        val samples = List(steps) { i ->
            val t = i.toFloat() / (steps - 1)
            val d = t * pack.lengthMeters
            sampleAt(d).x to t
        }
        val maxAbsX = samples.maxOfOrNull { kotlin.math.abs(it.first) }?.coerceAtLeast(20f) ?: 20f
        return samples.map { (x, t) ->
            val nx = 0.5f + (x / (maxAbsX * 2.4f)).coerceIn(-0.42f, 0.42f)
            nx to t
        }
    }

    fun normalizedPointAt(distanceM: Float): Pair<Float, Float> {
        val maxAbsX = pts.maxOfOrNull { kotlin.math.abs(it.x) }?.coerceAtLeast(20f) ?: 20f
        val d = distanceM.coerceIn(0f, pack.lengthMeters)
        val s = sampleAt(d)
        val nx = 0.5f + (s.x / (maxAbsX * 2.4f)).coerceIn(-0.42f, 0.42f)
        val ny = (d / pack.lengthMeters).coerceIn(0f, 1f)
        return nx to ny
    }

    private fun interpolateField(distanceM: Float, selector: (RiverWaypoint) -> Float): Float {
        if (pts.size == 1) return selector(pts[0])
        if (distanceM <= pts.first().distanceM) return selector(pts.first())
        if (distanceM >= pts.last().distanceM) return selector(pts.last())

        var seg = 0
        for (i in 0 until pts.lastIndex) {
            if (distanceM >= pts[i].distanceM && distanceM <= pts[i + 1].distanceM) {
                seg = i
                break
            }
        }
        val p0 = selector(pts[(seg - 1).coerceAtLeast(0)])
        val p1 = selector(pts[seg])
        val p2 = selector(pts[seg + 1])
        val p3 = selector(pts[(seg + 2).coerceAtMost(pts.lastIndex)])
        val span = (pts[seg + 1].distanceM - pts[seg].distanceM).coerceAtLeast(0.001f)
        val t = ((distanceM - pts[seg].distanceM) / span).coerceIn(0f, 1f)
        return catmullRom(p0, p1, p2, p3, t)
    }

    private fun catmullRom(p0: Float, p1: Float, p2: Float, p3: Float, t: Float): Float {
        val t2 = t * t
        val t3 = t2 * t
        return 0.5f * (
            (2f * p1) +
                (-p0 + p2) * t +
                (2f * p0 - 5f * p1 + 4f * p2 - p3) * t2 +
                (-p0 + 3f * p1 - 3f * p2 + p3) * t3
            )
    }
}
