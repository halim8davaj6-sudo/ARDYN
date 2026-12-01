package com.ardyn.alphashift.shift

import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import com.ardyn.alphashift.domain.ShiftEntry
import java.util.Locale

/**
 * Reference calculator for the 115 emergency workplace.
 *
 * It separates physical attendance from productivity-adjusted credited time.
 * This is a planning/reporting calculation, not an approved payroll result:
 * personal eligibility and the employer's detailed implementation must be verified.
 */
data class ProductivityTimeWindow(
    val startMinute: Int,
    val endMinute: Int
) {
    init {
        require(startMinute in 0 until 1440)
        require(endMinute in 0 until 1440)
        require(startMinute != endMinute) { "A time window cannot be empty or 24 hours long." }
    }

    fun contains(minuteOfDay: Int): Boolean =
        if (startMinute < endMinute) {
            minuteOfDay >= startMinute && minuteOfDay < endMinute
        } else {
            minuteOfDay >= startMinute || minuteOfDay < endMinute
        }
}

data class Emergency115ProductivityPolicy(
    /** User-confirmed 115 night-shift window: 19:30 through 07:30 next day. */
    val nightWindow: ProductivityTimeWindow = ProductivityTimeWindow(19 * 60 + 30, 7 * 60 + 30),
    /** Optional afternoon window. Disabled until the employer confirms its exact hours. */
    val eveningWindow: ProductivityTimeWindow? = null,
    val nightOrHolidayMultiplier: Double = 1.5,
    val eveningMultiplier: Double = 1.2
) {
    init {
        require(nightOrHolidayMultiplier >= 1.0)
        require(eveningMultiplier >= 1.0)
    }
}

data class Emergency115ShiftProductivity(
    val shiftId: String,
    val actualMinutes: Int,
    val nightMinutes: Int,
    val officialHolidayMinutes: Int,
    val nightAndHolidayOverlapMinutes: Int,
    val eveningOnlyMinutes: Int,
    /** Extra credited minutes over physical attendance; overlapping rules are never compounded. */
    val productivityBonusMinutes: Int,
    val creditedMinutes: Int
)

data class Emergency115MonthlyProductivity(
    val year: Int,
    val month: Int,
    val workplaceId: String,
    val actualMinutes: Int,
    val nightMinutes: Int,
    val officialHolidayMinutes: Int,
    val nightAndHolidayOverlapMinutes: Int,
    val eveningOnlyMinutes: Int,
    val productivityBonusMinutes: Int,
    val creditedMinutes: Int,
    val requiredMinutes: Int?,
    val balanceAgainstRequiredMinutes: Int?,
    /** Always false until HR/payroll confirms the employee's legal eligibility and local policy. */
    val approvedForPayroll: Boolean = false
)

/**
 * Splits every shift into real local minutes, including midnight crossings, then
 * classifies each minute using its actual Solar Hijri date and time.
 *
 * Confirmed holiday dates must use yyyy/MM/dd. Estimated lunar holidays must not
 * be included in this set. A minute that is both night and holiday receives 1.5
 * once, not 1.5 × 1.5.
 */
object Emergency115ProductivityCalculator {
    const val WORKPLACE_ID = "emergency-115"

    fun calculateShift(
        entry: ShiftEntry,
        confirmedHolidayDates: Set<String>,
        policy: Emergency115ProductivityPolicy = Emergency115ProductivityPolicy()
    ): Emergency115ShiftProductivity {
        require(entry.workplaceId == WORKPLACE_ID) { "This calculator only accepts Emergency 115 shifts." }
        if (entry.code.name == "OFF" || entry.code.name == "H" || entry.code.name == "S") {
            return Emergency115ShiftProductivity(entry.id, 0, 0, 0, 0, 0, 0, 0)
        }

        val startMinute = parseTime(entry.start)
        val duration = ShiftCalculator.grossDuration(entry.start, entry.end)
        require(entry.breakMinutes <= duration) { "Break cannot exceed shift duration." }
        // 115 templates have no break. For a manually entered break, it is conservatively
        // removed from the end of the interval until a precise break timestamp is recorded.
        val actualMinutes = duration - entry.breakMinutes
        val startMillis = jalaliStartMillis(entry.jalaliDate, startMinute)

        var night = 0
        var holiday = 0
        var overlap = 0
        var eveningOnly = 0
        var bonus = 0

        val calendar = Calendar.getInstance(
            TimeZone.getTimeZone("UTC"),
            ULocale("fa_IR@calendar=persian")
        )
        for (offset in 0 until actualMinutes) {
            calendar.timeInMillis = startMillis + offset * 60_000L
            val dateKey = String.format(
                Locale.ROOT,
                "%04d/%02d/%02d",
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH) + 1,
                calendar.get(Calendar.DAY_OF_MONTH)
            )
            val minuteOfDay = calendar.get(Calendar.HOUR_OF_DAY) * 60 +
                calendar.get(Calendar.MINUTE)
            val isNight = policy.nightWindow.contains(minuteOfDay)
            val isHoliday = dateKey in confirmedHolidayDates
            val isEvening = policy.eveningWindow?.contains(minuteOfDay) == true

            if (isNight) night++
            if (isHoliday) holiday++
            if (isNight && isHoliday) overlap++

            // Highest applicable multiplier wins. No stacking for night + holiday.
            val multiplier = when {
                isNight || isHoliday -> policy.nightOrHolidayMultiplier
                isEvening -> policy.eveningMultiplier
                else -> 1.0
            }
            if (isEvening && !isNight && !isHoliday) eveningOnly++
            bonus += (multiplier - 1.0).toInt() * 0 // keep fractional multipliers exact below
        }

        // Calculate weighted minutes in hundredths to preserve the 1.2 evening coefficient.
        var weightedHundredths = 0L
        for (offset in 0 until actualMinutes) {
            calendar.timeInMillis = startMillis + offset * 60_000L
            val dateKey = String.format(
                Locale.ROOT,
                "%04d/%02d/%02d",
                calendar.get(Calendar.YEAR),
                calendar.get(Calendar.MONTH) + 1,
                calendar.get(Calendar.DAY_OF_MONTH)
            )
            val minuteOfDay = calendar.get(Calendar.HOUR_OF_DAY) * 60 +
                calendar.get(Calendar.MINUTE)
            val isNight = policy.nightWindow.contains(minuteOfDay)
            val isHoliday = dateKey in confirmedHolidayDates
            val isEvening = policy.eveningWindow?.contains(minuteOfDay) == true
            val multiplier = when {
                isNight || isHoliday -> policy.nightOrHolidayMultiplier
                isEvening -> policy.eveningMultiplier
                else -> 1.0
            }
            weightedHundredths += (multiplier * 100.0).toLong()
        }
        val creditedMinutes = ((weightedHundredths + 50L) / 100L).toInt()
        bonus = creditedMinutes - actualMinutes

        return Emergency115ShiftProductivity(
            shiftId = entry.id,
            actualMinutes = actualMinutes,
            nightMinutes = night,
            officialHolidayMinutes = holiday,
            nightAndHolidayOverlapMinutes = overlap,
            eveningOnlyMinutes = eveningOnly,
            productivityBonusMinutes = bonus,
            creditedMinutes = creditedMinutes
        )
    }

    fun calculateMonth(
        entries: Iterable<ShiftEntry>,
        year: Int,
        month: Int,
        confirmedHolidayDates: Set<String>,
        requiredMinutes: Int? = null,
        policy: Emergency115ProductivityPolicy = Emergency115ProductivityPolicy()
    ): Emergency115MonthlyProductivity {
        require(month in 1..12)
        val results = entries.asSequence()
            .filter { it.workplaceId == WORKPLACE_ID }
            .filter {
                val parts = it.jalaliDate.split("/")
                parts.size == 3 && parts[0].toIntOrNull() == year &&
                    parts[1].toIntOrNull() == month
            }
            .map { calculateShift(it, confirmedHolidayDates, policy) }
            .toList()

        val actual = results.sumOf { it.actualMinutes }
        val credited = results.sumOf { it.creditedMinutes }
        return Emergency115MonthlyProductivity(
            year = year,
            month = month,
            workplaceId = WORKPLACE_ID,
            actualMinutes = actual,
            nightMinutes = results.sumOf { it.nightMinutes },
            officialHolidayMinutes = results.sumOf { it.officialHolidayMinutes },
            nightAndHolidayOverlapMinutes = results.sumOf { it.nightAndHolidayOverlapMinutes },
            eveningOnlyMinutes = results.sumOf { it.eveningOnlyMinutes },
            productivityBonusMinutes = credited - actual,
            creditedMinutes = credited,
            requiredMinutes = requiredMinutes,
            balanceAgainstRequiredMinutes = requiredMinutes?.let { credited - it }
        )
    }

    private fun jalaliStartMillis(date: String, minuteOfDay: Int): Long {
        require(date.matches(Regex("""\d{4}/\d{2}/\d{2}"""))) {
            "Date must use Solar Hijri yyyy/MM/dd."
        }
        val (year, month, day) = date.split("/").map(String::toInt)
        val calendar = Calendar.getInstance(
            TimeZone.getTimeZone("UTC"),
            ULocale("fa_IR@calendar=persian")
        )
        calendar.isLenient = false
        calendar.clear()
        calendar.set(Calendar.YEAR, year)
        calendar.set(Calendar.MONTH, month - 1)
        calendar.set(Calendar.DAY_OF_MONTH, day)
        calendar.set(Calendar.HOUR_OF_DAY, minuteOfDay / 60)
        calendar.set(Calendar.MINUTE, minuteOfDay % 60)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    private fun parseTime(value: String): Int {
        require(value.matches(Regex("""(?:[01]\d|2[0-3]):[0-5]\d"""))) {
            "Time must use HH:mm."
        }
        val (hour, minute) = value.split(":").map(String::toInt)
        return hour * 60 + minute
    }
}
