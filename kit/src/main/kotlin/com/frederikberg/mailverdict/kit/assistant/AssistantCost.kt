package com.frederikberg.mailverdict.kit.assistant

import java.text.NumberFormat
import java.util.Currency
import java.util.Locale

/** What the assistant's use cost, as the server prices it for display; tokens are what limit use. */
object AssistantCost {
    /** "€0.42": the same wording on every device whatever its language, as on the web. */
    fun euros(amount: Double): String =
        NumberFormat
            .getCurrencyInstance(Locale.forLanguageTag("en-IE"))
            .apply { currency = Currency.getInstance("EUR") }
            .format(amount)
}
