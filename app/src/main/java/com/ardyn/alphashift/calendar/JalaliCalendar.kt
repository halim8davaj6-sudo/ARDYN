package com.ardyn.alphashift.calendar

import android.icu.util.PersianCalendar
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
        fun today(): JalaliDate = from(Date())

        fun from(date: Date): JalaliDate {
            val calendar = PersianCalendar(TimeZone.getDefault(), ULocale("fa_IR"))
            calendar.time = date
            return JalaliDate(
                calendar.get(PersianCalendar.YEAR),
                calendar.get(PersianCalendar.MONTH) + 1,
                calendar.get(PersianCalendar.DAY_OF_MONTH)
            )
        }

        fun daysInMonth(year: Int, month: Int): Int {
            require(month in 1..12) { "Jalali month must be between 1 and 12." }
            val calendar = PersianCalendar(TimeZone.getTimeZone("UTC"), ULocale("fa_IR"))
            calendar.clear()
            calendar.set(PersianCalendar.YEAR, year)
            calendar.set(PersianCalendar.MONTH, month - 1)
            calendar.set(PersianCalendar.DAY_OF_MONTH, 1)
            return calendar.getActualMaximum(PersianCalendar.DAY_OF_MONTH)
        }
    }
}
