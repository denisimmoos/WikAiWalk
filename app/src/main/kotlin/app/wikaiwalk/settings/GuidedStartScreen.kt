package app.wikaiwalk.settings

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.R
import app.wikaiwalk.ai.KeyNotice
import app.wikaiwalk.ai.KeysViewModel
import app.wikaiwalk.ai.guideOf
import app.wikaiwalk.ai.noticeText
import app.wikaiwalk.core.ai.AiProblem
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.ai.KeyStatus
import app.wikaiwalk.core.settings.DefaultProfile
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.GuidedStart
import app.wikaiwalk.core.settings.Profile
import app.wikaiwalk.core.settings.StartStep
import app.wikaiwalk.core.settings.UserSettings
import app.wikaiwalk.core.settings.withServiceThatHasKey
import app.wikaiwalk.core.share.ComingPhotos
import app.wikaiwalk.core.usage.Money
import app.wikaiwalk.legal.MinorsNotice
import app.wikaiwalk.share.PhotoWorkState
import app.wikaiwalk.share.comingText
import app.wikaiwalk.ui.BigButton
import app.wikaiwalk.ui.Brand
import app.wikaiwalk.ui.ChoiceCard
import app.wikaiwalk.ui.GuideFace
import app.wikaiwalk.ui.GuideHeading
import app.wikaiwalk.ui.Pill
import app.wikaiwalk.ui.RoundButton
import app.wikaiwalk.ui.SmallText
import kotlinx.coroutines.launch

/** Everything that the guided start needs from outside. */
class GuidedStartActions(
    val keysOf: (AiService) -> KeysViewModel,
    val onImport: () -> Unit,
    val onChoose: (Profile) -> Unit,
    val onChange: (GlobalSettings) -> Unit,
    /** After the last step. */
    val onMap: () -> Unit,
    val onPhotoFolder: () -> Unit,
)

/** One step on each screen. Whoever has a backup needs only the first one. */
@Composable
fun GuidedStartScreen(start: GuidedStart, user: UserSettings, phoneLanguage: String, money: Money, coming: ComingPhotos, photoWork: PhotoWorkState, actions: GuidedStartActions) {
    val state by start.state.collectAsStateWithLifecycle()
    val step = state.step ?: return
    val global = user.global
    // The first time, going back from the first step leaves the app, as on every first screen.
    BackHandler(enabled = state.isAgain || step != StartStep.Welcome) { if (step == StartStep.Welcome) start.close() else start.back() }

    @Composable
    fun page(footer: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) = StartPage(
        step,
        onBack = start::back.takeIf { step != StartStep.Welcome },
        onClose = start::close.takeIf { state.isAgain },
        footer,
        content,
    )

    // Each step begins at the top, and with its own choice.
    key(step) {
        when (step) {
            StartStep.Welcome -> page({ YellowStart(stringResource(R.string.start_continue), start::next) }) { Welcome(user, phoneLanguage, actions) }
            StartStep.Done -> page({
                YellowStart(stringResource(R.string.start_open_map)) {
                    actions.onMap()
                    start.close()
                }
            }) { Done(user, coming, photoWork, actions) }
            else -> {
                var service by rememberSaveable {
                    mutableStateOf(
                        when (step) {
                            StartStep.Stories -> global.aiService
                            StartStep.Voice -> AiService.GoogleVoice
                            StartStep.Search -> global.searchService
                            StartStep.Weather -> AiService.OpenWeather
                            else -> AiService.Geoapify
                        },
                    )
                }
                val model = actions.keysOf(service)
                val keys by model.state.collectAsStateWithLifecycle()
                val notice = keys.notices[null]
                val key = keys.status(null) as? KeyStatus.Saved
                val hasInput = model.input.text.isNotEmpty()
                val isWorking = (notice as? KeyNotice.Tested)?.problem == null && notice is KeyNotice.Tested
                // A new key of this service works only after some time, and it is saved already.
                val isWaiting = step == StartStep.Weather && key != null && (notice as? KeyNotice.Tested)?.problem == AiProblem.Refused
                val others = AiService.FOR_STORIES.associateWith { hasKey(actions.keysOf(it)) }

                LaunchedEffect(model) { snapshotFlow { model.input.text.toString() }.collect { model.onInput() } }
                // It came with an import, or Android closed the app before the test was over.
                LaunchedEffect(model, key != null) {
                    if (key != null && notice == null && !hasInput && !state.isAgain) model.test(null)
                }

                fun leave(change: GlobalSettings.() -> GlobalSettings) {
                    model.forgetInput()
                    actions.onChange(global.change())
                    start.next()
                }

                fun goOn() = leave {
                    when {
                        step == StartStep.Stories -> copy(aiService = service)
                        // Who only goes through the steps again doesn't want to switch it on.
                        step == StartStep.Search && (isWorking || !state.isAgain) -> copy(searchService = service, searchesInternet = true)
                        step == StartStep.Weather && (isWorking || isWaiting || !state.isAgain) -> withService(AiService.OpenWeather, isOn = true)
                        else -> this
                    }
                }

                fun skip() = leave { if (step == StartStep.Stories) withServiceThatHasKey { others[it] == true } else this }

                page({
                    when {
                        notice == KeyNotice.Testing -> YellowStart(stringResource(R.string.key_testing), isOn = false) {}
                        isWorking || isWaiting || (notice == null && key != null && !hasInput) -> YellowStart(stringResource(R.string.start_continue), ::goOn)
                        notice == null && hasInput -> YellowStart(stringResource(R.string.key_test), model::tryOut)
                        notice is KeyNotice.Tested && notice.problem !in setOf(AiProblem.Refused, AiProblem.NotAllowed) || notice == KeyNotice.NotSaved ->
                            YellowStart(stringResource(R.string.ai_again)) { if (hasInput) model.tryOut() else model.test(null) }
                        else -> YellowStart(stringResource(R.string.start_continue), isOn = false) {}
                    }
                    if (!isWorking && !isWaiting && (key == null || notice != null || hasInput)) {
                        SkipButton(
                            if (step == StartStep.Stories && others[global.aiService] == true) {
                                stringResource(R.string.start_stories_keep, global.aiService.title)
                            } else {
                                stringResource(
                                    when (step) {
                                        StartStep.Stories -> R.string.start_stories_skip
                                        StartStep.Voice -> R.string.start_voice_skip
                                        StartStep.Search -> R.string.start_search_skip
                                        StartStep.Weather -> R.string.start_weather_skip
                                        else -> R.string.start_places_skip
                                    },
                                )
                            },
                            ::skip,
                        )
                    }
                }) {
                    KeyHeading(step)
                    if (step == StartStep.Stories) {
                        Services(service) {
                            model.forgetInput()
                            service = it
                        }
                    }
                    if (step == StartStep.Search && service != AiService.DeepSeek && others[AiService.DeepSeek] == true) {
                        ActionCard(R.drawable.ic_check, stringResource(R.string.start_same_key), stringResource(R.string.start_same_key_text)) {
                            leave { copy(searchService = AiService.DeepSeek, searchesInternet = true) }
                        }
                    }
                    Costs(service, global, money)
                    KeyField(model, notice, key)
                }
            }
        }
    }
}

@Composable
private fun hasKey(model: KeysViewModel): Boolean {
    val state by model.state.collectAsStateWithLifecycle()
    return state.status(null) is KeyStatus.Saved
}

/** The bars and the buttons stay, and only what is between them scrolls. */
@Composable
private fun StartPage(
    step: StartStep,
    onBack: (() -> Unit)?,
    onClose: (() -> Unit)?,
    footer: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = Column(Modifier.fillMaxSize().background(Color.White).safeDrawingPadding()) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).padding(horizontal = 14.dp),
        Arrangement.spacedBy(10.dp),
        Alignment.CenterVertically,
    ) {
        if (onBack != null) RoundButton(R.drawable.ic_back, stringResource(R.string.back), onBack, color = Brand.Close, iconColor = Brand.Navy)
        val progress = stringResource(R.string.start_step, step.ordinal + 1, StartStep.entries.size)
        Row(Modifier.weight(1f).padding(horizontal = 6.dp).clearAndSetSemantics { contentDescription = progress }, Arrangement.spacedBy(6.dp)) {
            for (each in StartStep.entries) {
                Box(Modifier.weight(1f).height(6.dp).background(if (each <= step) Brand.Blue else Brand.Track, CircleShape))
            }
        }
        if (onClose != null) RoundButton(R.drawable.ic_close, stringResource(R.string.close), onClose, color = Brand.Close, iconColor = Brand.Navy)
    }
    Column(
        Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
        Arrangement.spacedBy(12.dp),
        content = content,
    )
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 14.dp), Arrangement.spacedBy(6.dp), content = footer)
}

@Composable
private fun YellowStart(text: String, onClick: () -> Unit) = YellowStart(text, isOn = true, onClick)

@Composable
private fun YellowStart(text: String, isOn: Boolean, onClick: () -> Unit) =
    BigButton(text, onClick, Modifier.fillMaxWidth(), Brand.Yellow, Brand.Navy, enabled = isOn)

@Composable
private fun SkipButton(meaning: String, onClick: () -> Unit) = Surface(onClick, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Color.White) {
    Column(Modifier.heightIn(min = 48.dp).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.start_skip), color = Brand.BlueText, style = MaterialTheme.typography.titleSmall)
        Text(meaning, color = Brand.SecondText, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ColumnScope.Welcome(user: UserSettings, phoneLanguage: String, actions: GuidedStartActions) {
    GuideHeading(stringResource(R.string.start_welcome), stringResource(R.string.start_welcome_text))
    ActionCard(R.drawable.ic_save, stringResource(R.string.start_import), stringResource(R.string.start_import_text), actions.onImport)
    LanguageField(
        user.global.language,
        stringResource(R.string.setting_language_phone, languageName(phoneLanguage)),
        onChange = { actions.onChange(user.global.copy(language = it)) },
        label = stringResource(R.string.start_language),
    )
    Text(stringResource(R.string.start_guide), style = MaterialTheme.typography.titleSmall)
    for (profile in user.profiles) {
        val text = when (profile.origin) {
            DefaultProfile.Facts -> stringResource(R.string.start_facts)
            DefaultProfile.History -> stringResource(R.string.start_history)
            DefaultProfile.Bunny -> stringResource(R.string.start_bunny)
            null -> profile.words
        }
        ChoiceCard(profile.name, text, profile.id == user.chosen.id) { actions.onChoose(profile) }
    }
    MinorsNotice()
}

/** One tap that saves the user a lot of others. */
@Composable
private fun ActionCard(@DrawableRes icon: Int, title: String, text: String, onClick: () -> Unit) =
    Surface(onClick, Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.BlueSoft, contentColor = Brand.Text) {
        Row(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            RoundIcon(icon, Brand.Blue, Color.White, 44)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                SmallText(text)
            }
        }
    }

@Composable
private fun RoundIcon(@DrawableRes icon: Int, color: Color, iconColor: Color, size: Int) =
    Box(Modifier.size(size.dp).background(color, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), contentDescription = null, Modifier.size((size / 2).dp), tint = iconColor)
    }

@Composable
private fun KeyHeading(step: StartStep) {
    class Texts(@param:DrawableRes val icon: Int, @param:StringRes val title: Int, @param:StringRes val text: Int)
    val texts = when (step) {
        StartStep.Voice -> Texts(R.drawable.ic_voice, R.string.start_voice, R.string.start_voice_text)
        StartStep.Search -> Texts(R.drawable.ic_search, R.string.start_search, R.string.start_search_text)
        StartStep.Weather -> Texts(R.drawable.ic_weather_sun_cloud, R.string.weather_title, R.string.start_weather_text)
        StartStep.Places -> Texts(R.drawable.ic_place, R.string.start_places, R.string.start_places_text)
        else -> Texts(R.drawable.ic_listen, R.string.start_stories, R.string.start_stories_text)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundIcon(texts.icon, Brand.BlueSoft, Brand.Blue, 60)
        Column(Modifier.weight(1f)) {
            SmallText(stringResource(if (step == StartStep.Stories) R.string.start_most_important else R.string.start_optional))
            Text(stringResource(texts.title), Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
        }
    }
    Text(stringResource(texts.text))
}

@Composable
private fun Services(chosen: AiService, onChoose: (AiService) -> Unit) = FlowRow(
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
) {
    for (service in AiService.FOR_STORIES) {
        val isChosen = service == chosen
        Surface(
            shape = CircleShape,
            color = if (isChosen) Brand.BlueSoft else Color.White,
            contentColor = if (isChosen) Brand.BlueText else Brand.Navy,
            border = if (isChosen) BorderStroke(2.dp, Brand.Blue) else BorderStroke(1.dp, Brand.Line),
        ) {
            Box(
                Modifier.selectable(isChosen, role = Role.RadioButton) { if (!isChosen) onChoose(service) }.heightIn(min = 48.dp).padding(horizontal = 11.dp),
                contentAlignment = Alignment.Center,
            ) { Text(service.title, style = MaterialTheme.typography.titleSmall) }
        }
    }
}

/** Green when nothing has to be paid, and yellow otherwise. */
@Composable
private fun Costs(service: AiService, global: GlobalSettings, money: Money) {
    val budget = global.budget(service)
    val (title, text) = when (service) {
        AiService.Claude, AiService.ChatGpt, AiService.DeepSeek -> {
            val limit = if (budget.amount == null) stringResource(R.string.start_paid_endless) else stringResource(R.string.start_paid_text, money.text(budget))
            stringResource(R.string.start_paid) to if (service == AiService.DeepSeek) limit + " " + stringResource(R.string.start_deepseek) else limit
        }
        AiService.Gemini -> stringResource(R.string.start_gemini) to stringResource(R.string.start_gemini_text)
        AiService.GoogleVoice -> stringResource(R.string.start_google) to
            stringResource(if (budget.amount == 0L) R.string.start_google_text else R.string.start_google_paid)
        AiService.Tavily -> stringResource(R.string.start_free) to stringResource(R.string.start_tavily_text)
        AiService.Geoapify -> stringResource(R.string.start_free) to stringResource(R.string.start_geoapify_text)
        AiService.OpenWeather -> stringResource(R.string.start_weather_free) to stringResource(R.string.start_weather_free_text)
    }
    val isPaid = service in setOf(AiService.Claude, AiService.ChatGpt, AiService.DeepSeek)
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = if (isPaid) Brand.YellowSoft else Brand.GreenSoft) {
        Column(Modifier.padding(14.dp), Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            SmallText(text)
        }
    }
}

@Composable
private fun ColumnScope.KeyField(model: KeysViewModel, notice: KeyNotice?, key: KeyStatus.Saved?) {
    val browser = LocalUriHandler.current
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    // The keyboard would hide what came out.
    LaunchedEffect(notice != null) { if (notice != null) focus.clearFocus() }
    Text(stringResource(R.string.start_get_key), style = MaterialTheme.typography.titleSmall)
    Surface(
        { browser.openUri(guideOf(model.service)) },
        Modifier.fillMaxWidth(),
        shape = CircleShape,
        color = Brand.Bubble,
        contentColor = Brand.Navy,
    ) {
        Row(Modifier.heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_guide_book), contentDescription = null, Modifier.size(20.dp))
            Text(stringResource(R.string.start_open_guide), style = MaterialTheme.typography.titleSmall)
        }
    }
    val label = stringResource(R.string.start_paste_key)
    Text(label, Modifier.clearAndSetSemantics {}, style = MaterialTheme.typography.titleSmall)
    val works = notice is KeyNotice.Tested && notice.problem == null
    val isWrong = notice != null && notice != KeyNotice.Testing && !works
    OutlinedSecureTextField(
        state = model.input,
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
        trailingIcon = {
            Surface(
                { scope.launch { model.paste(clipboard.getClipEntry()?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()) } },
                Modifier.padding(end = 6.dp),
                shape = MaterialTheme.shapes.small,
                color = Brand.BlueSoft,
                contentColor = Brand.BlueText,
            ) {
                Box(Modifier.heightIn(min = 46.dp).padding(horizontal = 18.dp), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.start_paste), style = MaterialTheme.typography.titleSmall)
                }
            }
        },
        isError = isWrong,
        textObfuscationMode = TextObfuscationMode.Hidden,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
        onKeyboardAction = { if (model.input.text.isNotEmpty()) model.tryOut() },
        colors = if (works) OutlinedTextFieldDefaults.colors(focusedBorderColor = Brand.Green, unfocusedBorderColor = Brand.Green) else OutlinedTextFieldDefaults.colors(),
        shape = MaterialTheme.shapes.small,
    )
    Text(
        when {
            notice != null -> noticeText(notice, model.service)
            key != null && model.input.text.isEmpty() -> stringResource(R.string.start_key_here, key.lastFour)
            else -> stringResource(R.string.start_key_hint)
        },
        Modifier.semantics { liveRegion = LiveRegionMode.Polite },
        color = if (works) Brand.Green else if (isWrong) Brand.RedText else Brand.SecondText,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun ColumnScope.Done(user: UserSettings, coming: ComingPhotos, photoWork: PhotoWorkState, actions: GuidedStartActions) {
    val global = user.global

    @Composable
    fun line(service: AiService, @StringRes title: Int, on: String, @StringRes off: Int, isWanted: Boolean = true) {
        val state by actions.keysOf(service).state.collectAsStateWithLifecycle()
        val hasProblem = (state.notices[null] as? KeyNotice.Tested)?.problem != null
        val hasKey = state.status(null) is KeyStatus.Saved
        val isReady = hasKey && !hasProblem && isWanted && service !in global.switchedOff
        val text = when {
            isReady -> on
            !hasKey -> stringResource(off)
            hasProblem -> stringResource(R.string.start_key_problem)
            else -> stringResource(R.string.start_switched_off)
        }
        ReadyLine(stringResource(title), text, isReady)
    }

    if (coming.total == 0) GuideHeading(stringResource(R.string.start_done), stringResource(R.string.start_done_text, user.chosen.name))
    else GuideHeading(stringResource(R.string.start_back), stringResource(if (coming.photos.isEmpty()) R.string.start_back_all else R.string.start_back_text))
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = Brand.Card) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(18.dp)) {
            if (coming.total > 0) {
                PhotosLine(coming, photoWork)
                if (coming.problem != null) Pill(stringResource(R.string.backup_choose_folder), actions.onPhotoFolder, color = Color.White)
            }
            ReadyLine(stringResource(R.string.start_wikipedia), stringResource(R.string.start_wikipedia_on), isReady = true)
            line(global.aiService, R.string.start_stories, stringResource(R.string.start_stories_on, global.aiService.title), R.string.start_stories_off)
            line(AiService.GoogleVoice, R.string.start_voice, stringResource(R.string.start_voice_on), R.string.start_voice_skip)
            line(global.searchService, R.string.start_search, stringResource(R.string.start_search_on), R.string.start_search_skip, isWanted = global.searchesInternet)
            line(AiService.Geoapify, R.string.start_places, stringResource(R.string.start_places_on), R.string.start_places_off)
            line(AiService.OpenWeather, R.string.weather_title, stringResource(R.string.start_weather_on), R.string.start_weather_skip)
        }
    }
    SmallText(stringResource(R.string.start_later))
}

/** Blue while some are still on their way. */
@Composable
private fun PhotosLine(coming: ComingPhotos, work: PhotoWorkState) = Row(
    Modifier.semantics(mergeDescendants = true) {},
    Arrangement.spacedBy(14.dp),
    Alignment.CenterVertically,
) {
    RoundIcon(
        if (coming.problem == null) R.drawable.ic_check else R.drawable.ic_off,
        if (coming.problem != null) Brand.FieldBorder else if (coming.photos.isEmpty()) Brand.Green else Brand.Blue,
        Color.White, 32,
    )
    Column(Modifier.weight(1f)) {
        Text(stringResource(R.string.start_photos), style = MaterialTheme.typography.titleMedium)
        SmallText(comingText(coming, work))
    }
}

@Composable
private fun ReadyLine(title: String, text: String, isReady: Boolean) = Row(
    Modifier.semantics(mergeDescendants = true) {},
    Arrangement.spacedBy(14.dp),
    Alignment.CenterVertically,
) {
    val state = stringResource(if (isReady) R.string.start_ready else R.string.start_not_ready)
    Box(Modifier.semantics { contentDescription = state }) {
        RoundIcon(if (isReady) R.drawable.ic_check else R.drawable.ic_off, if (isReady) Brand.Green else Brand.FieldBorder, Color.White, 32)
    }
    Column(Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        SmallText(text)
    }
}
