package app.wikaiwalk.core.usage

import app.wikaiwalk.core.ai.AiService
import app.wikaiwalk.core.sights.CreditMeter
import app.wikaiwalk.core.voice.CharacterMeter
import kotlinx.serialization.Serializable

/**
 * What a service may use: money in a month, or a number of things when nobody knows a price.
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

        fun dollars(dollars: Int) = Budget(dollars * 100L, Rates.DOLLAR, dollars * 1_000_000L)

        private fun toMicroDollars(hundredths: Long, rate: Double) = (hundredths * 10_000 / rate).toLong()
    }
}

/** Google charges by the character, after the free ones. */
const val MICRO_DOLLARS_PER_CHARACTER = 30L

/** What Google's voice has cost in a month. */
fun voiceCosts(characters: Long): Long = (characters - CharacterMeter.FREE).coerceAtLeast(0) * MICRO_DOLLARS_PER_CHARACTER

/** The most that the service may use, in the unit of its meter. */
fun Budget.limitOf(service: AiService, rates: Rates?): Long = when (service) {
    AiService.Claude, AiService.ChatGpt, AiService.Gemini -> if (amount == null) Long.MAX_VALUE else microDollars(rates)
    AiService.Own -> amount ?: Long.MAX_VALUE
    AiService.GoogleVoice -> microDollars(rates).let {
        if (it <= 0) CharacterMeter.LIMIT else CharacterMeter.FREE + it / MICRO_DOLLARS_PER_CHARACTER
    }
    AiService.Geoapify -> (amount ?: CreditMeter.LIMIT).coerceIn(0, CreditMeter.LIMIT)
}
