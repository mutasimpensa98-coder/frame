package com.frameglass.data.logic

import com.frameglass.data.api.SearchKeys
import com.frameglass.data.api.TrashAction
import com.frameglass.data.api.TrashItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

private const val PRIMARY = "external_primary"
private val DAY = TimeUnit.DAYS.toMillis(1)
private val NOW = TimeUnit.DAYS.toMillis(20_000)

private fun video(id: Long, name: String, folder: String = "Movies/", size: Long = 100, expires: Long? = NOW + 30 * DAY, volume: String = PRIMARY) =
    TrashRow(volume, id, video = true, displayName = name, relativePath = folder, sizeBytes = size, expiresAtMs = expires)

private fun other(id: Long, name: String, folder: String = "Movies/", size: Long = 5, expires: Long? = NOW + 30 * DAY, volume: String = PRIMARY) =
    TrashRow(volume, id, video = false, displayName = name, relativePath = folder, sizeBytes = size, expiresAtMs = expires)

class TrashNamesTest {
    @Test
    fun androidsMarkIsCutFromTheName() {
        assertEquals("Name.mp4", TrashRules.cleanName(".trashed-1796706406-Name.mp4"))
        assertEquals("Name.mp4", TrashRules.cleanName(" .trashed-1796706406-Name.mp4"))
        assertEquals("Quiet Coast (2019).mkv", TrashRules.cleanName(".trashed-1796706406-Quiet Coast (2019).mkv"))
    }

    @Test
    fun aNameKeptAsItWasIsLeftAlone() {
        // The shape of a phone that moves trashed files to a folder of its own and keeps their names.
        assertEquals("Name.mp4", TrashRules.cleanName("Name.mp4"))
        assertEquals("فيلم الرحلة.mp4", TrashRules.cleanName("فيلم الرحلة.mp4"))
    }

    @Test
    fun onlyTheMarkAtTheStartIsCutAndOnlyOnce() {
        assertEquals("2024-trip.mp4", TrashRules.cleanName(".trashed-1796706406-2024-trip.mp4"))
        assertEquals(".trashed-1796706406-b.mp4", TrashRules.cleanName(".trashed-1796706400-.trashed-1796706406-b.mp4"))
        assertEquals("a.trashed-1796706406-b.mp4", TrashRules.cleanName("a.trashed-1796706406-b.mp4"))
        assertEquals(".trashed-soon-Name.mp4", TrashRules.cleanName(".trashed-soon-Name.mp4"))
        assertEquals(".trashed-Name.mp4", TrashRules.cleanName(".trashed-Name.mp4"))
    }

    @Test
    fun aMarkWithNothingAfterItIsNotAName() {
        assertEquals(".trashed-1796706406-", TrashRules.cleanName(".trashed-1796706406-"))
    }

    @Test
    fun theFolderIsReadFromTheRelativePath() {
        assertEquals("Movies/Trip", TrashRules.folderOf("Movies/Trip/"))
        assertEquals("", TrashRules.folderOf("/"))
        assertEquals("", TrashRules.folderOf(""))
        assertEquals("Trip", TrashRules.folderName("Movies/Trip"))
        assertEquals("", TrashRules.folderName(""))
    }

    @Test
    fun aTrashFolderOfThePhoneIsNotWhereTheVideoCameFrom() {
        assertEquals("Movies/Trip", TrashRules.folderOf(".trash-storage/Movies/Trip/"))
        assertEquals("Movies", TrashRules.folderOf("Movies/.Trash/"))
    }
}

class TrashContentsTest {
    @Test
    fun onlyVideosAreListedNewestDeletedFirst() {
        val contents = TrashRules.contents(
            listOf(
                video(1, ".trashed-1-Old.mkv", expires = NOW + 2 * DAY),
                video(2, ".trashed-2-New.mkv", expires = NOW + 29 * DAY),
                other(3, ".trashed-3-Photo.jpg"),
                video(4, ".trashed-4-Undated.mkv", expires = null),
            ),
        )
        assertEquals(listOf("New.mkv", "Old.mkv", "Undated.mkv"), contents.items.map { it.name })
        assertEquals(listOf("$PRIMARY:2", "$PRIMARY:1", "$PRIMARY:4"), contents.items.map { it.id })
        assertEquals(300, contents.totalBytes)
    }

    @Test
    fun aSubtitleTrashedWithItsVideoComesWithIt() {
        val contents = TrashRules.contents(
            listOf(
                video(1, ".trashed-9-Film.mkv", size = 1000),
                other(2, ".trashed-9-Film.srt", size = 7),
                other(3, ".trashed-9-Film.ar.srt", size = 9),
                other(4, ".trashed-9-Film 2.srt"),
                other(5, ".trashed-9-Film.nfo"),
            ),
        )
        val film = contents.items.single()
        assertEquals(listOf("Film.ar.srt", "Film.srt"), film.subtitles.map { it.name })
        assertEquals(1016, film.totalBytes)
        assertEquals(1016, contents.totalBytes)
    }

    @Test
    fun aSubtitleGoesToTheVideoWhoseNameFitsItLongest() {
        val contents = TrashRules.contents(
            listOf(
                video(1, ".trashed-9-Film.mkv"),
                video(2, ".trashed-9-Film.Part2.mkv"),
                other(3, ".trashed-9-Film.Part2.en.srt"),
            ),
        )
        val byName = contents.items.associateBy { it.name }
        assertTrue(byName.getValue("Film.mkv").subtitles.isEmpty())
        assertEquals(listOf("Film.Part2.en.srt"), byName.getValue("Film.Part2.mkv").subtitles.map { it.name })
    }

    @Test
    fun aSubtitleFromAnotherFolderDriveOrDeleteIsNotTaken() {
        val contents = TrashRules.contents(
            listOf(
                video(1, ".trashed-9-Film.mkv"),
                other(2, ".trashed-9-Film.srt", folder = "Movies/Other/"),
                other(3, ".trashed-9-Film.srt", volume = "1a2b-3c4d"),
                other(4, ".trashed-9-Film.srt", expires = NOW + 12 * DAY),
            ),
        )
        assertTrue(contents.items.single().subtitles.isEmpty())
    }

    @Test
    fun theSameFileIdOnTwoDrivesIsTwoRows() {
        val contents = TrashRules.contents(listOf(video(7, ".trashed-9-A.mkv"), video(7, ".trashed-9-B.mkv", volume = "1a2b-3c4d")))
        assertEquals(setOf("$PRIMARY:7", "1a2b-3c4d:7"), contents.items.map { it.id }.toSet())
    }

    @Test
    fun thePictureFrameKeepsIsShownForTheVideoItKnew() {
        val contents = TrashRules.contents(
            listOf(video(1, ".trashed-9-Known.mkv"), video(2, ".trashed-9-Stranger.mkv")),
            frames = mapOf("$PRIMARY:1" to "/frames/known.jpg"),
        )
        val byName = contents.items.associateBy { it.name }
        assertEquals("/frames/known.jpg", byName.getValue("Known.mkv").framePath)
        assertNull(byName.getValue("Stranger.mkv").framePath)
    }

    @Test
    fun anEmptyTrashIsAnEmptyPage() {
        val contents = TrashRules.contents(emptyList())
        assertTrue(contents.items.isEmpty())
        assertEquals(0, contents.totalBytes)
    }

    @Test
    fun daysLeftCountUpAndNeverBelowZero() {
        fun item(expires: Long?) = TrashItem("x", "a.mkv", "", 1, expires)
        assertEquals(30, item(NOW + 30 * DAY).daysLeft(NOW))
        assertEquals(1, item(NOW + TimeUnit.HOURS.toMillis(1)).daysLeft(NOW))
        assertEquals(2, item(NOW + DAY + 1).daysLeft(NOW))
        assertEquals(0, item(NOW - DAY).daysLeft(NOW))
        assertNull(item(null).daysLeft(NOW))
    }
}

class TrashPlanTest {
    private val rows = listOf(
        video(1, ".trashed-9-Film.mkv", size = 1000),
        other(2, ".trashed-9-Film.srt", size = 7),
        video(3, ".trashed-9-Clip.mp4", size = 50),
        video(4, ".trashed-9-Trip.mp4", size = 200),
    )
    private val items = TrashRules.contents(rows).items.associateBy { it.name }
    private val film = items.getValue("Film.mkv")
    private val clip = items.getValue("Clip.mp4")
    private val trip = items.getValue("Trip.mp4")

    @Test
    fun aPlanCountsExactlyWhatWasPicked() {
        val plan = TrashRules.plan(TrashAction.DELETE, listOf(film, clip))
        assertEquals(TrashAction.DELETE, plan.action)
        assertEquals(2, plan.fileCount)
        assertEquals(1, plan.subtitleCount)
        assertEquals(1057, plan.totalBytes)
        assertEquals(listOf("Film.mkv", "Clip.mp4"), plan.sampleNames)
        assertEquals(0, plan.nameTakenCount)
    }

    @Test
    fun aVideoPickedTwiceCountsOnce() {
        val plan = TrashRules.plan(TrashAction.RESTORE, listOf(clip, clip, trip))
        assertEquals(2, plan.fileCount)
        assertEquals(250, plan.totalBytes)
    }

    @Test
    fun anEmptyPickIsAnEmptyPlan() {
        val plan = TrashRules.plan(TrashAction.DELETE, emptyList())
        assertEquals(0, plan.fileCount)
        assertEquals(0, plan.totalBytes)
        assertTrue(plan.items.isEmpty())
    }

    @Test
    fun onlyTheFirstFewNamesAreShown() {
        val many = (1..9L).map { TrashItem("$PRIMARY:$it", "v$it.mkv", "", 1, null) }
        val plan = TrashRules.plan(TrashAction.DELETE, many)
        assertEquals(9, plan.fileCount)
        assertEquals(TrashRules.SAMPLE_NAMES, plan.sampleNames.size)
    }

    @Test
    fun aTakenNameMattersToARestoreOnly() {
        val taken = setOf(clip.id, "$PRIMARY:999")
        assertEquals(1, TrashRules.plan(TrashAction.RESTORE, listOf(film, clip), taken).nameTakenCount)
        assertEquals(0, TrashRules.plan(TrashAction.DELETE, listOf(film, clip), taken).nameTakenCount)
    }

    @Test
    fun aRunTouchesOnlyWhatIsStillTheFileTheOwnerSaw() {
        val plan = TrashRules.plan(TrashAction.DELETE, listOf(film, clip, trip))
        val now = listOf(
            video(1, ".trashed-9-Film.mkv", size = 1000),
            // The subtitle left the trash meanwhile, the clip's id now names another file, and the trip changed size.
            video(3, ".trashed-9-Another.mp4", size = 50),
            video(4, ".trashed-9-Trip.mp4", size = 201),
        )
        val (ok, refused) = TrashRules.checked(plan, now)
        assertEquals(listOf("Film.mkv"), ok.map { it.name })
        assertTrue(ok.single().subtitles.isEmpty())
        assertEquals(listOf("Clip.mp4", "Trip.mp4"), refused.map { it.name })
    }

    @Test
    fun aVideoThatLeftTheTrashIsRefused() {
        val plan = TrashRules.plan(TrashAction.RESTORE, listOf(clip))
        val (ok, refused) = TrashRules.checked(plan, emptyList())
        assertTrue(ok.isEmpty())
        assertEquals(listOf("Clip.mp4"), refused.map { it.name })
    }

    @Test
    fun anIdThatNowNamesAFileThatIsNotAVideoIsRefused() {
        val plan = TrashRules.plan(TrashAction.DELETE, listOf(clip))
        val (ok, refused) = TrashRules.checked(plan, listOf(other(3, ".trashed-9-Clip.mp4", size = 50)))
        assertTrue(ok.isEmpty())
        assertEquals(1, refused.size)
    }

    @Test
    fun aRestoreReportsNewNamesAndFreesNothing() {
        val plan = TrashRules.plan(TrashAction.RESTORE, listOf(film, clip, trip))
        val result = TrashRules.result(
            plan,
            listOf(
                TrashOutcome(film, done = true, newName = "Film.mkv"),
                TrashOutcome(clip, done = true, newName = "Clip (1).mp4"),
                TrashOutcome(trip, done = false),
            ),
            refused = emptyList(),
        )
        assertEquals(TrashAction.RESTORE, result.action)
        assertEquals(2, result.done)
        assertEquals(listOf("Clip.mp4" to "Clip (1).mp4"), result.renamed)
        assertEquals(listOf("Trip.mp4"), result.failed)
        assertEquals(0, result.freedBytes)
    }

    @Test
    fun aDeleteFreesOnlyWhatReallyWent() {
        val plan = TrashRules.plan(TrashAction.DELETE, listOf(film, clip, trip))
        val result = TrashRules.result(
            plan,
            listOf(TrashOutcome(film, done = true), TrashOutcome(clip, done = false)),
            refused = listOf(trip),
            freedSubtitles = 7,
        )
        assertEquals(1, result.done)
        assertEquals(1007, result.freedBytes)
        assertEquals(listOf("Clip.mp4", "Trip.mp4"), result.failed)
        assertTrue(result.renamed.isEmpty())
    }
}

class SearchKeysTest {
    @Test
    fun arabicFormsDigitsAndCaseReadAsOne() {
        assertEquals(SearchKeys.of("الإضاءة"), SearchKeys.of("الاضاءه"))
        assertEquals(SearchKeys.of("Android 15"), SearchKeys.of("android ١٥"))
        assertEquals("double tap", SearchKeys.of("Double-tap"))
    }
}
