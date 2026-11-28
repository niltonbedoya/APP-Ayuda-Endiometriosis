package com.ayudaendo.app.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.ayudaendo.app.R
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * Locale of the resource set in use (`R.string.content_locale`), so formatted dates and month
 * names always match the language of the surrounding copy, whatever the device language is.
 */
@Composable
fun contentLocale(): Locale {
    val tag = stringResource(R.string.content_locale)
    return remember(tag) { Locale.forLanguageTag(tag) }
}

/** "28 de noviembre de 2026". */
@Composable
fun longDateFormatter(): DateTimeFormatter {
    val locale = contentLocale()
    return remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale) }
}
