package app.wikaiwalk.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import app.wikaiwalk.core.map.LanguageMap
import app.wikaiwalk.core.map.MapView
import app.wikaiwalk.core.map.NamedSpot
import app.wikaiwalk.core.map.Point
import java.io.IOException
import kotlin.coroutines.resume
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil
import org.maplibre.android.snapshotter.MapSnapshotter

/** Opens maps whose names can be in the user's language, see [LanguageMap]. */
interface LanguageMaps {
    /** The last part of a map could not be loaded. */
    val isMissing: StateFlow<Boolean>

    /** Null when this phone can't draw such a map. */
    fun open(context: Context): DrawnMap?

    /** A picture of such a map, [width] times [height] points, each of them [density] pixels wide. Null when that isn't possible, or not soon. */
    suspend fun picture(context: Context, style: String, view: MapView, width: Int, height: Int, density: Float): Bitmap?
}

/** A map that only shows. All taps and movements come from the app. Everything runs on the main thread. */
interface DrawnMap {
    val view: View

    /** As [LanguageMap.style] makes it. */
    fun show(style: String)
    fun moveTo(view: MapView)

    /** What has a name within [reach] of the [tap], in pixels of the screen. */
    fun spotsAt(tap: Point, reach: Double): List<NamedSpot>
    fun start()
    fun stop()
    fun close()
}

class MapLibreMaps(
    private val userAgent: String,
    /** What is in an area that the user has saved. Empty when there is nothing to draw. */
    private val inArea: (url: String) -> ByteArray?,
) : LanguageMaps {
    override val isMissing = MutableStateFlow(false)
    private var isPrepared = false

    /** Counts the networks, so that a late failure of an old one does not count for the new one. */
    @Volatile private var network = 0

    private fun prepare(context: Context) {
        if (isPrepared) return
        MapLibre.getInstance(context.applicationContext)
        HttpRequestUtil.setOkHttpClient(OkHttpClient.Builder().addInterceptor(::ask).build())
        followNetwork(context.applicationContext)
        isPrepared = true
    }

    override suspend fun picture(context: Context, style: String, view: MapView, width: Int, height: Int, density: Float): Bitmap? = try {
        prepare(context)
        // The names of the sources stand below it.
        val options = MapSnapshotter.Options(width, height).withPixelRatio(density).withStyleBuilder(Style.Builder().fromJson(style))
            .withCameraPosition(cameraOf(view)).withLogo(false).withAttribution(false)
        withTimeoutOrNull(LONGEST_PICTURE_MILLIS) {
            suspendCancellableCoroutine { wait ->
                val taker = MapSnapshotter(context.applicationContext, options)
                taker.start({ if (wait.isActive) wait.resume(it.bitmap) }, {
                    Log.w(TAG, "The map for a postcard can't be drawn: $it")
                    if (wait.isActive) wait.resume(null)
                })
                wait.invokeOnCancellation { taker.cancel() }
            }
        } ?: null.also { Log.w(TAG, "No map for a postcard, the usual pictures take its place") }
    } catch (e: LinkageError) {
        Log.w(TAG, "This phone can't draw the map", e)
        null
    } catch (e: RuntimeException) {
        currentCoroutineContext().ensureActive()
        Log.w(TAG, "The map for a postcard can't be drawn", e)
        null
    }

    override fun open(context: Context): DrawnMap? = try {
        prepare(context)
        MapLibreDrawing(context)
    } catch (_: LinkageError) {
        null // The app brings the drawing code only for the usual processors.
    } catch (_: RuntimeException) {
        null
    }

    /**
     * Without a network, the library would wait in silence. Told that there is one, it tries, and the app knows
     * that a part is missing. Told again with each new network, it asks at once for what is still missing.
     */
    private fun followNetwork(context: Context) {
        MapLibre.setConnected(true)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                this@MapLibreMaps.network++
                isMissing.value = false
                MapLibre.setConnected(true)
            }
        }
        context.getSystemService(ConnectivityManager::class.java)
            .registerDefaultNetworkCallback(callback, Handler(Looper.getMainLooper()))
    }

    /** The library asks again by itself after a failure. */
    private fun ask(chain: Interceptor.Chain): Response {
        val before = network
        val answer = try {
            chain.proceed(chain.request().newBuilder().header("User-Agent", userAgent).build())
        } catch (e: IOException) {
            if (!chain.call().isCanceled()) inArea(chain.request().url.toString())?.let { return saved(chain.request(), it) }
            // Parts that are no longer on the screen are given up. That is no failure.
            if (!chain.call().isCanceled() && before == network) isMissing.value = true
            throw e
        }
        // A server in trouble doesn't hide what is saved.
        if (answer.code == 429 || answer.code >= 500) inArea(chain.request().url.toString())?.let {
            answer.close()
            return saved(chain.request(), it)
        }
        // There is nothing in the middle of an ocean.
        isMissing.value = answer.code >= 400 && answer.code != 404
        return answer
    }

    /** The library asks for it again after some minutes, and by then the internet may be back. */
    private fun saved(request: Request, bytes: ByteArray) = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
        .code(if (bytes.isEmpty()) 204 else 200).message("Saved").header("Cache-Control", "max-age=600")
        .body(bytes.toResponseBody()).build()
}

private const val LONGEST_PICTURE_MILLIS = 15_000L
private const val TAG = "LanguageMaps"

private fun cameraOf(view: MapView) = CameraPosition.Builder().target(LatLng(view.latitude, view.longitude))
    .zoom(view.zoom - LanguageMap.ZOOM_DIFFERENCE).bearing(view.turn).tilt(0.0).build()

private class MapLibreDrawing(context: Context) : DrawnMap {
    override val view = org.maplibre.android.maps.MapView(
        context,
        MapLibreMapOptions.createFromAttributes(context)
            // Moves together with the pins, which the app draws on top.
            .textureMode(true)
            .compassEnabled(false).logoEnabled(false).attributionEnabled(false),
    )
    private var map: MapLibreMap? = null
    private var style: String? = null
    private var nameLayers = emptyArray<String>()
    private var place: MapView? = null
    private var isClosed = false

    init {
        // The list says the same, and the pins lie on top.
        view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        view.onCreate(null)
        view.getMapAsync {
            if (isClosed) return@getMapAsync
            it.uiSettings.setAllGesturesEnabled(false)
            map = it
            place?.let(::moveTo)
            style?.let(::show)
        }
    }

    override fun show(style: String) {
        this.style = style
        nameLayers = LanguageMap.nameLayers(style).toTypedArray()
        map?.setStyle(Style.Builder().fromJson(style))
    }

    override fun moveTo(view: MapView) {
        place = view
        map?.moveCamera(CameraUpdateFactory.newCameraPosition(cameraOf(view)))
    }

    override fun spotsAt(tap: Point, reach: Double): List<NamedSpot> {
        val map = map ?: return emptyList()
        if (nameLayers.isEmpty()) return emptyList()
        val around = RectF((tap.x - reach).toFloat(), (tap.y - reach).toFloat(), (tap.x + reach).toFloat(), (tap.y + reach).toFloat())
        return map.queryRenderedFeatures(around, *nameLayers).map { feature ->
            val fields = feature.properties()?.entrySet().orEmpty().filter { it.value.isJsonPrimitive }.associate { it.key to it.value.asString }
            val at = (feature.geometry() as? org.maplibre.geojson.Point)?.let { map.projection.toScreenLocation(LatLng(it.latitude(), it.longitude())) }
            NamedSpot(fields, at?.let { Point(it.x.toDouble(), it.y.toDouble()) })
        }
    }

    override fun start() {
        view.onStart()
        view.onResume()
    }

    override fun stop() {
        view.onPause()
        view.onStop()
    }

    override fun close() {
        isClosed = true
        map = null
        view.onDestroy()
    }
}
