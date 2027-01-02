package app.wikaiwalk.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.MainActivity
import app.wikaiwalk.Pages
import app.wikaiwalk.ai.AiServiceSetting
import app.wikaiwalk.ai.KeySetting
import app.wikaiwalk.ai.ModelSetting
import app.wikaiwalk.ai.keyStatus
import app.wikaiwalk.core.AppVersion
import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.core.settings.GlobalSettings
import app.wikaiwalk.core.settings.UserSettings
import app.wikaiwalk.core.usage.Currencies
import app.wikaiwalk.core.usage.Rates
import app.wikaiwalk.location.PositionDetails
import app.wikaiwalk.location.coordinates
import app.wikaiwalk.photo.WeatherSetting
import app.wikaiwalk.search.SearchSetting
import app.wikaiwalk.share.BackupStep
import app.wikaiwalk.sights.SightsSetting
import app.wikaiwalk.usage.GlobalCurrency
import app.wikaiwalk.usage.UsageDetails
import app.wikaiwalk.usage.UsageSummary
import app.wikaiwalk.voice.shortVoiceName
import app.wikaiwalk.walk.TourSetting
import app.wikaiwalk.walk.VibrationSetting
import java.util.Locale
import kotlinx.coroutines.flow.first

/** The guided start and the global settings, with everything that they need from the rest of the app. */
internal class SettingsPages(activity: MainActivity) : Pages(activity) {
    @Composable
    fun GuidedStart(user: UserSettings) {
        val rates by app.exchange.rates.collectAsStateWithLifecycle()
        val coming by app.photoReturn.state.collectAsStateWithLifecycle()
        val photoWork by app.photoWork.state.collectAsStateWithLifecycle()
        // The prices of the next steps are in the currency chosen here.
        val currency = user.effective(options.phoneLanguage()).currency
        LaunchedEffect(currency) { if (currency != Rates.DOLLAR) app.exchange.refresh(currency) }
        GuidedStartScreen(
            app.guidedStart,
            user,
            options.phoneLanguage(),
            app.money(rates),
            coming,
            photoWork,
            GuidedStartActions(activity::keysOf, apps::chooseFile, options::chooseGuide, options::changeGlobal, options::showMap) { sharing.chooseFolder(BackupStep.Photos) },
        )
    }

    /** Every topic opens in place, so this is one page. */
    @Composable
    fun GlobalSettings(version: AppVersion, user: UserSettings) {
        val global = user.global
        val now = user.effective(options.phoneLanguage())
        val currency = now.currency
        val state by model.state.collectAsStateWithLifecycle()
        val rates by app.exchange.rates.collectAsStateWithLifecycle()
        val googleKeys = keysOf(AiService.GoogleVoice)
        val google by googleKeys.state.collectAsStateWithLifecycle()
        val aiKeys = keysOf(global.aiService)
        // With a key there are more voices to choose from.
        LaunchedEffect(google.statuses, global.switchedOff) { voices.onPhoneChanged() }
        SettingsScreen(
            version = version,
            global = global,
            phoneLanguage = options.phoneLanguage(),
            openTopic = options.page,
            openRow = options.row,
            onTopic = options::toggle,
            onRow = options::toggle,
            onChange = options::changeGlobal,
            onInstructions = options::editInstructions,
            onPrompt = options::openPrompt,
            onReset = options::resetGlobal,
            onBackup = { options.open(Page.Backup) },
            onAreas = { options.open(Page.Areas) },
            onGuidedStart = app.guidedStart::startAgain,
            onLegal = { options.open(Page.Legal) },
            onClose = options::close,
            parts = SettingsParts(
                usageBars = { UsageSummary(app.usage, global, currency, app.exchange, rates, hasKey = { hasKey(it) }) },
                usage = {
                    UsageDetails(
                        usage = app.usage,
                        global = global,
                        currency = currency,
                        exchange = app.exchange,
                        accounts = app.liveAccounts,
                        hasKey = { hasKey(it) },
                        priceOf = { if (it in AiService.FOR_STORIES) app.modelOf(it).price else null },
                        onChange = options::changeGlobal,
                    )
                },
                currency = { GlobalCurrency(global.currency, Currencies.usual(now.language, Locale.getDefault().country), user.chosen, app.exchange) { options.changeGlobal(global.copy(currency = it)) } },
                service = { AiServiceSetting(global, options::changeGlobal) },
                model = { ModelSetting(global, app.money, options::changeGlobal) },
                keyStatus = { keyStatus(keysOf(it), profile = null) },
                key = { KeySetting(aiKeys, profile = null) },
                voiceName = { shortVoiceName(voices, it, global.voices[it], global.voiceGender) },
                voice = { activity.voicePages.GlobalVoice(global, user.languages(options.phoneLanguage())) },
                pitch = { activity.voicePages.GlobalPitch(global, user.languages(options.phoneLanguage()).first()) },
                google = { KeySetting(googleKeys, profile = null) },
                position = when (val location = state.location) {
                    is LocationStatus.Found -> location.position
                    is LocationStatus.Lost -> location.last
                    else -> null
                }?.let { coordinates(it) },
                positionDetails = { PositionDetails(state.location) },
                tour = { TourSetting(global, app.stepSource.isThere, global.countsSteps == true && app.mayCountSteps.collectAsStateWithLifecycle().value, activity::countSteps, options::changeGlobal) },
                vibration = { VibrationSetting(global, app.vibrator, { apps.open(Intent(Settings.ACTION_SOUND_SETTINGS)) }, options::changeGlobal) },
                sights = { SightsSetting(keysOf(AiService.Geoapify), global, options::changeGlobal) },
                aiSearch = { SearchSetting(keysOf(global.searchService), global, options::changeGlobal) },
                weather = { WeatherSetting(keysOf(AiService.OpenWeather), app.photoWeather, app.mapWeather, global, options::changeGlobal) },
                country = {
                    val cost = app.money(rates).text(app.modelOf(global.aiService).price.of(COUNTRY_PAGE))
                    CountryRenewalSetting(global.countryRenewal, cost, global.model(global.aiService).title, app.wallClock::epochMillis) {
                        options.changeGlobal(global.copy(countryRenewal = it))
                    }
                },
                sources = { SourcesSetting(options.addresses, options::typeAddress, options::saveAddress, options::resetAddress) },
            ),
        )
    }
}
