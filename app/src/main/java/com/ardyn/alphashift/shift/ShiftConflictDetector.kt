package com.ardyn.alphashift.shift

import android.icu.util.Calendar
import android.icu.util.TimeZone
import android.icu.util.ULocale
import com.ardyn.alphashift.domain.ShiftCode
import com.ardyn.alphashift.domain.ShiftEntry
import com.ardyn.alphashift.domain.Workplace

enum class ShiftConflictType {
    OVERLAP,
    INSUFFICIENT_TRAVEL_TIME
}

data class ShiftConflict(
    val earlierShift: ShiftEntry,
    val laterShift: ShiftEntry,
    val type: ShiftConflictType,
    /** Overlap duration, or the number of missing travel minutes. */
    val minutes: Int
)

/**
 * Detects overlapping shifts and insufficient transfer time between workplaces.
 * Dates are interpreted as Solar Hijri dates in the device's local time zone.
 */
object ShiftConflictDetector {
    private const val MINUTE_MILLIS = 60_000L
    private val nonWorkingCodes = setOf(ShiftCode.OFF, ShiftCode.H, ShiftCode.S)

    fun detect(
        entries: Iterable<ShiftEntry>,
        workplaces: Iterable<Workplace>
    ): List<ShiftConflict> {
        val workplaceById = workplaces.associateBy { it.id }
        val intervals = entries
            .filterNot { it.code in nonWorkingCodes }
            .map { entry ->
                val start = startMillis(entry)
                val duration = ShiftCalculator.grossDuration(entry.start, entry.end)
                Interval(entry, start, start + duration * MINUTE_MILLIS)
            }
            .sortedBy { it.startMillis }

        val conflicts = mutableListOf<ShiftConflict>()
        for (firstIndex in intervals.indices) {
            val first = intervals[firstIndex]
            for (secondIndex in firstIndex + 1 until intervals.size) {
                val second = intervals[secondIndex]
                if (second.startMillis >= first.endMillis &&
                    second.startMillis - first.endMillis > 24 * 60 * MINUTE_MILLIS
                ) break

                if (second.startMillis < first.endMillis) {
                    val overlapEnd = minOf(first.endMillis, second.endMillis)
                    val overlap = ((overlapEnd - second.startMillis) / MINUTE_MILLIS)
                        .toInt().coerceAtLeast(1)
                    conflicts += ShiftConflict(
                        first.entry, second.entry, ShiftConflictType.OVERLAP, overlap
                    )
                    continue
                }

                if (first.entry.workplaceId != second.entry.workplaceId) {
                    val requiredTravel = maxOf(
                        workplaceById[first.entry.workplaceId]?.defaultTravelMinutes ?: 0,
                        workplaceById[second.entry.workplaceId]?.defaultTravelMinutes ?: 0
                    )
                    val available = ((second.startMillis - first.endMillis) / MINUTE_MILLIS).toInt()
                    if (available < requiredTravel) {
                        conflicts += ShiftConflict(
                            first.entry,
                            second.entry,
                            ShiftConflictType.INSUFFICIENT_TRAVEL_TIME,
                            requiredTravel - available
                        )
                    }
                }
            }
        }
        return conflicts
    }

    private fun startMillis(entry: ShiftEntry): Long {
        val (year, month, day) = entry.jalaliDate.split("/").map(String::toInt)
        val (hour, minute) = entry.start.split(":").map(String::toInt)
        val calendar = Calendar.getInstance(
            TimeZone.getDefault(),
            ULocale("fa_IR@calendar=persian")
        )
        calendar.clear()
        calendar.isLenient = false
        calendar.set(Calendar.YEAR, year)
        calendar.set(Calendar.MONTH, month - 1)
        calendar.set(Calendar.DAY_OF_MONTH, day)
        calendar.set(Calendar.HOUR_OF_DAY, hour)
        calendar.set(Calendar.MINUTE, minute)
        calendar.set(Calendar.SECOND, 0)
        calendar.set(Calendar.MILLISECOND, 0)
        return calendar.timeInMillis
    }

    private data class Interval(
        val entry: ShiftEntry,
        val startMillis: Long,
        val endMillis: Long
    )
}
