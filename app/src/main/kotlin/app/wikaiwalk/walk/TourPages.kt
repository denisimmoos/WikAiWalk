package app.wikaiwalk.walk

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.R
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.walk.Tour
import app.wikaiwalk.core.walk.TourPhase
import app.wikaiwalk.map.TourMap
import app.wikaiwalk.map.clockText
import app.wikaiwalk.photo.AndroidPhotoFiles
import app.wikaiwalk.settings.NamedField
import app.wikaiwalk.settings.Page
import app.wikaiwalk.settings.Toast
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.LocalDistances
import app.wikaiwalk.ui.OnHold
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.ui.TitledSheet
import app.wikaiwalk.ui.momentText
import app.wikaiwalk.voice.StoryService
import app.wikaiwalk.wiki.PlaceItem
import app.wikaiwalk.photo.weatherText

/** The way that is drawn, the end of a tour, the history and the postcards. */
internal class TourPages(activity: MainActivity) : Pages(activity) {
    private val tours get() = activity.tours

    /** Draws the way, and a second tap asks whether to keep it. Holding it starts an automatic tour. */
    @Composable
    fun FeetButton(onTour: () -> Unit, isTour: Boolean) {
        val way by app.way.state.collectAsStateWithLifecycle()
        // It draws its way by itself. As with the clock, holding stops it, and a short tap only says so.
        if (isTour) return TourFeetButton(
            OnHold(stringResource(R.string.tour_stop)) {
                app.questions.stop()
                app.tour.stop()
            },
        ) { options.toast = Toast(R.string.tour_feet_hint) }
        val tour = way.tour?.takeUnless { it.isAutomatic }
        WayButton(tour, OnHold(stringResource(R.string.tour_start), onTour)) {
            when {
                tour != null -> {
                    tours.isPutAside = false
                    app.way.ask()
                }
                model.state.value.permission != LocationPermission.Precise -> {
                    options.toast = Toast(R.string.way_needs_location)
                    activity.askForLocation()
                }
                else -> draw()
            }
        }
    }

    private fun draw() {
        activity.askForWarnings()
        // A tour that was just stopped still waits for an undo, and its way with it. Its last page stays closed
        // too: the user goes on here, and "Walk on" there would throw the new way away. The tour is in the history.
        if (app.tour.state.value.phase == TourPhase.Stopped) app.tour.end()
        app.tour.close()
        app.way.start()
        WayService.start(activity)
        tours.askForSteps()
    }

    /** They lie over every page. */
    @Composable
    fun Sheets() {
        val way by app.way.state.collectAsStateWithLifecycle()
        val drawn = way.tour?.takeIf { way.isAsking && !it.isAutomatic && !tours.isPutAside }
        LaunchedEffect(drawn != null) { if (drawn != null) WayService.hideQuestion(activity) }
        if (drawn != null) KeepSheet(drawn, way.isLongEnough) else if (tours.isAskingSteps) StepsSheet()
        tours.renaming?.let { RenameSheet(it) }
        LaunchedEffect(tours.outgoing) {
            tours.outgoing?.let {
                tours.outgoing = null
                apps.open(AndroidPhotoFiles.shareIntent(listOf(it.picture), it.text))
            }
        }
    }

    @Composable
    private fun KeepSheet(tour: Tour, isLongEnough: Boolean) {
        var name by rememberSaveable(tour.id) { mutableStateOf<String?>(null) }
        val usual = LocalResources.current.tourName(tour)
        val photos = photosOf(tour)
        fun goOn() {
            app.way.goOn()
            WayService.start(activity)
        }
        TitledSheet(stringResource(R.string.way_keep), { if (app.way.state.value.isOn) goOn() else tours.isPutAside = true }) {
            SmallText(
                listOfNotNull(
                    LocalResources.current.tourFigures(tour, LocalDistances.current),
                    tour.stops.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.places_heard, it, it) },
                    photos.all.size.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.photos, it, it) },
                ).joinToString(", "),
            )
            if (isLongEnough) {
                Map(tour, Modifier.fillMaxWidth().height(170.dp))
                NamedField(stringResource(R.string.way_name), name ?: usual, { name = it.take(60) })
                BigButton(
                    stringResource(R.string.way_save),
                    {
                        app.way.keep(name?.takeIf { it.trim() != usual })?.let { tours.chosen = it.id }
                        options.toast = Toast(R.string.way_saved)
                    },
                    Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, icon = R.drawable.ic_save,
                )
            } else SmallText(stringResource(R.string.way_too_short))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigButton(stringResource(R.string.way_go_on), ::goOn, Modifier.weight(1f), Brand.Bubble, Brand.Navy)
                BigButton(stringResource(R.string.way_throw), app.way::throwAway, Modifier.weight(1f), Brand.RedSoft, Brand.RedText)
            }
        }
    }

    @Composable
    private fun StepsSheet() {
        fun only() = activity.countSteps(false)
        TitledSheet(stringResource(R.string.steps_ask_title), ::only) {
            Text(stringResource(R.string.steps_ask_text))
            SmallText(stringResource(R.string.steps_ask_private))
            BigButton(stringResource(R.string.steps_count), { activity.countSteps(true) }, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, icon = R.drawable.ic_feet)
            BigButton(stringResource(R.string.steps_only_distance), ::only, Modifier.fillMaxWidth(), Brand.Bubble, Brand.Navy)
        }
    }

    @Composable
    private fun RenameSheet(tour: Tour) {
        var name by rememberSaveable(tour.id) { mutableStateOf<String?>(null) }
        val usual = LocalResources.current.tourName(tour)
        TitledSheet(stringResource(R.string.tour_rename), { tours.renaming = null }) {
            NamedField(stringResource(R.string.way_name), name ?: usual, { name = it.take(60) })
            // The usual name follows the language of the phone, so it isn't saved.
            BigButton(stringResource(R.string.way_save), { tours.rename((name ?: usual).takeIf { it.trim() != usual || tour.name == usual }.orEmpty()) }, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, icon = R.drawable.ic_save)
        }
    }

    @Composable
    private fun photosOf(tour: Tour): TourPhotos {
        val all by photos.all.collectAsStateWithLifecycle()
        return TourPhotos(remember(all, tour) { tour.photosOf(all) }, photos::thumbnail, photos::open)
    }

    @Composable
    private fun Map(tour: Tour, modifier: Modifier, hasButton: Boolean = false, onTap: (() -> Unit)? = null) {
        val user by options.user.collectAsStateWithLifecycle()
        TourMap(map, tour, user.effective(options.phoneLanguage()).mapLanguage, apps::openLink, modifier, if (hasButton) 64.dp else 8.dp, stringResource(R.string.tour_open), onTap)
    }

    private fun show(place: YourPlace) {
        if (options.page != Page.Start) options.close()
        options.isPanelFolded = false
        map.show(place)
    }

    private fun openCard(tour: Tour) = tours.openCard(tour, tour.photosOf(photos.all.value))

    /** In "Your places". */
    @Composable
    fun History() {
        val all by app.tours.all.collectAsStateWithLifecycle()
        val user by options.user.collectAsStateWithLifecycle()
        val chosen = all.firstOrNull { it.id == tours.chosen } ?: all.firstOrNull()
        TourHistory(
            all, chosen, user.global.degrees,
            TourActions({ tours.chosen = it.id }, { tours.opened = it.id }, { tours.renaming = it }, tours::remove, ::openCard, ::show),
        ) { tour, modifier -> Map(tour, modifier) { tours.opened = tour.id } }
    }

    /** One tour of the history, large. */
    @Composable
    fun Large(tour: Tour) {
        fun close() {
            tours.opened = null
        }
        BackHandler(onBack = ::close)
        val photos = photosOf(tour)
        val name = LocalResources.current.tourName(tour)
        TourPage(
            tour, R.drawable.ic_back, ::close, photos, { it, modifier -> Map(it, modifier, hasButton = true) },
            head = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(name, Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                        SmallText(momentText(tour.startedAtMillis))
                    }
                    RoundButton(R.drawable.ic_pencil, stringResource(R.string.tour_rename), { tours.renaming = tour }, iconColor = Brand.Navy)
                }
            },
            buttons = {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    BigButton(stringResource(R.string.tour_share), { openCard(tour) }, Modifier.weight(1f), Brand.Yellow, Brand.Navy, icon = R.drawable.ic_photos)
                    RoundButton(R.drawable.ic_delete, stringResource(R.string.tour_delete, name), { tours.remove(tour) }, color = Brand.RedSoft, iconColor = Brand.Red)
                }
            },
        ) { stop -> Stop(stop) }
    }

    /** After an automatic tour, until the user closes it. */
    @Composable
    fun Goodbye(tour: Tour, onPlace: () -> Unit) {
        BackHandler(onBack = app.tour::close)
        val user by options.user.collectAsStateWithLifecycle()
        TourPage(
            tour, R.drawable.ic_close, app.tour::close, photosOf(tour), { it, modifier -> Map(it, modifier, hasButton = true) },
            head = {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.tour_over), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineSmall)
                        SmallText(stringResource(R.string.tour_over_thanks))
                    }
                    Image(painterResource(R.drawable.guide_hello), contentDescription = null, Modifier.size(64.dp))
                }
            },
            buttons = {
                BigButton(stringResource(R.string.tour_share), { openCard(tour) }, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, icon = R.drawable.ic_photos)
                WalkOnButton(user.effective(options.phoneLanguage()).tourAddsMinutes)
                BigButton(stringResource(R.string.tour_delete_this), { tours.remove(tour) }, Modifier.fillMaxWidth(), Brand.RedSoft, Brand.RedText, icon = R.drawable.ic_delete)
                Row(Modifier.align(Alignment.CenterHorizontally), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(18.dp), tint = Brand.Green)
                    Text(stringResource(R.string.way_saved), color = Brand.Green, style = MaterialTheme.typography.titleSmall)
                }
            },
        ) { stop -> Stop(stop, onPlace) }
    }

    @Composable
    fun WalkOnButton(minutes: Int) = BigButton(
        stringResource(R.string.tour_walk_on, minutes),
        {
            app.tour.extend()
            StoryService.start(activity)
        },
        Modifier.fillMaxWidth(), Brand.Bubble, Brand.Navy, icon = R.drawable.ic_plus,
    )

    /** In words. */
    @Composable
    private fun weatherOf(stop: YourPlace): String? {
        val user by options.user.collectAsStateWithLifecycle()
        return stop.weather?.let { weatherText(activity, it, user.global.degrees) }
    }

    @Composable
    private fun Stop(stop: YourPlace, onOpen: () -> Unit = {}) = PlaceItem(
        map.placeOf(stop),
        {
            onOpen()
            show(stop)
        },
        map::thumbnail, note = noteOf(stop.heardAtMillis?.let { stringResource(R.string.tour_heard_at, activity.clockText(it)) } ?: stringResource(R.string.tour_told), weatherOf(stop)), imageSize = DpSize(76.dp, 56.dp),
    ) { Icon(painterResource(R.drawable.ic_check), contentDescription = null, Modifier.size(24.dp), tint = Brand.Green) }

    @Composable
    fun Postcard(wish: CardWish) {
        BackHandler(onBack = tours::closeCard)
        var tries by remember { mutableIntStateOf(0) }
        LaunchedEffect(wish, tries) { tours.draw(activity) { view, width, height, density -> map.picture(activity, view, width, height, density) } }
        val photos = photosOf(wish.tour)
        TourCardScreen(wish, tours.card, tours.hasFailed, tours.isReady, photos, tours::change, { tours.tick(it, photos.all) }, { tours.send(activity) }, {
            tours.forgetFailure()
            tries++
        }, tours::closeCard)
    }
}
