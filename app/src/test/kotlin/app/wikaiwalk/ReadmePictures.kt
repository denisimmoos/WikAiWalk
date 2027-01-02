package app.wikaiwalk

import android.Manifest
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import android.view.inspector.WindowInspector
import android.widget.ImageView
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.ApiKey
import app.wikaiwalk.core.ai.FakeNetworkSource
import app.wikaiwalk.core.ai.FakeStoryModel
import app.wikaiwalk.core.ai.MemoryKeySource
import app.wikaiwalk.core.location.Distances
import app.wikaiwalk.core.map.Download
import app.wikaiwalk.core.location.FakeCompass
import app.wikaiwalk.core.map.FakeFileSource
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.NamedSpot
import app.wikaiwalk.core.map.Point
import app.wikaiwalk.core.photo.NewPhoto
import app.wikaiwalk.core.settings.GuidedStart
import app.wikaiwalk.core.storage.MemoryTextStore
import app.wikaiwalk.core.translate.FakeTranslator
import app.wikaiwalk.core.walk.FakeSteps
import app.wikaiwalk.core.walk.FakeVibrator
import app.wikaiwalk.core.weather.Degrees
import app.wikaiwalk.core.weather.Weather
import app.wikaiwalk.core.wiki.FakeCountrySource
import app.wikaiwalk.core.wiki.FakeHttpClient
import app.wikaiwalk.core.wiki.HttpAnswer
import app.wikaiwalk.map.DrawnMap
import app.wikaiwalk.map.LanguageMaps
import app.wikaiwalk.photo.FakePhotoFiles
import app.wikaiwalk.voice.SilentVoice
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A phone in San Sebastián with a key that is not real. */
open class ReadmeApplication : WikAiWalkApplication() {
    override val showsOpening = false

    override fun onCreate() {
        super.onCreate()
        consent.give()
    }

    override val languageMaps = PictureMaps()
    override val http = FakeHttpClient()
    override val files = FakeFileSource()
    override val phoneVoice = SilentVoice(SilentVoice.LONG)
    override val store = MemoryTextStore().apply { if (!isNew) write(GuidedStart.FILE, "{}") }
    override val keySource = MemoryKeySource()
    override val storyModel = FakeStoryModel()
    override val quickModel = FakeStoryModel()
    override val compass = FakeCompass().apply { degrees.value = 30.0 }
    override val network = FakeNetworkSource()
    override val country = FakeCountrySource("ES")
    override val translator = FakeTranslator()
    override val vibrator = FakeVibrator()
    override val photoFiles = FakePhotoFiles()
    override val stepSource = FakeSteps()
    override val usualDistances = Distances.Kilometres
    override fun phoneLanguage() = "en"

    /** Always eleven in the morning, and it goes on with the made-up walk, so that the times of a tour fit. */
    override val wallClock = WallClock { MORNING + SystemClock.elapsedRealtime() }

    /** The first start. */
    protected open val isNew get() = false

    private companion object {
        val MORNING = LocalDate.now().atTime(11, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() - SystemClock.elapsedRealtime()
    }
}

class NewPhoneApplication : ReadmeApplication() {
    override val isNew get() = true
}

/** The real map with its real style, drawn by `readme-map.js` just before a picture is taken. */
class PictureMaps : LanguageMaps {
    override val isMissing = MutableStateFlow(false)
    private val opened = mutableListOf<Drawing>()

    override fun open(context: Context): DrawnMap = Drawing(context).also { opened += it }

    fun draw() = opened.forEach { it.draw() }

    private inner class Drawing(context: Context) : DrawnMap {
        override val view = ImageView(context)
        private var style: String? = null
        private var place: MapView? = null

        override fun show(style: String) {
            this.style = style
        }

        override fun moveTo(view: MapView) {
            place = view
        }

        override fun spotsAt(tap: Point, reach: Double) = emptyList<NamedSpot>()
        override fun start() = Unit
        override fun stop() = Unit

        override fun close() {
            opened -= this
        }

        fun draw() {
            val density = view.resources.displayMetrics.density
            if (view.width > 0) view.setImageBitmap(draw(checkNotNull(style), place ?: return, (view.width / density).roundToInt(), (view.height / density).roundToInt(), density))
        }
    }

    override suspend fun picture(context: Context, style: String, view: MapView, width: Int, height: Int, density: Float): Bitmap = draw(style, view, width, height, density)

    private fun draw(style: String, place: MapView, width: Int, height: Int, density: Float): Bitmap {
        val written = File.createTempFile("style", ".json").apply { writeText(style) }
        val picture = File.createTempFile("map", ".png")
        val command = listOf("node", File("src/test/readme-map.js").path, written.path) +
            listOf(place.latitude, place.longitude, place.zoom - LanguageMap.ZOOM_DIFFERENCE, place.turn, width, height, density, picture.path)
        val process = ProcessBuilder(command.map { it.toString() }).redirectErrorStream(true).start()
        val said = process.inputStream.bufferedReader().readText()
        check(process.waitFor() == 0) { said }
        return BitmapFactory.decodeFile(picture.path)
    }
}

/**
 * Draws the pictures of the README. It only runs when asked for, because it loads the map and needs Node, see the
 * skill `readme-pictures`:
 * `./gradlew :app:testDebugUnitTest --tests '*ReadmePictures*' -PreadmePictures=docs/screenshots`
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [37], application = ReadmeApplication::class, qualifiers = "w390dp-h844dp-xhdpi")
class ReadmePictures {
    @get:Rule
    val screen = createEmptyComposeRule()

    private val app: ReadmeApplication = ApplicationProvider.getApplicationContext()
    private val folder = File(System.getProperty("readmePictures")!!).apply { mkdirs() }
    private lateinit var scenario: ActivityScenario<MainActivity>

    private class Sight(val name: String, val description: String, val lat: Double, val lon: Double, val picture: String)

    private val sights = listOf(
        Sight("Plaza de la Constitución", "square in San Sebastián, Spain", 43.3238, -1.9846, "square"),
        Sight("Kursaal Congress Centre and Auditorium", "concert hall in San Sebastián, Spain", 43.3244, -1.9785, "kursaal"),
        Sight("Beach of La Concha", "beach in San Sebastián, Spain", 43.3187, -1.9868, "concha"),
        Sight("Monte Urgull", "hill in San Sebastián, Spain", 43.3243, -1.9885, "urgull"),
        Sight("Zurriola", "beach in San Sebastián, Spain", 43.3262, -1.9745, "zurriola"),
    )

    private var story = "Look at the two glass cubes by the sea. This is the Kursaal, opened in 1999. " +
        "The Spanish architect Rafael Moneo designed it. The large hall inside has 1,800 seats. "

    @Test
    fun draw() {
        start()
        save("map")
        icon("Fold down, more map")
        save("map-large")
        icon("Show more")

        icon("Search a place or a town")
        screen.onNode(hasSetTextAction()).performTextInput("Flor")
        save("search")
        tap("Florence")
        save("search-town")
        icon("Save Florence for a walk without internet")
        save("area")
        icon("Close")
        icon("Back to me")

        tap("Kursaal Congress Centre and Auditorium")
        icon("Star for Kursaal Congress Centre and Auditorium")
        save("place")
        tap("Listen")
        save("story")
        tap("OK") // About the costs.
        tap("Ask")
        screen.onNode(hasSetTextAction()).performTextInput("Why does it look like that?")
        icon("Send")
        save("question")
        app.storyTeller.stop()
        back()
        back()

        for (name in listOf("Plaza de la Constitución", "Monte Urgull")) {
            tap(name)
            icon("Star for $name")
            back()
        }
        icon("Your places")
        save("your-places")
        addPhotos()
        tap("Photos")
        save("photos")
        // With its day behind the name, unlike the empty frame beside it.
        click(screen.onAllNodes(hasContentDescription("Kursaal Congress Centre and Auditorium, ", substring = true)).onFirst())
        save("photo")
        icon("Change the date")
        save("photo-date")
        closeFront()
        tap("Remove")
        save("photo-remove")
        closeFront()
        closeFront()
        icon("Close")

        icon("Profiles")
        save("profiles")
        screen.onNode(hasText("Hoppy the Bunny")).performTouchInput { longClick() }
        settle()
        tap("Share")
        save("share")
        // The profiles behind it have a button to close, too.
        closeFront()
        icon("Edit Hoppy the Bunny")
        save("profile")
        back()
        icon("Close")

        icon("Global settings")
        save("settings")
        tap("Backup")
        save("backup")
        back()
        tap("Legal")
        save("legal")
        back()

        tap("Languages")
        tap("Names on the map")
        tap("Another language")
        screen.onNode(hasSetTextAction()).performTextInput("Japan")
        tap("Japanese")
        icon("Close")
        // Towns have a name in many languages, and streets rarely.
        repeat(5) { icon("Zoom out") }
        icon("Fold down, more map")
        locate()
        save("map-japanese")
    }

    @Test
    fun drawTour() {
        hasAllTexts = true
        // Otherwise the question about the steps covers the page.
        app.settings.change { copy(global = global.copy(countsSteps = false)) }
        app.storyModel.answer("Look up at the numbers above the windows. This square was once used for bullfights. ")
        start()
        locate(43.3238, -1.9842)
        tap("Plaza de la Constitución")
        beginTour()
        app.storyTeller.finish()
        settle()
        shadowOf(app.mainLooper).idleFor(Duration.ofMinutes(12))
        locate(43.3241, -1.9789)
        save("tour")
        app.storyTeller.finish()
        locate(43.3249, -1.9768)
        save("tour-walk")
    }

    /** The guide says what weather is coming, and then a place far away is tapped. */
    @Test
    fun drawTourStart() {
        hasAllTexts = true
        app.settings.change { copy(global = global.copy(countsSteps = false)) }
        start()
        screen.onAllNodes(hasContentDescription("Draw my way on the map")).onFirst().performTouchInput { longClick() }
        settle()
        save("tour-start")
        locate(43.3238, -1.9842)
        repeat(4) { settle() }
        app.storyTeller.finish()
        settle()
        locate(43.3238, -1.9842)
        repeat(4) { settle() }
        scenario.onActivity { activity ->
            activity.map.look()
            activity.map.select(activity.map.places.first { it.article.title.startsWith("Kursaal") })
        }
        repeat(4) { settle() }
        save("tour-tapped")
    }

    /** A way along the river with three places, as an automatic tour. */
    @Test
    fun drawWay() {
        hasAllTexts = true
        app.storyModel.answer("Look up at the numbers above the windows. This square was once used for bullfights. ")
        app.settings.change { copy(global = global.copy(countsSteps = true, tourMinutes = 15)) }
        shadowOf(app).grantPermissions(Manifest.permission.ACTIVITY_RECOGNITION)
        start()
        icon("Draw my way on the map")
        walk(43.3238 to -1.9846, 43.3240 to -1.9826, 43.3238 to -1.9810)
        save("way")
        icon("Stop drawing my way")
        save("way-keep")
        tap("Throw away")
        settle()
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(20))

        locate(43.3238, -1.9842)
        tap("Plaza de la Constitución")
        beginTour()
        walk(43.3238 to -1.9842, 43.3240 to -1.9826, 43.3238 to -1.9810)
        app.storyTeller.finish()
        walk(43.3238 to -1.9810, 43.3241 to -1.9792)
        settle()
        while (app.tour.state.value.leftAt(app.clock.nowMillis()) > 5 * 60_000 + 8_000) shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(4))
        locate(43.3242, -1.9786)
        repeat(4) { settle() }
        save("tour-last-minutes")
        app.storyTeller.finish()
        locate(43.3249, -1.9768)
        save("tour-question")
        icon("10 more minutes")
        icon("10 more minutes")
        save("tour-more")
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(11))
        settle()
        save("tour-nice")
        walk(43.3249 to -1.9768, 43.3260 to -1.9748)
        app.storyTeller.finish()
        app.tour.end()
        addTourPhotos()
        save("tour-over")
        tap("Share as a postcard")
        repeat(5) { settle() }
        save("tour-postcard")
        app.photoFiles.shared.clear()
        tap("Send")
        settle()
        app.photoFiles.shared.firstOrNull()?.let { card -> File(folder, "card.jpg").outputStream().use { card.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        back()
        icon("Close")
        icon("Your places")
        tap("Tours")
        save("tours")
        icon("Map of the tour with 3 places")
        save("tour-large")
        back()
        icon("Close")
        icon("Global settings")
        tap("Tours")
        save("settings-tours")
        tap("Places and internet")
        tap("Distances")
        save("settings-distances")
    }

    /** A place as a talking postcard, from the button on its picture to the postcard itself. */
    @Test
    fun drawWeather() {
        start()
        settle()
        save("weather-map")
        icon("Weather here: A few clouds, 19 °C")
        settle()
        save("weather")
        tap("Next days")
        settle()
        save("weather-days")
        app.http.otherwise = { null }
        shadowOf(app.mainLooper).idleFor(Duration.ofMinutes(2))
        icon("Close")
        settle()
        icon("Weather here: A few clouds, 19 °C")
        settle()
        save("weather-no-internet")
        icon("Close")
        settle()
        screen.openSettings("Weather")
        screen.onAllNodes(hasText("Fahrenheit, °F")).onFirst().performScrollTo()
        settle()
        save("weather-setting")
    }

    /** The high panel with large text. */
    @Test
    fun drawReading() = reading("read-along")

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2f)
    fun drawReadingLarge() = reading("read-along-large")

    @Test
    fun drawReadingPlace() = readingPlace("read-place")

    @Test
    @Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 2f)
    fun drawReadingPlaceLarge() = readingPlace("read-place-large")

    private fun readingPlace(name: String) {
        app.photoFiles.picture = { address -> picture(address).let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
        start()
        tap("Kursaal Congress Centre and Auditorium")
        settle()
        screen.onNodeWithContentDescription("Fold down, more map").performTouchInput { swipeUp(centerY, centerY - 300f, 600) }
        repeat(14) { settle() }
        save(name)
    }

    private fun reading(name: String) {
        story = "Look at the two glass cubes by the sea. This is the Kursaal, opened in 1999. " +
            "The Spanish architect Rafael Moneo designed it. The large hall inside has 1,800 seats. " +
            "But another Kursaal stood here long before these cubes. It opened in 1921, on land that was won from the sea, right beside the mouth of the river. " +
            "It had a casino, a restaurant, a cinema and a theatre with 859 seats. Then gambling was forbidden in Spain, and the palace lost its guests. " +
            "In 1973 it was pulled down. In 1989 six famous architects were asked for ideas. Moneo won with a plan that he called Two Stranded Rocks. " +
            "So think of two big rocks that the sea has left on the beach. "
        app.keys.save(AiService.Geoapify.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.phoneVoice.millisPerPart = 20_000
        start()
        tap("Kursaal Congress Centre and Auditorium")
        tap("Listen")
        save("$name-half")
        tap("Read along")
        repeat(14) { settle() }
        save(name)
        app.storyTeller.stop()
    }

    @Test
    fun drawPlaceCard() {
        app.photoFiles.picture = { address -> picture(address).let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
        start()
        tap("Kursaal Congress Centre and Auditorium")
        settle()
        save("place-share")
        icon("Share Kursaal Congress Centre and Auditorium as a postcard")
        save("place-card-question")
        tap("Without a picture")
        repeat(3) { settle() }
        save("place-card-not-heard")
        savePlaceCard("place-card-plain")
        back()

        tap("Listen")
        settle()
        app.storyTeller.finish()
        val address = "content://media/kursaal.jpg"
        app.photoFiles.gallery += address
        app.photos.add(listOf(NewPhoto(address, app.wallClock.epochMillis(), isOwn = true)), app.yourPlaces.places.value.first())
        app.photos.giveWeather(address, Weather(code = 801, celsius = 19.0))
        settle()
        icon("Share Kursaal Congress Centre and Auditorium as a postcard")
        save("place-card-question-photo")
        tap("Use this photo")
        repeat(3) { settle() }
        save("place-postcard")
        savePlaceCard("place-card-photo")
    }

    /** What goes out with "Share". */
    private fun savePlaceCard(name: String) {
        app.photoFiles.shared.clear()
        tap("Share")
        repeat(3) { settle() }
        app.photoFiles.shared.lastOrNull()?.let { card -> File(folder, "$name.jpg").outputStream().use { card.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
    }

    /** The guide first says what weather is coming, and then the story begins. */
    private fun beginTour() {
        app.phoneVoice.millisPerPart = 5_000
        screen.onNode(hasText("Listen")).performTouchInput { longClick() }
        repeat(10) { if (!app.tour.state.value.isSpeaking) settle() }
        repeat(10) { if (app.tour.state.value.isSpeaking) settle() }
        app.phoneVoice.millisPerPart = SilentVoice.LONG
        repeat(3) { settle() }
        tap("OK") // About the costs.
    }

    private fun walk(vararg way: Pair<Double, Double>) {
        for ((from, to) in way.toList().zipWithNext()) for (part in 0..8) {
            locate(from.first + (to.first - from.first) * part / 8, from.second + (to.second - from.second) * part / 8)
            shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(9))
            app.stepSource.count.value += 27
        }
    }

    private fun addTourPhotos() {
        app.photoFiles.picture = { address -> picture(address).let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
        val tour = app.tours.all.value.first()
        app.tours.put(tour.copy(endedAtMillis = app.wallClock.epochMillis() + 60_000))
        for (file in listOf("urgull", "square", "kursaal")) {
            app.photoFiles.gallery += "content://media/$file.jpg"
            app.photos.add(listOf(NewPhoto("content://media/$file.jpg", tour.startedAtMillis + 1_000, isOwn = true)), null)
        }
    }

    @Test
    @Config(application = NewPhoneApplication::class)
    fun drawStart() {
        scenario = ActivityScenario.launch(MainActivity::class.java)
        save("start")
        tap("Continue")
        save("start-key")
    }

    private fun start() {
        app.files.answerFor = { url -> if ("openfreemap" in url) load(url) else Download(200, picture(url)) }
        app.keys.save(AiService.Claude.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.keys.save(AiService.OpenWeather.name, null, ApiKey.of("not-a-real-key-1234")!!)
        app.settings.change { copy(global = global.copy(degrees = Degrees.Celsius)) }
        app.storyModel.answer(story)
        app.storyModel.answer("Rafael Moneo wanted it to look like two rocks that the sea has washed up at the mouth of the river.")
        app.http.otherwise = ::wikipedia

        val locations = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(locations).setLocationEnabled(true)
        shadowOf(locations).setProviderEnabled(LocationManager.FUSED_PROVIDER, true)
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        scenario = ActivityScenario.launch(MainActivity::class.java)
        settle()
        locate()
    }

    /** Drawn ones, as if they had been taken with the app. */
    private fun addPhotos() {
        val names = listOf("Monte Urgull" to "urgull", "Plaza de la Constitución" to "square", "Kursaal Congress Centre and Auditorium" to "kursaal")
        app.photoFiles.picture = { address -> picture(address).let { BitmapFactory.decodeByteArray(it, 0, it.size) } }
        for ((name, file) in names) {
            // From the gallery of the phone, so that Android can delete it there. Its picture is the usual one, the Kursaal.
            val isOwn = file != "kursaal"
            val address = if (isOwn) "content://media/$file.jpg" else "content://media/external/images/media/1"
            app.photoFiles.gallery += address
            val place = app.yourPlaces.places.value.first { it.article.title == name }
            // Only a photo from the phone has the calendar next to its date.
            app.photos.add(listOf(NewPhoto(address, app.wallClock.epochMillis() - if (isOwn) 0 else Duration.ofDays(3).toMillis(), isOwn)), place)
            if (isOwn) app.photos.giveWeather(address, Weather(code = 801, celsius = 19.0))
        }
        settle()
    }

    private fun locate(north: Double = 43.3235, east: Double = -1.9803) {
        // GPS reports every two seconds.
        shadowOf(app.mainLooper).idleFor(Duration.ofSeconds(3))
        val locations = app.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        shadowOf(locations).simulateLocation(
            Location(LocationManager.FUSED_PROVIDER).apply {
                latitude = north
                longitude = east
                accuracy = 6f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
        settle()
    }

    private val florence = listOf(
        Sight("Florence", "City in Tuscany, Italy", 43.7714, 11.2542, ""),
        Sight("Florence Cathedral", "Cathedral in Florence, Italy", 43.7731, 11.256, ""),
        Sight("Florence Baptistery", "Baptistery in Florence, Italy", 43.7731, 11.2551, ""),
        Sight("Ponte Vecchio", "Bridge in Florence, Italy", 43.768, 11.2531, ""),
        Sight("Palazzo Vecchio", "Town hall of Florence, Italy", 43.7693, 11.2562, ""),
        Sight("Palazzo Pitti", "Palace in Florence, Italy", 43.7652, 11.25, ""),
        Sight("Basilica of Santa Croce", "Church in Florence, Italy", 43.7685, 11.2624, ""),
    )

    /** Otherwise only the Kursaal has one. */
    private var hasAllTexts = false

    private fun wikipedia(url: String): HttpAnswer = when {
        // OpenWeather's steps begin at full hours, every three.
        "forecast" in url -> HttpAnswer(200, weatherSteps(app.wallClock.epochMillis().let { it - it % 10_800_000 }))
        "air_pollution" in url -> HttpAnswer(200, """{"list":[{"main":{"aqi":1}}]}""")
        "openweathermap" in url -> HttpAnswer(
            200,
            """{"weather":[{"id":801,"icon":"02d"}],"main":{"temp":19.0,"feels_like":18.2,"humidity":64},"wind":{"speed":3.9,"deg":272},"sys":{"sunrise":1798700000,"sunset":1798735000}}""",
        )
        // The Wikipedia of the country would show each place twice, because the made-up ones have no Wikidata number.
        "gscoord" in url && "en.wikipedia" !in url -> HttpAnswer(200, """{"query":{"pages":[]}}""")
        "gpssearch" in url -> pages(florence, 100)
        "gscoord=43.77" in url -> pages(florence.drop(1), 101)
        "gscoord" in url -> pages(sights, 1)
        // The pictures are drawn for this, so no photographer may stand below them.
        "imageinfo" in url -> FakeHttpClient.licence("https://upload.wikimedia.org/kursaal.jpg")
            .let { it.copy(body = it.body.replace("generalpoteito", "WikAiWalk").replace("CC BY-SA 2.5", "drawing")) }
        !hasAllTexts && "pageids=2&" !in "$url&" -> HttpAnswer(404, "")
        "exintro" in url -> FakeHttpClient.saved("card-kursaal-en")
        else -> FakeHttpClient.saved("text-kursaal-en")
    }

    private fun pages(sights: List<Sight>, first: Int) = HttpAnswer(200, sights.withIndex().joinToString(",", """{"query":{"pages":[""", "]}}") { (i, it) ->
        """{"pageid":${first + i},"title":"${it.name}","description":"${it.description}","fullurl":"https://en.wikipedia.org/wiki/${first + i}",""" +
            (if (it.picture.isEmpty()) "" else """"thumbnail":{"source":"https://upload.wikimedia.org/${it.picture}.jpg","width":250,"height":166},""") +
            """"coordinates":[{"lat":${it.lat},"lon":${it.lon}}]}"""
    })

    private fun picture(url: String): ByteArray {
        val name = sights.firstOrNull { it.picture in url }?.picture ?: "kursaal"
        return checkNotNull(javaClass.getResourceAsStream("/readme/$name.jpg")).use { it.readBytes() }
    }

    private fun load(url: String): Download {
        val connection = URI(url).toURL().openConnection() as HttpURLConnection
        connection.setRequestProperty("User-Agent", "WikAiWalk README pictures (+https://github.com/denisimmoos/WikAiWalk)")
        return connection.inputStream.use { Download(200, it.readBytes()) }
    }

    private fun save(name: String) {
        // The second time for what only appears with the first.
        repeat(2) { settle() }
        app.languageMaps.draw()
        settle()
        scenario.onActivity { activity ->
            val view = activity.window.decorView
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            // Sheets are windows of their own, in front of the others.
            for (window in WindowInspector.getGlobalWindowViews()) window.draw(Canvas(bitmap))
            File(folder, "$name.jpg").outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
        }
    }

    private fun tap(text: String) = click(screen.onAllNodes(hasText(text)).onFirst())

    private fun icon(description: String) = click(screen.onAllNodes(hasContentDescription(description)).onFirst())

    private fun click(node: SemanticsNodeInteraction) {
        val scrolls = screen.onAllNodes(hasScrollAction()).fetchSemanticsNodes().isNotEmpty()
        if (scrolls) try { node.performScrollTo() } catch (_: AssertionError) { /* It is not in the part that scrolls. */ }
        node.performClick()
        settle()
    }

    /** What lies behind it can have the same button. */
    private fun closeFront() = click(screen.onAllNodes(hasContentDescription("Close")).onLast())

    private fun back() {
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    /** Lets pictures load and movements end. */
    private fun settle() {
        repeat(15) {
            screen.mainClock.advanceTimeBy(100)
            shadowOf(app.mainLooper).idleFor(Duration.ofMillis(100))
            Thread.sleep(30)
        }
        screen.waitForIdle()
    }
}
