package app.wikaiwalk.core.usage

import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.search.SearchMeter
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.voice.CharacterMeter
import app.wikaiwalk.core.weather.WeatherMeter
import kotlinx.serialization.Serializable

/**
 * What a service may use: money in a month, or a number of things that are free.
 * It keeps the currency it was typed in, so that a round number stays round.
 */
@Serializable
data class Budget(
    /** In hundredths for money. Null means that there is no limit. */
    val amount: Long?,
    /** Null means that [amount] is not money. */
    val currency: String? = null,
    /** The same money in millionths of a dollar, by the rate of the day it was typed. */
    val microDollars: Long = 0,
) {
    /** By the rate of today, or that of the day it was typed. */
    fun microDollars(rates: Rates?): Long {
        val rate = currency?.let { rates?.perDollar(it) } ?: return microDollars
        return toMicroDollars(amount ?: 0, rate)
    }

    companion object {
        val NONE = Budget(null)

        /** Null when there is no rate for the [currency] yet. */
        fun money(hundredths: Long, currency: String, rates: Rates?): Budget? {
            val rate = rates?.perDollar(currency) ?: if (currency == Rates.DOLLAR) 1.0 else return null
            return Budget(hundredths, currency, toMicroDollars(hundredths, rate))
        }

        /** Five a month in the user's currency, or a round number of about the same worth where money has more zeros. Five dollars for the others. */
        fun usual(currency: String) = USUAL[currency]?.let { Budget(it * 100L, currency, 5_000_000) } ?: dollars(5)

        private val USUAL = mapOf(
            "AUD" to 5, "CAD" to 5, "CHF" to 5, "EUR" to 5, "GBP" to 5, "NZD" to 5, "SGD" to 5, Rates.DOLLAR to 5,
            "BRL" to 20, "PLN" to 20, "RON" to 20, "CNY" to 50, "DKK" to 50, "HKD" to 50, "NOK" to 50, "SEK" to 50,
            "CZK" to 100, "MXN" to 100, "ZAR" to 100, "TRY" to 200, "INR" to 500, "JPY" to 500, "HUF" to 1500, "KRW" to 5000,
        )

        fun dollars(dollars: Int) = Budget(dollars * 100L, Rates.DOLLAR, dollars * 1_000_000L)

        private fun toMicroDollars(hundredths: Long, rate: Double) = (hundredths * 10_000 / rate).toLong()
    }
}

/** When somebody last compared all prices in this app with the pages of the services. */
const val PRICES_CHECKED = "2026-12-26"

/** Google charges by the character, after the free ones. */
const val MICRO_DOLLARS_PER_CHARACTER = 30L

/** What Google's voice has cost in a month. */
fun voiceCosts(characters: Long): Long = (characters - CharacterMeter.FREE).coerceAtLeast(0) * MICRO_DOLLARS_PER_CHARACTER

/** The most that the service may use, in the unit of its meter. */
fun Budget.limitOf(service: AiService, rates: Rates?): Long = when (service) {
    AiService.Claude, AiService.ChatGpt, AiService.Gemini, AiService.DeepSeek -> if (amount == null) Long.MAX_VALUE else microDollars(rates)
    AiService.GoogleVoice -> microDollars(rates).let {
        if (it <= 0) CharacterMeter.LIMIT else CharacterMeter.FREE + it / MICRO_DOLLARS_PER_CHARACTER
    }
    AiService.Tavily -> (amount ?: SearchMeter.LIMIT).coerceIn(0, SearchMeter.LIMIT)
    AiService.Geoapify -> (amount ?: CreditMeter.LIMIT).coerceIn(0, CreditMeter.LIMIT)
    AiService.OpenWeather -> (amount ?: WeatherMeter.LIMIT).coerceIn(0, WeatherMeter.LIMIT)
}
