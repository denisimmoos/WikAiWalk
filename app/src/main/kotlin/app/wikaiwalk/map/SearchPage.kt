package app.wikaiwalk.map

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.R
import app.wikaiwalk.core.places.Place
import app.wikaiwalk.core.places.PlaceSearchState
import app.wikaiwalk.core.places.YourPlace
import app.wikaiwalk.core.places.starred
import app.wikaiwalk.core.search.webSearch
import app.wikaiwalk.core.wiki.Article
import app.wikaiwalk.core.wiki.FoundPlace
import app.wikaiwalk.core.wiki.WikiProblem
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.Message
import app.wikaiwalk.ui.MessageAction
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import app.wikaiwalk.wiki.PlaceItem

/** Finds a town or a sight by its name and goes there on the map. */
internal class SearchPage(activity: MainActivity) : Pages(activity) {
    @Composable
    fun Page() {
        val search = activity.search
        val state by search.state.collectAsStateWithLifecycle()
        val before by search.before.collectAsStateWithLifecycle()
        val saved by map.saved.collectAsStateWithLifecycle()
        fun leave() {
            options.close()
            // The user wants to see what is there.
            options.isPanelFolded = false
        }
        SearchScreen(
            search.typed, state, before, remember(saved) { saved.starred() }, map::placeOf, map::thumbnail,
            SearchActions(
                onType = { search.typed = it },
                onChoose = {
                    search.onChosen(it)
                    leave()
                    map.goTo(it)
                },
                onStarred = {
                    leave()
                    map.show(it)
                },
                onForget = search::forget,
                onAgain = search::again,
                onWebSearch = { apps.openLink(webSearch(it, app.settings.effective.value).url) },
                onClose = options::close,
            ),
        )
    }
}

class SearchActions(
    val onType: (String) -> Unit,
    val onChoose: (FoundPlace) -> Unit,
    val onStarred: (YourPlace) -> Unit,
    /** The last searches. */
    val onForget: () -> Unit,
    val onAgain: () -> Unit,
    val onWebSearch: (String) -> Unit,
    val onClose: () -> Unit,
)

@Composable
fun SearchScreen(
    typed: String,
    state: PlaceSearchState,
    before: List<FoundPlace>,
    starred: List<YourPlace>,
    placeOf: (YourPlace) -> Place,
    thumbnail: suspend (Article) -> ImageBitmap?,
    actions: SearchActions,
) = Column(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding().imePadding()) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    // Not again when the phone is turned.
    var hasFocused by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!hasFocused) focus.requestFocus()
        hasFocused = true
    }
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 14.dp, top = 12.dp, bottom = 6.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            typed,
            actions.onType,
            Modifier.weight(1f).focusRequester(focus),
            label = { Text(stringResource(R.string.place_search)) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null, Modifier.size(22.dp), tint = Brand.Navy) },
            // Names of places are often not in the dictionary.
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, autoCorrectEnabled = false, imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions { keyboard?.hide() },
            singleLine = true,
            shape = MaterialTheme.shapes.medium,
        )
        RoundButton(R.drawable.ic_close, stringResource(R.string.close), actions.onClose, color = Brand.Close, iconColor = Brand.Navy)
    }
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (typed.isBlank()) return@LazyColumn known(before, starred, placeOf, thumbnail, actions)
        group(R.string.search_areas, state.areas, thumbnail, actions)
        group(R.string.search_sights, state.sights, thumbnail, actions)
        if (state.isSearching) item("searching") { SmallText(stringResource(R.string.nearby_searching), Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
        if (state.places.isNotEmpty()) item("source") { SmallText(stringResource(R.string.place_search_source)) }
        if (state.isNothingFound) item("nothing") {
            Column(Modifier.semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.place_search_nothing))
                Pill(stringResource(R.string.link_search), { actions.onWebSearch(state.words) })
            }
        }
        state.problem?.let {
            item("problem") {
                Message(
                    stringResource(R.string.nearby_problem_title),
                    stringResource(if (it == WikiProblem.NoConnection) R.string.search_no_connection else if (it == WikiProblem.TooManyRequests) R.string.search_too_many else R.string.search_bad_answer),
                    MessageAction(stringResource(R.string.search_again), actions.onAgain),
                )
            }
            known(before, starred, placeOf, thumbnail, actions)
        }
    }
}

/** What works without a search. */
private fun LazyListScope.known(
    before: List<FoundPlace>,
    starred: List<YourPlace>,
    placeOf: (YourPlace) -> Place,
    thumbnail: suspend (Article) -> ImageBitmap?,
    actions: SearchActions,
) {
    if (before.isNotEmpty()) {
        item("before") {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Heading(stringResource(R.string.search_before))
                Pill(stringResource(R.string.search_forget), actions.onForget)
            }
        }
        items(before, { "before " + it.article.key }) { place ->
            Row(
                Modifier.fillMaxWidth().clickable(role = Role.Button) { actions.onChoose(place) }.heightIn(min = 52.dp),
                Arrangement.spacedBy(12.dp),
                Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(place.article.title, style = MaterialTheme.typography.titleMedium)
                    if (place.description.isNotEmpty()) SmallText(place.description)
                }
                Icon(painterResource(R.drawable.ic_next), contentDescription = null, Modifier.size(20.dp), tint = Brand.Navy)
            }
        }
    }
    if (starred.isNotEmpty()) {
        item("starred") { Heading(stringResource(R.string.places_starred)) }
        items(starred, { "starred " + it.article.key }) { place ->
            PlaceItem(placeOf(place), { actions.onStarred(place) }, thumbnail, imageSize = IMAGE_SIZE) {
                Icon(painterResource(R.drawable.ic_star_on), contentDescription = null, Modifier.padding(end = 10.dp).size(28.dp), tint = Color.Unspecified)
            }
        }
    }
    if (before.isEmpty() && starred.isEmpty()) item("hint") { SmallText(stringResource(R.string.search_hint)) }
}

private fun LazyListScope.group(title: Int, places: List<FoundPlace>, thumbnail: suspend (Article) -> ImageBitmap?, actions: SearchActions) {
    if (places.isEmpty()) return
    item(title) { Heading(stringResource(title)) }
    items(places, { it.article.key }) { place ->
        PlaceItem(Place(place.article, 0.0), { actions.onChoose(place) }, thumbnail, note = place.description, imageSize = IMAGE_SIZE)
    }
}

@Composable
private fun Heading(text: String) = Text(text, Modifier.padding(top = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall)

private val IMAGE_SIZE = DpSize(76.dp, 56.dp)
