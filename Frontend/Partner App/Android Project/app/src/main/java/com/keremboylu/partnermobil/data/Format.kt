package com.keremboylu.partnermobil.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object Format {
    private val nicosia: ZoneId = ZoneId.of("Europe/Nicosia")

    fun parse(value: String?): Instant? = value?.let { runCatching { Instant.parse(it) }.getOrNull() }

    /** TRY like ₺95, or ₺95.50 when there are kuruş. */
    fun money(value: Double?): String {
        if (value == null) return "–"
        return if (value == Math.rint(value)) "₺${value.toLong()}" else String.format(Locale.US, "₺%.2f", value)
    }

    fun number(value: Double): String =
        if (value == Math.rint(value)) value.toLong().toString() else value.toString()

    fun time(instant: Instant?): String =
        instant?.let { DateTimeFormatter.ofPattern("HH:mm").withZone(nicosia).format(it) } ?: ""

    fun dateTime(instant: Instant?): String =
        instant?.let { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withZone(nicosia).format(it) } ?: ""

    fun isToday(instant: Instant?): Boolean =
        instant != null && instant.atZone(nicosia).toLocalDate() == LocalDate.now(nicosia)
}
