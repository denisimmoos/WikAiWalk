package app.wikaiwalk.core.share

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.photo.FakePhotoGallery
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.photo.SoundFiles
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.core.places.YourPlaces
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.MemoryTextStore
import java.nio.file.Files
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class BackupsTest {
    private val store = MemoryTextStore()
    private val folder = FakeBackupFolder()
    private val cipher = KeyCipher(MemoryKeySource())
    private var time = Instant.parse("2026-12-26T03:00:00Z")
    private val clock = WallClock { time.toEpochMilli() }
    private val sharing = Sharing(SettingsKeeper(store) { "en" }, KeyKeeper(store, cipher), YourPlaces(store, clock), HeardPlaces(store), OwnNames(store))
    private val gallery = FakePhotoGallery()
    private val photos = Photos(store)
    private val saved = PhotoBackup(store, photos, gallery, SoundFiles(Files.createTempDirectory("sounds").toFile()))
    private fun backups() = Backups(store, cipher, sharing, saved, clock, { ZoneOffset.UTC }) { folder }
    private val backups = backups().apply {
        assertTrue(setPassword("walk2026"))
        change { copy(isDaily = true, folder = "x", keep = 3) }
    }

    private fun oneDay() {
        time = time.plusSeconds(86_400)
    }

    @Test
    fun `every day there is a new one, and only the oldest daily ones go`() {
        folder.files["holiday.jpg"] = "mine"
        folder.files["WikAiWalk daily notes.json.wikaiw"] = "mine too"
        assertEquals(null, backups.backUp(isDaily = false))
        repeat(5) {
            oneDay()
            assertEquals(null, backups.backUp(isDaily = true))
        }
        assertEquals(
            listOf(
                "WikAiWalk backup 2026-12-26 03-00-00.json.wikaiw", "WikAiWalk daily 2026-12-29 03-00-00.json.wikaiw",
                "WikAiWalk daily 2026-12-30 03-00-00.json.wikaiw", "WikAiWalk daily 2026-12-31 03-00-00.json.wikaiw",
                "WikAiWalk daily notes.json.wikaiw", "holiday.jpg",
            ),
            folder.files.keys.toList(),
        )
        val last = folder.files.getValue("WikAiWalk daily 2026-12-31 03-00-00.json.wikaiw")
        assertIs<Shared.Everything>(assertIs<FileResult.Read>(SharedFile.read(last, "walk2026")).content)
        assertEquals(time.toEpochMilli(), backups().plan.value.lastMillis)
    }

    @Test
    fun `two apps in one folder never delete what the other has saved`() {
        val other = Backups(MemoryTextStore(), cipher, sharing, saved, clock, { ZoneOffset.UTC }, appName = "WikAiWalk-test") { folder }
        other.setPassword("walk2026")
        other.change { copy(isDaily = true, folder = "x", keep = 1) }
        repeat(3) {
            oneDay()
            assertEquals(null, backups.backUp(isDaily = true))
            assertEquals(null, other.backUp(isDaily = true))
        }
        assertEquals(3, folder.files.keys.count { it.startsWith("WikAiWalk daily ") })
        assertEquals(listOf("WikAiWalk-test daily 2026-12-29 03-00-00.json.wikaiw"), folder.files.keys.filter { it.startsWith("WikAiWalk-test") })
    }

    @Test
    fun `the daily job leaves out what is already done`() {
        backups.backUp(isDaily = false)
        assertEquals(null, backups.backUpIfDue())
        assertEquals(1, folder.files.size)
        oneDay()
        backups.backUpIfDue()
        assertEquals(2, folder.files.size)
        folder.isFull = true
        oneDay()
        assertEquals(BackupProblem.NotWritten, backups.backUpIfDue())
        folder.isFull = false
        backups.backUpIfDue()
        assertEquals(3, folder.files.size, "again at once after a failure")
        oneDay()
        backups.change { copy(isDaily = false) }
        assertEquals(null, backups.backUpIfDue())
        assertEquals(3, folder.files.size)
    }

    @Test
    fun `when a backup fails, the old ones stay and the reason is known, also after a restart`() {
        backups.backUp(isDaily = true)
        backups.change { copy(keep = 1) }
        val before = folder.files.toMap()
        oneDay()
        folder.isFull = true
        assertEquals(BackupProblem.NotWritten, backups.backUp(isDaily = true))
        assertEquals(before, folder.files.toMap())
        folder.isThere = false
        assertEquals(BackupProblem.NoFolder, backups.backUp(isDaily = true))
        assertEquals(BackupProblem.NoFolder, backups().plan.value.problem)
        folder.isThere = true
        folder.isFull = false
        assertEquals(null, backups.backUp(isDaily = true))
        assertEquals(null, backups.plan.value.problem)
        assertEquals(1, folder.files.size)
    }

    @Test
    fun `the password is never saved in the clear, and without one there is no backup`() {
        assertFalse("walk2026" in assertNotNull(store.read(Backups.FILE)))
        backups.change { copy(password = null) }
        assertEquals(BackupProblem.NoPassword, backups.backUp(isDaily = true))
        assertTrue(folder.files.isEmpty())
    }
}
