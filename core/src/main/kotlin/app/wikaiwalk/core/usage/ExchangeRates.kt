package app.wikaiwalk.core.usage

import app.wikaiwalk.core.WallClock
import app.wikaiwalk.core.storage.TextStore
import app.wikaiwalk.core.wiki.HttpClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException

/** How much one dollar was worth on a day, such as `2026-12-24`. */
@Serializable
data class Rate(val perDollar: Double, val date: String)

@Serializable
data class Rates(val byCurrency: Map<String, Rate>, val loadedAtMillis: Long) {
    fun perDollar(currency: String): Double? = if (currency == DOLLAR) 1.0 else byCurrency[currency]?.perDollar

    companion object {
        const val DOLLAR = "USD"
    }
}

/**
 * The exchange rates of central banks, collected by Frankfurter, without a key. The last ones are
 * saved, because the app must know them without internet too.
 */
class ExchangeRates(private val http: HttpClient, private val store: TextStore, private val clock: WallClock) {
    private val mutableRates = MutableStateFlow(read())
    val rates: StateFlow<Rates?> = mutableRates

    /** Asks for new ones when the last are older than half a day. False when that didn't work. */
    suspend fun refresh(): Boolean {
        val now = clock.epochMillis()
        if (rates.value?.let { now - it.loadedAtMillis in 0 until SEARCH_AGAIN_MILLIS } == true) return true
        val new = try {
            val answer = withTimeoutOrNull(LONGEST_WAIT_MILLIS) { http.get(ADDRESS) }?.takeIf { it.status == 200 } ?: return false
            json.decodeFromString<List<Line>>(answer.body)
        } catch (_: IOException) {
            return false
        } catch (_: IllegalArgumentException) {
            return false // For example the page of a hotel.
        }
        val usable = new.filter { it.base == Rates.DOLLAR && it.quote in CURRENCIES && it.rate > 0 && it.rate.isFinite() }
        if (usable.isEmpty()) return false
        // A currency that is missing today keeps its last rate.
        val all = rates.value?.byCurrency.orEmpty() + usable.associate { it.quote to Rate(it.rate, it.date) }
        val changed = Rates(all, now)
        store.write(FILE, json.encodeToString(changed))
        mutableRates.value = changed
        return true
    }

    private fun read(): Rates? = try {
        store.read(FILE)?.let { json.decodeFromString<Rates>(it) }
    } catch (_: IllegalArgumentException) {
        null
    }

    @Serializable
    private data class Line(val date: String, val base: String, val quote: String, val rate: Double)

    companion object {
        const val FILE = "exchange-rates.json"
        const val SOURCE = "frankfurter.dev"
        private const val SEARCH_AGAIN_MILLIS = 12 * 3_600_000L
        private const val LONGEST_WAIT_MILLIS = 15_000L
        private val json = Json { ignoreUnknownKeys = true }

        /** What the user can choose from. */
        val CURRENCIES = listOf(
            "AUD", "BRL", "CAD", "CHF", "CNY", "CZK", "DKK", "EUR", "GBP", "HKD", "HUF", "INR", "JPY", "KRW", "MXN",
            "NOK", "NZD", "PLN", "RON", "SEK", "SGD", "TRY", Rates.DOLLAR, "ZAR",
        )
        val ADDRESS = "https://api.frankfurter.dev/v2/rates?base=${Rates.DOLLAR}&quotes=" + (CURRENCIES - Rates.DOLLAR).joinToString(",")
    }
}
