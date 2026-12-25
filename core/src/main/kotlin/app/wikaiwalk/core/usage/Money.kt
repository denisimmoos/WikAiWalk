package app.wikaiwalk.core.usage

import java.math.BigDecimal
import java.util.Currency
import java.util.Locale

/** Writes money in the [chosen] currency, or in dollars as long as there is no rate for it. */
class Money(private val rates: Rates?, chosen: String) {
    val currency: String = if (rates?.perDollar(chosen) != null) chosen else Rates.DOLLAR
    private val rate = rates?.perDollar(currency) ?: 1.0
    private val digits = Currency.getInstance(currency).defaultFractionDigits

    fun text(microDollars: Long): String {
        val amount = microDollars / 1_000_000.0 * rate
        val smallest = if (digits == 0) 1.0 else 0.01
        return if (amount > 0 && amount < smallest) "less than ${write(smallest)}" else write(amount)
    }

    /** Exactly as it was typed, if that was in this currency. */
    fun text(budget: Budget): String =
        if (budget.currency == currency) write((budget.amount ?: 0) / 100.0) else text(budget.microDollars(rates))

    /** For a field to type in. */
    fun plain(budget: Budget): String {
        val amount = if (budget.currency == currency) (budget.amount ?: 0) / 100.0 else budget.microDollars(rates) / 1_000_000.0 * rate
        return String.format(Locale.ROOT, "%.2f", amount).removeSuffix(".00")
    }

    private fun write(amount: Double) = currency + String.format(Locale.ENGLISH, " %,.${digits}f", amount)

    companion object {
        private val AMOUNT = Regex("""\d{1,9}([.,]\d{0,2})?""")

        /** "7.5" and "7,5" are both 750. Null when it is no amount. */
        fun hundredths(typed: String): Long? =
            typed.trim().takeIf(AMOUNT::matches)?.replace(',', '.')?.let { BigDecimal(it).movePointRight(2).toLong() }
    }
}
