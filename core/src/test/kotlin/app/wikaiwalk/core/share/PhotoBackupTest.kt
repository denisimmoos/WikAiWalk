package app.wikaiwalk.core.share

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.KeyCipher
import app.wikaiwalk.core.ai.KeyKeeper
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.map.HeardPlaces
import app.wikaiwalk.core.photo.FakePhotoGallery
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.photo.Photos
import app.wikaiwalk.core.photo.Sound
import app.wikaiwalk.core.photo.SoundFiles
import app.wikaiwalk.core.photo.Spot
import app.wikaiwalk.core.photo.Thing
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.OwnNames
import app.wikaiwalk.core.places.YourPlaces
import app.wikaiwalk.core.settings.SettingsKeeper
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.core.wiki.Article
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json

class PhotoBackupTest {
    /** Everything that is on one phone. */
    private class Phone(val folder: FakeBackupFolder, val clock: WallClock) {
        val store = MemoryTextStore()
        val gallery = FakePhotoGallery()
        val photos = Photos(store)
        val sounds = SoundFiles(Files.createTempDirectory("sounds").toFile().apply { deleteOnExit() })
        val cipher = KeyCipher(MemoryKeySource())
        fun saved() = PhotoBackup(store, photos, gallery, sounds)
        val saved = saved()
        fun coming() = PhotoReturn(store, photos, gallery, saved, sounds)
        val coming = coming()
        val backups = Backups(
            store, cipher, Sharing(SettingsKeeper(store) { "en" }, KeyKeeper(store, cipher), YourPlaces(store, clock), HeardPlaces(store), OwnNames(store)),
            saved, clock, { ZoneOffset.UTC },
        ) { folder }

        init {
            assertTrue(backups.setPassword("walk2026"))
            backups.change { copy(folder = "x", keep = 2, includesPhotos = true) }
        }

        fun take(name: String, millis: Long, place: YourPlace? = null, size: Int = 1_000) = photos.add(
            listOf(NewPhoto(name, millis, isOwn = true, Spot(43.3, -1.9))), place,
        ).single().also { gallery.add(name, size) }

        fun record(address: String, text: String) = photos.giveSound(address, Sound(sounds.putBack("a.m4a") { it.write(text.toByteArray()); true }!!, 24, 7))

        fun heard(): List<String?> = photos.all.value.map { photo -> photo.sound?.let { sounds.of(it.file).readText() } }

        fun backUp(isDaily: Boolean = false, goesOn: () -> Boolean = { true }): BackupProblem? {
            backups.backUp(isDaily)
            backups.savePhotos(goesOn)
            return backups.plan.value.problem
        }

        /** As if the newest file was opened. */
        fun import(replacesAll: Boolean = false, password: String = "walk2026") {
            coming.expect(newest(password).photos, replacesAll)
            coming.lookIn("x")
            coming.bring(folder) { true }
        }

        fun newest(password: String = "walk2026") =
            assertIs<Shared.Everything>(assertIs<FileResult.Read>(SharedFile.read(folder.files.values.last(), password)).content)
    }

    private var time = 1_800_000_000_000
    private val folder = FakeBackupFolder()
    private val clock = WallClock { time }
    private val phone = Phone(folder, clock)
    private val inside get() = folder.photos!!
    private val mill = YourPlace(Article(9, "en", "Old mill", 43.3, -1.9, "https://x/9", 1))

    private fun oneDay() {
        time += 86_400_000
    }

    @Test
    fun `without the switch, no photo leaves the phone and none is listed`() {
        phone.backups.change { copy(includesPhotos = false) }
        phone.take("a", 1)
        assertEquals(null, phone.backUp())
        assertEquals(null, folder.photos)
        assertEquals(emptyList(), phone.newest().photos)
    }

    @Test
    fun `each photo is saved once, however many backups there are, and the last backup that lists it takes it along`() {
        phone.take("a", 1)
        phone.take("b", 2)
        assertEquals(null, phone.backUp(isDaily = true))
        assertEquals(2, inside.files.size)
        val gone = phone.take("c", 3)
        repeat(3) {
            oneDay()
            assertEquals(null, phone.backUp(isDaily = true))
        }
        assertEquals(3, inside.written)
        assertEquals(2, folder.files.size)
        phone.photos.remove(gone.id)
        oneDay()
        phone.backUp(isDaily = true)
        assertEquals(3, inside.files.size, "the backup of yesterday still lists it")
        oneDay()
        phone.backUp(isDaily = true)
        assertEquals(2, inside.files.size)
        // Another file in this folder is not ours.
        inside.files["holiday.photo"] = ByteArray(1)
        phone.photos.all.value.forEach { phone.photos.remove(it.id) }
        repeat(2) {
            oneDay()
            phone.backUp(isDaily = true)
        }
        assertEquals(setOf("holiday.photo"), inside.files.keys)
    }

    @Test
    fun `everything that is known about a photo comes back, also the weather`() {
        val spot = Spot(43.3, -1.9)
        val statue = Thing("Whale", "Sculpture, 1998", isNamedOnSign = true, about = "Made of steel.", article = mill.article, writer = "Claude")
        phone.photos.add(listOf(NewPhoto("a", 1, isOwn = true, spot, takenAt = Spot(43.31, -1.91))), mill)
        phone.photos.name(phone.photos.all.value.single().id, statue)
        phone.photos.giveWeather("a", Weather(500, 11.6, isNight = true))
        phone.gallery.add("a", 1_000)
        val before = phone.photos.all.value.single()
        assertEquals(null, phone.backUp())
        val other = Phone(folder, clock)
        other.import()
        val after = other.photos.all.value.single()
        assertEquals(before, after.copy(id = before.id, address = before.address))
        // Also after the next start of the app.
        assertEquals(after, Photos(other.store).all.value.single())
    }

    @Test
    fun `a photo that is still here gets its missing weather, but keeps its place and its own weather`() {
        val old = phone.take("a", 1, mill)
        phone.photos.giveWeather("a", Weather(500, 11.6))
        phone.backUp()
        val town = mill.copy(article = mill.article.copy(id = 10, title = "Town"))
        phone.photos.put(old.copy(place = town, weather = null))
        phone.import()
        phone.photos.all.value.single().run { assertEquals("Town" to 500, place?.article?.title to weather?.code) }
        phone.photos.giveWeather("a", Weather(800, 20.0))
        phone.import(replacesAll = true)
        phone.photos.all.value.single().run { assertEquals("Old mill" to 800, place?.article?.title to weather?.code) }
    }

    @Test
    fun `a list of an older version has no weather and still opens`() {
        val old = """{"photo":{"id":1,"address":"a","takenAtMillis":1,"isOwn":true,"spot":{"latitude":43.3,"longitude":-1.9}},"file":"f","key":"k","type":"image/jpeg"}"""
        assertEquals(null, Json.decodeFromString<SavedPhoto>(old).photo.weather)
    }

    @Test
    fun `nobody can read a photo without the backup, and a new password doesn't save them again`() {
        phone.take("a", 1)
        phone.backUp()
        val picture = phone.gallery.pictures.getValue("a")
        val file = inside.files.values.single()
        assertFalse(file.toList().windowed(20).any { it == picture.toList().subList(0, 20) })
        oneDay()
        phone.backups.setPassword("another1")
        phone.backUp()
        assertEquals(1, inside.written)
        assertIs<FileResult.WrongPassword>(SharedFile.read(folder.files.values.last(), "walk2026"))
        val other = Phone(folder, clock)
        other.import(password = "another1")
        assertEquals(1, other.photos.all.value.size)
    }

    @Test
    fun `what was interrupted goes on later, and half a file is written again`() {
        repeat(5) { phone.take("$it", it.toLong()) }
        var left = 2
        phone.backUp { left-- > 0 }
        assertEquals(2, inside.files.size)
        assertTrue(phone.backups.hasPhotosToSave)
        // The app was ended while it wrote the third one.
        val half = phone.newest().photos.first { it.file !in inside.files }.file
        inside.files[half] = ByteArray(3)
        phone.backups.savePhotos { true }
        assertEquals(5, inside.files.size)
        assertNotEquals(3, inside.files.getValue(half).size)
        assertEquals(5, inside.written)
        assertFalse(phone.backups.hasPhotosToSave)
        // All that is known survives a restart.
        assertFalse(phone.saved().isUnfinished("x"))
    }

    @Test
    fun `a full folder is a problem of the photos only, and is solved by itself when there is room`() {
        repeat(4) { phone.take("$it", it.toLong()) }
        folder.photos = FakePhotoFolder().apply { room = 1 }
        assertEquals(BackupProblem.PhotosNotSaved, phone.backUp())
        assertEquals(1, folder.files.size)
        inside.room = 10
        phone.backups.savePhotos { true }
        assertEquals(null, phone.backups.plan.value.problem)
        assertEquals(4, inside.files.size)
    }

    @Test
    fun `a photo that is gone from the phone is left out, but not when it was saved before`() {
        phone.take("a", 1)
        phone.backUp()
        phone.gallery.pictures.clear()
        phone.photos.add(listOf(NewPhoto("b", 2, isOwn = true)), null)
        oneDay()
        assertEquals(null, phone.backUp())
        assertEquals(listOf("a"), phone.newest().photos.map { it.photo.address })
    }

    @Test
    fun `a photo that was deleted in the folder is saved again`() {
        phone.take("a", 1)
        phone.backUp()
        inside.files.clear()
        oneDay()
        phone.backUp()
        assertEquals(1, inside.files.size)
    }

    @Test
    fun `another size saves all again, and the smaller ones go with their last backup`() {
        phone.take("a.heic", 1)
        phone.backUp(isDaily = true)
        val small = inside.files.keys.single()
        assertEquals("image/jpeg", phone.newest().photos.single().type)
        phone.backups.change { copy(hasSmallerPhotos = false) }
        repeat(2) {
            oneDay()
            phone.backUp(isDaily = true)
        }
        assertEquals("image/heic", phone.newest().photos.single().type)
        assertEquals(1, inside.files.size)
        assertNotEquals(small, inside.files.keys.single())
    }

    @Test
    fun `on a new phone, every photo has its place again, and the next backup needs no new files`() {
        phone.backups.change { copy(hasSmallerPhotos = false) }
        phone.take("a", 1, mill, size = 2_500_000)
        phone.take("b", 2)
        phone.photos.name(phone.photos.all.value.first { it.address == "b" }.id, Thing("Blue chair"))
        phone.backUp()
        val other = Phone(folder, clock)
        val before = other.take("mine", 9)
        other.import(replacesAll = true)
        val (mine, chair, atMill) = other.photos.all.value
        assertEquals(before, mine, "nobody loses a photo, not even with a full import")
        assertEquals("Blue chair", chair.thing?.name)
        assertEquals("Old mill", atMill.place?.article?.title)
        assertContentEquals(phone.gallery.pictures["a"], other.gallery.pictures[atMill.address])
        assertEquals(3, other.photos.all.value.map { it.id }.toSet().size)
        assertEquals(ComingPhotos(total = 2, folder = "x"), other.coming.state.value)
        assertEquals(2, other.coming().state.value.back)

        oneDay()
        other.backUp()
        assertEquals(3, inside.written, "only the new phone's own one")
        assertEquals(3, other.newest().photos.size)
        // The old phone may still need them.
        other.photos.all.value.forEach { other.photos.remove(it.id) }
        oneDay()
        folder.files.remove(folder.files.lastKey())
        other.backUp()
        assertEquals(2, inside.files.size)
    }

    @Test
    fun `photos that are on the phone already don't come twice`() {
        phone.take("a", 1, mill)
        phone.take("b", 1)
        val lost = phone.take("c", 3, mill)
        phone.backUp()
        phone.photos.add(listOf(NewPhoto("a", 1, isOwn = true)), mill.copy(article = mill.article.copy(title = "Moved")))
        phone.gallery.pictures.remove("c")
        phone.import()
        assertEquals(3, phone.photos.all.value.size)
        assertEquals(1, phone.coming.state.value.total)
        assertTrue(phone.photos.all.value.none { it.address == lost.address })
        assertEquals("Moved", phone.photos.all.value.first { it.address == "a" }.place?.article?.title)
        phone.import(replacesAll = true)
        assertEquals(3, phone.photos.all.value.size)
        assertEquals("Old mill", phone.photos.all.value.first { it.address == "a" }.place?.article?.title)
    }

    @Test
    fun `a photo with another date comes back with it, and an older backup doesn't bring it twice`() {
        phone.take("a", 5_000, mill)
        phone.backUp()
        phone.photos.giveDate(phone.photos.all.value.single().id, 2_000)
        phone.import()
        assertEquals(listOf(2_000L), phone.photos.all.value.map { it.takenAtMillis })
        oneDay()
        phone.backUp()
        val other = Phone(folder, clock)
        other.take("other", 5_000)
        other.import()
        assertEquals(listOf(2_000L), other.photos.all.value.map { it.takenAtMillis })
        other.photos.giveDate(other.photos.all.value.single().id, 3_000)
        other.import()
        assertEquals(listOf(3_000L), other.photos.all.value.map { it.takenAtMillis })
        other.import(replacesAll = true)
        assertEquals(listOf(2_000L), other.photos.all.value.map { it.takenAtMillis })
    }

    @Test
    fun `without the right folder they wait, and what is missing is told`() {
        repeat(3) { phone.take("$it", it.toLong()) }
        phone.backUp()
        val other = Phone(folder, clock)
        other.coming.expect(phone.newest().photos, replacesAll = true)
        assertEquals(ReturnProblem.WrongFolder, other.coming.state.value.problem)
        other.coming.bring(folder) { true }
        assertEquals(3, other.coming.state.value.photos.size)
        val wrong = FakeBackupFolder()
        other.coming.lookIn("wrong")
        other.coming.bring(wrong) { true }
        assertEquals(ReturnProblem.WrongFolder, other.coming.state.value.problem)
        // The folder of the photos itself is right too, and one is damaged.
        inside.files.entries.first().let { it.value[20] = (it.value[20] + 1).toByte() }
        other.coming.lookIn("x")
        other.coming.bring(inside) { true }
        assertEquals(ReturnProblem.Missing, other.coming.state.value.problem)
        assertEquals(2, other.coming.state.value.back)
        assertEquals(2, other.gallery.pictures.size)
        other.coming.forget()
        assertEquals(0, other.coming().state.value.total)
    }

    @Test
    fun `a full phone stops, and it goes on from there`() {
        repeat(3) { phone.take("$it", it.toLong()) }
        phone.backUp()
        val other = Phone(folder, clock)
        other.gallery.isFull = true
        other.import()
        assertEquals(ReturnProblem.NotSaved, other.coming.state.value.problem)
        assertEquals(3, other.coming.state.value.photos.size)
        other.gallery.isFull = false
        var left = 1
        other.coming.bring(folder) { left-- > 0 }
        assertEquals(1, other.coming.state.value.back)
        other.coming().bring(folder) { true }
        assertEquals(3, other.photos.all.value.size)
    }

    @Test
    fun `damaged photos of a backup never keep the others from coming back`() {
        repeat(5) { phone.take("$it", it.toLong()) }
        phone.backUp()
        val broken = phone.newest().photos.take(2).map { it.file }
        broken.forEach { inside.files[it] = ByteArray(50) }
        val other = Phone(folder, clock)
        other.import()
        assertEquals(3 to ReturnProblem.Missing, other.coming.state.value.run { back to problem })
        assertEquals(broken, other.coming.state.value.photos.map { it.file })
    }

    @Test
    fun `a photo that can't be opened is told, and one that was deleted is not`() {
        phone.take("a", 1)
        phone.take("b", 2)
        phone.gallery.unreadable = setOf("b")
        assertEquals(BackupProblem.PhotosNotReadable, phone.backUp())
        assertEquals(1, inside.files.size)
        oneDay()
        phone.backups.change { copy(isDaily = true) }
        phone.backups.backUpIfDue()
        val number = folder.files.size
        phone.backups.savePhotos { true }
        phone.backups.backUpIfDue()
        assertEquals(number, folder.files.size, "a broken photo is no reason for backup after backup")
        phone.gallery.pictures.remove("b")
        phone.backups.savePhotos { true }
        assertEquals(null, phone.backups.plan.value.problem)
    }

    @Test
    fun `photos that break off never keep the others out of the backup`() {
        repeat(5) { phone.take("$it", it.toLong()) }
        phone.gallery.breakingOff = setOf("3", "4")
        assertEquals(BackupProblem.PhotosNotReadable, phone.backUp())
        assertEquals(3, inside.files.size)
        phone.gallery.breakingOff = emptySet()
        phone.backups.savePhotos { true }
        assertEquals(null, phone.backups.plan.value.problem)
        assertEquals(5, inside.files.size)
    }

    @Test
    fun `a backup that begins while the one before is tidied up keeps all its photos`() {
        phone.take("a", 1)
        phone.backUp()
        phone.take("b", 2)
        oneDay()
        folder.whileWriting = { phone.backups.savePhotos { true } }
        assertEquals(null, phone.backUp())
        assertEquals(phone.newest().photos.map { it.file }.toSet(), inside.files.keys)
        assertEquals(2, inside.files.size)
    }

    @Test
    fun `also a size that only an old backup had stays for the new one`() {
        phone.take("a", 1)
        phone.backUp()
        phone.backups.change { copy(hasSmallerPhotos = false) }
        oneDay()
        phone.backUp()
        folder.files.remove(folder.files.firstKey())
        phone.backups.change { copy(hasSmallerPhotos = true) }
        oneDay()
        folder.whileWriting = { phone.backups.savePhotos { true } }
        phone.backUp()
        assertTrue(phone.newest().photos.single().file in inside.files)
    }

    @Test
    fun `a cloud that is still loading loses no photo, and is tidied up later`() {
        val gone = phone.take("a", 1)
        phone.take("b", 2)
        phone.backUp()
        val first = folder.files.firstKey()
        phone.photos.remove(gone.id)
        oneDay()
        folder.hidden = setOf(first)
        folder.isWhole = false
        inside.hidden = inside.files.keys.toSet()
        inside.isWhole = false
        assertEquals(null, phone.backUp())
        assertEquals(2 to 2, inside.files.size to inside.written)
        // Now everything is there, and the user really deletes the first one.
        folder.hidden = emptySet()
        folder.isWhole = true
        inside.hidden = emptySet()
        inside.isWhole = true
        phone.backups.savePhotos { true }
        assertEquals(2, inside.files.size)
        folder.files.remove(first)
        phone.backups.savePhotos { true }
        assertEquals(1, inside.files.size)
    }

    @Test
    fun `the folder of the photos is not made twice while a cloud is still loading`() {
        phone.take("a", 1)
        phone.backUp()
        val before = folder.photos
        folder.photos = null
        folder.isWhole = false
        assertEquals(BackupProblem.PhotosNotSaved, phone.backUp())
        assertEquals(null, folder.photos)
        folder.photos = before
        phone.backups.savePhotos { true }
        assertEquals(null, phone.backups.plan.value.problem)
    }

    @Test
    fun `the sizes come from the real photos`() {
        assertEquals(null, phone.saved.sizes())
        repeat(10) { phone.take("$it", it.toLong(), size = 5_000) }
        assertEquals(PhotoSizes(smaller = 5_000, original = 50_000), phone.saved.sizes())
    }

    @Test
    fun `large files are locked piece by piece, and every change is noticed`() {
        val key = PhotoCipher.newKey()
        fun locked(content: ByteArray) = ByteArrayOutputStream().also { PhotoCipher.lock(content.inputStream(), it, key, "a") }.toByteArray()
        fun opened(file: ByteArray, name: String = "a", with: String = key) =
            ByteArrayOutputStream().let { out -> if (PhotoCipher.open(file.inputStream(), out, with, name)) out.toByteArray() else null }
        val piece = 1 shl 20
        for (size in listOf(0, 1, piece - 1, piece, piece + 1, 2 * piece)) {
            val content = ByteArray(size) { it.toByte() }
            assertContentEquals(content, opened(locked(content)), "$size")
        }
        val file = locked(ByteArray(2 * piece))
        assertNotNull(opened(file))
        assertEquals(null, opened(file.copyOf(8 + piece + 16)), "cut off after a whole piece")
        assertEquals(null, opened(file.copyOf(5)))
        assertEquals(null, opened(file.clone().also { it[100] = 1 }))
        assertEquals(null, opened(file, name = "b"))
        assertEquals(null, opened(file, with = PhotoCipher.newKey()))
        assertEquals(null, opened(file, with = "no key"))
    }

    @Test
    fun `sounds are saved once, locked, and come back with their photos`() {
        phone.take("a", 1, mill)
        phone.take("b", 2)
        phone.record("a", "seagulls")
        assertEquals(null, phone.backUp())
        assertEquals(3, inside.files.size)
        assertFalse(inside.files.values.any { "seagulls" in it.decodeToString() })
        oneDay()
        // The other size of the photos needs no second copy of the sound.
        phone.backups.change { copy(hasSmallerPhotos = !hasSmallerPhotos) }
        assertEquals(null, phone.backUp())
        assertEquals(5, inside.written)
        val next = Phone(folder, clock)
        next.import()
        assertEquals(emptyList(), next.coming.state.value.photos)
        assertEquals(listOf(null, "seagulls"), next.heard())
        assertEquals(24, next.photos.all.value.last().sound?.seconds)
        val before = inside.written
        oneDay()
        assertEquals(null, next.backUp())
        assertEquals(before, inside.written, "what came back is there already")
    }

    @Test
    fun `a photo that is here already gets only its missing sound`() {
        phone.take("a", 1)
        phone.record("a", "seagulls")
        phone.backUp()
        phone.photos.giveSound("a", null)
        phone.import()
        assertEquals(listOf<String?>("seagulls"), phone.heard())
        assertEquals("a", phone.photos.all.value.single().address)
        // And never loses a newer one.
        phone.record("a", "bells")
        phone.import()
        assertEquals(listOf<String?>("bells"), phone.heard())
    }

    @Test
    fun `a photo comes back without its sound, and the sound follows when the folder has it`() {
        phone.take("a", 1)
        phone.record("a", "seagulls")
        phone.backUp()
        val sound = assertNotNull(phone.newest().photos.single().sound).file
        val kept = assertNotNull(inside.files.remove(sound))
        val next = Phone(folder, clock)
        next.import()
        assertEquals(listOf<String?>(null), next.heard())
        assertEquals(ReturnProblem.Missing, next.coming.state.value.problem)
        inside.files[sound] = kept
        val restarted = next.coming()
        restarted.lookIn("x")
        restarted.bring(folder) { true }
        assertEquals(listOf<String?>("seagulls"), next.heard())
        assertEquals(1, next.photos.all.value.size)
        assertEquals(emptyList(), restarted.state.value.photos)
    }

    @Test
    fun `the sound of a removed photo goes with the last backup that lists it`() {
        phone.backups.change { copy(keep = 1) }
        val gone = phone.take("a", 1)
        phone.record("a", "seagulls")
        phone.take("b", 2)
        phone.backUp(isDaily = true)
        assertEquals(3, inside.files.size)
        phone.photos.remove(gone.id)
        oneDay()
        phone.backUp(isDaily = true)
        assertEquals(1, inside.files.size)
    }
}
