package org.curodav.captures.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LogicTest {
    private fun media(id: Long, bucket: String = "cam", taken: Long = id, video: Boolean = false, size: Long = 100) =
        LocalMedia(id, "content://media/$id", "IMG_$id.jpg", "Camera", bucket, size, 1000, taken, video)

    @Test fun daysReadLikeSpeech() {
        val today = LocalDate.of(2026, 12, 9)
        assertEquals("Today", Logic.dayLabel("2026-12-09", today))
        assertEquals("Yesterday", Logic.dayLabel("2026-12-08", today))
        assertEquals("Saturday 5 December", Logic.dayLabel("2026-12-05", today))
        assertEquals("Monday 1 December 2025", Logic.dayLabel("2025-12-01", today))
        assertEquals("not a day", Logic.dayLabel("not a day", today))
    }

    @Test fun monthsAndLengths() {
        assertEquals("December 2026", Logic.monthLabel("2026-12"))
        assertEquals("March 2025", Logic.monthLabel("2025-03-14"))
        assertEquals("0:12", Logic.duration(12.4))
        assertEquals("1:02:03", Logic.duration(3723.0))
        assertEquals("3.5 MB", Logic.size(3_670_016))
        assertEquals("820 KB", Logic.size(820 * 1024))
    }

    @Test fun groupsRunsOfTheSameDay() {
        val groups = Logic.byDay(listOf("a" to "2026-12-09", "b" to "2026-12-09", "c" to "2026-12-08")) { it.second }
        assertEquals(listOf("2026-12-09", "2026-12-08"), groups.map { it.first })
        assertEquals(2, groups[0].second.size)
    }

    @Test fun backupSendsOnlyChosenUnknownItemsOldestFirst() {
        val items = listOf(media(3, taken = 30), media(1, taken = 10), media(2, "shots", taken = 20), media(4, taken = 40, video = true))
        val hashes = mapOf(items[0].hashKey to "h3", items[1].hashKey to "h1")
        val waiting = Logic.waiting(items, setOf("cam"), videos = false, hashes = hashes, onServer = setOf("h1"))
        assertEquals(listOf(3L), waiting.map { it.id })
        val withVideos = Logic.waiting(items, setOf("cam"), videos = true, hashes = hashes, onServer = setOf("h1"))
        assertEquals(listOf(3L, 4L), withVideos.map { it.id }) // 4 is not hashed yet, so it counts as waiting
    }

    @Test fun onlyWhatTheServerHoldsAndIsOldCanBeFreed() {
        val day = 86_400_000L
        val now = 100 * day
        val old = media(1, taken = now - 40 * day); val recent = media(2, taken = now - 2 * day); val notSent = media(3, taken = now - 50 * day)
        val hashes = mapOf(old.hashKey to "a", recent.hashKey to "b", notSent.hashKey to "c")
        val free = Logic.freeable(listOf(old, recent, notSent), hashes, setOf("a", "b"), now)
        assertEquals(listOf(1L), free.map { it.id })
        assertTrue(Logic.backedUp(old, hashes, setOf("a")))
        assertFalse(Logic.backedUp(notSent, hashes, setOf("a")))
    }

    @Test fun chunksCoverTheRestOfTheFile() {
        assertEquals(listOf(0L to 4, 4L to 4, 8L to 2), Logic.chunks(10, 0, 4))
        assertEquals(listOf(6L to 4), Logic.chunks(10, 6, 4))
        assertEquals(emptyList<Pair<Long, Int>>(), Logic.chunks(10, 10, 4))
    }

    @Test fun cameraFoldersAreTheDefault() {
        val folders = listOf(LocalFolder("1", "Camera", 10, 0), LocalFolder("2", "Screenshots", 5, 0), LocalFolder("3", "WhatsApp Images", 3, 0))
        assertEquals(setOf("1"), Logic.defaultFolders(folders))
    }

    @Test fun chipsNameTheirFilters() {
        assertEquals("Videos", Logic.filterLabel("kind", "video"))
        assertEquals("Camera", Logic.filterLabel("folder", "Phone/Camera"))
        assertEquals("Holidays", Logic.filterLabel("album", "u1") { if (it == "u1") "Holidays" else it })
        assertEquals(mapOf("place" to "Rome"), Logic.cleanFilters(mapOf("place" to "Rome", "q" to " ")))
    }

    @Test fun denseGridsGroupByMonth() {
        val today = LocalDate.of(2026, 12, 9)
        assertEquals("2026-12-05", Logic.groupKey("2026-12-05", 6))
        assertEquals("2026-12", Logic.groupKey("2026-12-05", 7))
        assertEquals("December 2026", Logic.groupLabel(Logic.groupKey("2026-12-05", 10), today))
        assertEquals("Saturday 5 December", Logic.groupLabel(Logic.groupKey("2026-12-05", 4), today))
    }

    @Test fun gridButtonCyclesThreeFiveEight() {
        assertEquals(5, Logic.nextDensity(3))
        assertEquals(5, Logic.nextDensity(4))
        assertEquals(8, Logic.nextDensity(5))
        assertEquals(3, Logic.nextDensity(8))
        assertEquals(3, Logic.nextDensity(10))
        assertEquals(3, Logic.nextDensity(2))
    }

    @Test fun folderSwitchStartsFromTheCameraFolders() {
        assertEquals(setOf("cam", "dl"), Logic.syncFolder(null, setOf("cam"), "dl", true))
        assertEquals(emptySet<String>(), Logic.syncFolder(null, setOf("cam"), "cam", false))
        assertEquals(setOf("dl"), Logic.syncFolder(setOf("dl"), setOf("cam"), "dl", true))
    }

    @Test fun uploadListSurvivesTheTripToDisk() {
        val items = listOf(Logic.Upload("content://media/external/images/media/5", "5:100:1000"), Logic.Upload("file:///data/x/a b.jpg"))
        assertEquals(items, Logic.parseUploads(Logic.uploadLines(items)))
        assertEquals(listOf(Logic.Upload("content://a")), Logic.parseUploads("content://a\n\ncontent://a\t\n"))
    }

    @Test fun rawFilesAreKnownByNameOrType() {
        assertTrue(Logic.isRaw("IMG_1.CR3"))
        assertTrue(Logic.isRaw("x.bin", "image/x-canon-cr2"))
        assertTrue(Logic.isRaw("x", "image/x-adobe-dng"))
        assertFalse(Logic.isRaw("IMG_1.jpg", "image/jpeg"))
        assertTrue(media(1).copy(name = "DSC_1.nef").raw)
    }

    @Test fun anEditIsTheSameItemWithAnotherHash() {
        val sent = mapOf("7" to Sent("aaa", "uid-7"))
        assertEquals("uid-7", Logic.editOf(7, "bbb", sent))
        assertEquals(null, Logic.editOf(7, "aaa", sent))
        assertEquals(null, Logic.editOf(8, "bbb", sent))
    }

    @Test fun onlyConfirmedUnchangedCopiesMayBeRemoved() {
        val a = media(1); val b = media(2); val c = media(3); val d = media(4)
        val stored = mapOf(a.hashKey to "ha", b.hashKey to "hb", c.hashKey to "hc", d.hashKey to "hd")
        // b changed since backup, c is not confirmed by the server, d could not be read again.
        val fresh = mapOf(a.hashKey to "ha", b.hashKey to "hb2", c.hashKey to "hc")
        assertEquals(listOf(a), Logic.confirmedRemovable(listOf(a, b, c, d), stored, fresh, setOf("ha", "hb", "hb2", "hd")))
        val day = 86_400_000L
        val recent = media(5, taken = 100 * day - 10 * day)
        val old = media(6, taken = 0)
        val hashes = mapOf(recent.hashKey to "r", old.hashKey to "o")
        assertEquals(listOf(old), Logic.freeable(listOf(recent, old), hashes, setOf("r", "o"), now = 100 * day, keepDays = 30))
        assertTrue(Logic.removeText(2, 2048, 90).contains("last 90 days"))
    }

    @Test fun scrubberGivesEachMonthItsShare() {
        val months = listOf("2026-12" to 10, "2026-11" to 30, "2025-06" to 60)
        assertEquals("2026-12", Logic.monthAt(months, 0f))
        assertEquals("2026-12", Logic.monthAt(months, 0.1f))
        assertEquals("2026-11", Logic.monthAt(months, 0.3f))
        assertEquals("2025-06", Logic.monthAt(months, 1f))
        assertEquals(0f, Logic.monthFraction(months, "2026-12"))
        assertEquals(0.4f, Logic.monthFraction(months, "2025-06"))
        assertEquals("2025-06-01", Logic.monthStart("2025-06"))
        assertEquals("", Logic.monthAt(emptyList(), 0.5f))
    }

    @Test fun dateShiftsReadAndParse() {
        assertEquals(-90, Logic.shiftMinutes("1", "30", earlier = true))
        assertEquals(45, Logic.shiftMinutes("", "45", earlier = false))
        assertEquals(null, Logic.shiftMinutes("0", "0", earlier = false))
        assertEquals(null, Logic.shiftMinutes("x", "1", earlier = false))
        assertEquals("3 moved 1 h 30 min earlier", Logic.shiftLabel(3, -90))
        assertEquals("Moved 45 min later", Logic.shiftLabel(1, 45))
    }

    @Test fun autoAlbumRulesAreCleanAndReadable() {
        assertEquals(mapOf("year" to "2025"), Logic.cleanRules(mapOf("year" to "2025", "place" to "", "match" to "any", "favourite" to "false")))
        assertEquals(mapOf("year" to "2025", "kind" to "video", "match" to "any"), Logic.cleanRules(mapOf("year" to "2025", "kind" to "video", "match" to "any")))
        assertEquals("2025, videos", Logic.rulesLine(mapOf("year" to "2025", "kind" to "video")))
        assertEquals("Rome or favourites", Logic.rulesLine(mapOf("place" to "Rome", "favourite" to "true", "match" to "any")))
        assertEquals("No rules yet: it gathers nothing", Logic.rulesLine(emptyMap()))
    }

    @Test fun onThisDayLooksInEarlierYearsThatHaveTheMonth() {
        val today = LocalDate.of(2026, 12, 9)
        assertEquals(listOf("2024-12-09", "2021-12-09"), Logic.onThisDay(listOf("2026-12", "2024-12", "2023-11", "2021-12"), today))
        assertEquals(listOf("2024-02-29"), Logic.onThisDay(listOf("2024-02", "2023-02"), LocalDate.of(2028, 2, 29)))
        assertEquals("2 years ago", Logic.yearsAgo("2024-12-09", today))
        assertEquals("1 year ago", Logic.yearsAgo("2025-12-09", today))
    }

    @Test fun reviewCountsTheYear() {
        fun c(uid: String, day: String, video: Boolean = false, place: String = "", camera: String = "", fav: Boolean = false, seconds: Double = 0.0) =
            org.curodav.sdk.Capture(uid, if (video) "video" else "photo", duration = seconds, taken_day = day, place = place, camera = camera, favourite = fav)
        val items = listOf(c("a", "2026-07-01", place = "Rome", camera = "Pixel"), c("b", "2026-07-01", place = "Rome", camera = "Pixel", fav = true),
            c("c", "2026-07-02", video = true, seconds = 30.0, place = "Cluj"), c("d", "2026-03-05", camera = "EOS"))
        val r = Logic.review(items)!!
        assertEquals(3, r.photos); assertEquals(1, r.videos); assertEquals(30.0, r.videoSeconds, 0.0)
        assertEquals(3, r.days); assertEquals(1, r.favourites)
        assertEquals(7 to 3, r.busiestMonth); assertEquals("Rome" to 2, r.topPlace); assertEquals("Pixel" to 2, r.topCamera)
        assertEquals("2026-07-01" to 2, r.busiestDay)
        assertEquals("The Keeper of Moments", r.persona)
        assertEquals(null, Logic.review(emptyList()))
    }
}
