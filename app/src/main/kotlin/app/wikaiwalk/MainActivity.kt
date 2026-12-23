package app.wikaiwalk

import android.Manifest.permission.ACCESS_COARSE_LOCATION
import android.Manifest.permission.ACCESS_FINE_LOCATION
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.wikaiwalk.core.AppVersion
import app.wikaiwalk.core.location.LocationPermission
import app.wikaiwalk.core.location.LocationStatus
import app.wikaiwalk.location.LocationSection
import app.wikaiwalk.log.WalkLogSection
import app.wikaiwalk.tour.TourSection
import app.wikaiwalk.tour.TourService
import app.wikaiwalk.voice.StorySection
import app.wikaiwalk.wiki.NearbySection

class MainActivity : ComponentActivity() {
    private val model: MainViewModel by viewModels { MainViewModel.Factory }

    private val locationQuestion = registerForActivityResult(RequestMultiplePermissions()) {
        model.onPermissionAnswered()
        checkLocationPermission()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val version = AppVersion(name = BuildConfig.VERSION_NAME, code = BuildConfig.VERSION_CODE)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                val state by model.state.collectAsStateWithLifecycle()
                StartScreen(version) {
                    LocationSection(
                        permission = state.permission,
                        status = state.location,
                        onAskPermission = {
                            locationQuestion.launch(arrayOf(ACCESS_FINE_LOCATION, ACCESS_COARSE_LOCATION))
                        },
                        onOpenAppSettings = {
                            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                        },
                        onOpenLocationSettings = { open(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) },
                    )
                    val tour by model.tourState.collectAsStateWithLifecycle()
                    if (state.permission == LocationPermission.Precise || tour.tour.isRunning) {
                        TourSection(
                            state = tour,
                            onStart = {
                                model.tour.start()
                                TourService.start(this@MainActivity)
                            },
                            onContinue = {
                                model.tour.continueInterrupted()
                                TourService.start(this@MainActivity)
                            },
                            onForget = model.tour::forgetInterrupted,
                            onPause = model.tour::pause,
                            onResume = model.tour::resume,
                            onStop = model.tour::stop,
                        )
                    }
                    val story by model.story.collectAsStateWithLifecycle()
                    val speed by model.speed.collectAsStateWithLifecycle()
                    StorySection(
                        state = story,
                        speed = speed,
                        isTour = tour.tour.isRunning,
                        onPause = model.tour::pause,
                        onResume = model.tour::resume,
                        onRepeat = model.tour::repeat,
                        onNext = model.tour::next,
                        onStop = model.tour::stop,
                        onSpeed = model::onSpeed,
                        onInstallVoice = { open(Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA)) },
                    )
                    if (state.location is LocationStatus.Found) {
                        NearbySection(
                            state.nearby,
                            state.spots,
                            onOpenArticle = { open(Intent(Intent.ACTION_VIEW, it.url.toUri())) },
                            onListen = {
                                model.tour.listen(it)
                                TourService.start(this@MainActivity)
                            },
                        )
                    }
                    val writesWalkLog by model.writesWalkLog.collectAsStateWithLifecycle()
                    val hasWalkLog by model.walkLog.exists.collectAsStateWithLifecycle()
                    WalkLogSection(
                        isOn = writesWalkLog,
                        exists = hasWalkLog,
                        onSwitch = model::onWalkLog,
                        onShare = { open(model.walkLog.shareIntent(getString(R.string.log_share))) },
                        onDelete = model.walkLog::delete,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // The user may come back from the phone's settings.
        checkLocationPermission()
    }

    private fun checkLocationPermission() = model.onPermissionChecked(
        preciseGranted = checkSelfPermission(ACCESS_FINE_LOCATION) == PERMISSION_GRANTED,
        approximateGranted = checkSelfPermission(ACCESS_COARSE_LOCATION) == PERMISSION_GRANTED,
        mayExplain = shouldShowRequestPermissionRationale(ACCESS_FINE_LOCATION),
    )

    private fun open(page: Intent) {
        try {
            startActivity(page)
        } catch (e: ActivityNotFoundException) {
            Log.w("MainActivity", "This phone has no app for this", e)
        }
    }
}
