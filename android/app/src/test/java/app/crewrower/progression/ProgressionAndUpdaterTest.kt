package app.crewrower.progression

import app.crewrower.data.db.CheckInEntity
import app.crewrower.data.db.WorkoutEntity
import app.crewrower.update.UpdateChecker
import app.crewrower.update.UpdateChannel
import app.crewrower.update.Version
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class ProgressionAndUpdaterTest {

    @Test
    fun computesStreaksAndDailyWeeklyMonthlyChallenges() {
        val today = LocalDate.of(2026, 12, 30)
        val checkIns = listOf(
            CheckInEntity(1L, today.minusDays(2).toEpochDay()),
            CheckInEntity(1L, today.minusDays(1).toEpochDay()),
            CheckInEntity(1L, today.toEpochDay()),
        )
        val summary = ChallengeEngine.computeCheckIns(checkIns, today)
        assertTrue(summary.checkedInToday)
        assertEquals(3, summary.currentStreakDays)
        assertEquals(3, summary.longestStreakDays)

        val nowMs = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() + 3600_000L
        val workout = WorkoutEntity(
            profileId = 1L,
            waterwayId = "norwegian-fjords",
            waterwayName = "Norwegian Fjords",
            distanceMeters = 3000f,
            elapsedSec = 710,
            avgWatts = 205f,
            peakWatts = 290f,
            avgSplitSecPer500 = 118f,
            avgSpm = 25f,
            calories = 180f,
            strokes = 280,
            finishedCourse = true,
            beatGhostCount = 2,
            completedAtMs = nowMs,
        )
        val challenges = ChallengeEngine.evaluateChallenges(listOf(workout), listOf(workout), today, ZoneOffset.UTC)
        assertTrue(challenges.any { it.cadence == ChallengeCadence.Daily && it.completed })
        assertTrue(challenges.any { it.cadence == ChallengeCadence.Weekly && it.isHousehold })
        assertTrue(challenges.any { it.cadence == ChallengeCadence.Monthly })

        val stats = PlayerStatsSummary.from(listOf(workout), 3, 3, 3)
        assertTrue(CosmeticsCatalog.boatById("nordic_oak").isUnlocked(stats))
        assertTrue(CosmeticsCatalog.boatById("inferno_sprint").isUnlocked(stats))
        val earned = TrophyCatalog.newlyEarned(stats, emptySet()).map { it.id }.toSet()
        assertTrue("first_catch" in earned)
        assertTrue("fjord_conqueror" in earned)
        assertTrue("sub_200" in earned)
        assertTrue("power_surge" in earned)
    }

    @Test
    fun ghostRecorderSerializesAndInterpolates() {
        val rec = GhostRecorder()
        rec.record(0, 0f)
        rec.record(10, 40f)
        rec.record(20, 90f)
        val csv = rec.serialize(20, 90f)
        val timeline = GhostRecorder.parse(csv)
        assertEquals(65f, GhostRecorder.distanceAt(timeline, 15f, 90f, 20), 0.5f)
    }

    @Test
    fun versionOrderingAndReleasePicking() {
        assertTrue(Version.isNewer("2026.12.30", "2026.12.30-beta.1"))
        assertTrue(Version.isNewer("2026.12.30.2", "2026.12.30"))
        assertFalse(Version.isNewer("2026.12.30.2-dev", "2026.12.30.2"))

        val sha = "a".repeat(64)
        val json = """
            [
              {
                "tag_name": "v2026.12.31",
                "draft": false,
                "prerelease": false,
                "body": "First release",
                "assets": [
                  {
                    "name": "crew-2026.12.31.apk",
                    "size": 4500000,
                    "digest": "sha256:$sha",
                    "browser_download_url": "https://example.com/crew-2026.12.31.apk"
                  }
                ]
              }
            ]
        """.trimIndent()
        val rel = UpdateChecker.pick(json, UpdateChannel.Stable, "2026.12.30")
        assertNotNull(rel)
        assertEquals("2026.12.31", rel!!.version)
        assertEquals(sha, rel.sha256)
    }
}
