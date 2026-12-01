package com.ardyn.alphashift.calendar

import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import java.util.Date

/**
 * Solar Hijri date utilities backed by Android ICU's Persian calendar.
 * The app's minSdk is 26, so android.icu is available on every supported device.
 */
data class JalaliDate(val year: Int, val month: Int, val day: Int) {
    fun formatted(): String = "%04d/%02d/%02d".format(year, month, day)

    companion object {
        private val persianLocale = ULocale("fa_IR@calendar=persian")

        private fun newPersianCalendar(timeZone: TimeZone): Calendar =
            Calendar.getInstance(timeZone, persianLocale)

        fun today(): JalaliDate = from(Date())

        fun from(date: Date): JalaliDate {
            val calendar = newPersianCalendar(TimeZone.getDefault())
            calendar.time = date
            return JalaliDate(
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH) + 1,
                calendar.get(Calendar.DAY_OF_MONTH)
            )
        }

        fun daysInMonth(year: Int, month: Int): Int {
            require(month in 1..12) { "Jalali month must be between 1 and 12." }
            val calendar = newPersianCalendar(TimeZone.getTimeZone("UTC"))
            calendar.clear()
            calendar.set(Calendar.YEAR, year)
            calendar.set(Calendar.MONTH, month - 1)
            calendar.set(Calendar.DAY_OF_MONTH, 1)
            return calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
        }
    }
}
