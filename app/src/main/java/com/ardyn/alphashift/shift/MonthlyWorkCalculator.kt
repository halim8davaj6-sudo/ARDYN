package com.ardyn.alphashift.shift

import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import com.ardyn.alphashift.domain.ShiftEntry
import java.util.Locale

/**
 * Monthly work calculations for ALPHA Shift.
 *
 * The clinic's required hours are based on eligible working days:
 * (calendar days - Fridays - official holidays not already falling on Friday) * 7.33.
 * Official holidays must be supplied by a trusted calendar/source; none are guessed here.
 */
data class MonthlyWorkSummary(
    val year: Int,
    val month: Int,
    val workplaceId: String,
    /** Physical attendance only; leave credits are reported separately. */
    val workedMinutes: Int,
    val requiredMinutes: Double?,
    val balanceMinutes: Double?,
    /** Clinic annual/sick leave is credited at 7 hours per recorded day. */
    val leaveCreditMinutes: Int = 0
) {
    val creditedMinutes: Int get() = workedMinutes + leaveCreditMinutes
    val workedHours: Double get() = workedMinutes / 60.0
    val requiredHours: Double? get() = requiredMinutes?.div(60.0)
    val balanceHours: Double? get() = balanceMinutes?.div(60.0)
}

object MonthlyWorkCalculator {
    private const val CLINIC_DAILY_REQUIRED_HOURS = 7.33
    const val CLINIC_HOURLY_RATE_TOMAN = 136_000
    const val CLINIC_ANNUAL_LEAVE_HOURS = 210
    const val CLINIC_LEAVE_HOURS_PER_DAY = 7
    const val ANNUAL_LEAVE_DAYS_115 = 30
    const val MAX_CARRYOVER_LEAVE_DAYS_115 = 15

    // Only the confirmed 1405 Group 3 values are included. Unknown months stay unknown.
    private val emergency115RequiredHours1405 = mapOf(
        1 to 120,
        2 to 172,
        3 to 150,
        4 to 157
    )

    /**
     * Calculates required clinic hours. A holiday that is also Friday is counted once.
     * holidayDates must contain Solar Hijri dates formatted yyyy/MM/dd.
     */
    fun clinicRequiredMinutes(
        year: Int,
        month: Int,
        officialHolidayDates: Set<String> = emptySet()
    ): Double {
        require(month in 1..12) { "Jalali month must be between 1 and 12." }
        val calendar = Calendar.getInstance(
            TimeZone.getTimeZone("UTC"),
            ULocale("fa_IR@calendar=persian")
        )
        calendar.isLenient = false
        var eligibleDays = 0

        for (day in 1..calendar.getActualMaximumForMonth(year, month)) {
            calendar.clear()
            calendar.set(Calendar.YEAR, year)
            calendar.set(Calendar.MONTH, month - 1)
            calendar.set(Calendar.DAY_OF_MONTH, day)
            calendar.set(Calendar.HOUR_OF_DAY, 12)

            val dateKey = String.format(Locale.ROOT, "%04d/%02d/%02d", year, month, day)
            val isFriday = calendar.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY
            val isOfficialHoliday = dateKey in officialHolidayDates
            if (!isFriday && !isOfficialHoliday) eligibleDays++
        }

        return eligibleDays * CLINIC_DAILY_REQUIRED_HOURS * 60.0
    }

    fun workedMinutes(
        entries: Iterable<ShiftEntry>,
        workplaceId: String,
        year: Int,
        month: Int
    ): Int {
        require(month in 1..12) { "Jalali month must be between 1 and 12." }
        return entries.asSequence()
            .filter { it.workplaceId == workplaceId }
            .filter {
                val parts = it.jalaliDate.split("/")
                parts.size == 3 && parts[0].toIntOrNull() == year &&
                    parts[1].toIntOrNull() == month
            }
            .sumOf { ShiftCalculator.duration(it).netMinutes }
    }

    fun clinicSummary(
        entries: Iterable<ShiftEntry>,
        workplaceId: String,
        year: Int,
        month: Int,
        officialHolidayDates: Set<String> = emptySet()
    ): MonthlyWorkSummary {
        val monthEntries = entries.filter { entry ->
            entry.workplaceId == workplaceId &&
                entry.jalaliDate.startsWith("%04d/%02d/".format(Locale.ROOT, year, month))
        }.toList()
        val worked = monthEntries.sumOf { ShiftCalculator.duration(it).netMinutes }
        val leaveCredit = clinicLeaveCreditMinutes(monthEntries, workplaceId, year, month)
        val required = clinicRequiredMinutes(year, month, officialHolidayDates)
        return MonthlyWorkSummary(
            year = year,
            month = month,
            workplaceId = workplaceId,
            workedMinutes = worked,
            requiredMinutes = required,
            balanceMinutes = worked + leaveCredit - required,
            leaveCreditMinutes = leaveCredit
        )
    }


    /**
     * Pure leave-credit calculation, separated from Android ICU calendar APIs so it can
     * be verified by ordinary JVM unit tests.
     */
    fun clinicLeaveCreditMinutes(
        entries: Iterable<ShiftEntry>,
        workplaceId: String,
        year: Int,
        month: Int
    ): Int {
        val monthPrefix = "%04d/%02d/".format(Locale.ROOT, year, month)
        return entries.count { entry ->
            entry.workplaceId == workplaceId &&
                entry.jalaliDate.startsWith(monthPrefix) &&
                (entry.code == com.ardyn.alphashift.domain.ShiftCode.H ||
                    entry.code == com.ardyn.alphashift.domain.ShiftCode.S)
        } * CLINIC_LEAVE_HOURS_PER_DAY * 60
    }

    /** Returns null for months for which the user's confirmed Group 3 target is not available. */
    fun emergency115RequiredHours1405(month: Int): Int? =
        emergency115RequiredHours1405[month]

    /** Overtime hourly rate in rials, using the confirmed 115 formula. */
    fun emergency115OvertimeHourlyRateRials(
        jobAllowanceRials: Long,
        incumbentAllowanceRials: Long
    ): Double {
        require(jobAllowanceRials >= 0 && incumbentAllowanceRials >= 0)
        return (jobAllowanceRials + incumbentAllowanceRials) / 144.0 * 2.0
    }

    private fun Calendar.getActualMaximumForMonth(year: Int, month: Int): Int {
        clear()
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, month - 1)
        set(Calendar.DAY_OF_MONTH, 1)
        return getActualMaximum(Calendar.DAY_OF_MONTH)
    }
}
