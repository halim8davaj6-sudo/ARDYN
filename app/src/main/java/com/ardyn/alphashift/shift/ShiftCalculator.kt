package com.ardyn.alphashift.shift

import com.ardyn.alphashift.domain.ShiftEntry
import com.ardyn.alphashift.domain.ShiftCode

data class WorkDuration(val grossMinutes: Int, val breakMinutes: Int) {
    val netMinutes: Int get() = (grossMinutes - breakMinutes).coerceAtLeast(0)
    val hours: Double get() = netMinutes / 60.0
}

object ShiftCalculator {
    fun duration(entry: ShiftEntry): WorkDuration {
        if (entry.code == ShiftCode.OFF || entry.code == ShiftCode.H || entry.code == ShiftCode.S) {
            return WorkDuration(0, 0)
        }
        val gross = grossDuration(entry.start, entry.end)
        require(entry.breakMinutes <= gross) { "Break cannot exceed shift duration." }
        return WorkDuration(gross, entry.breakMinutes)
    }

    fun grossDuration(start: String, end: String): Int {
        val startMinute = parse(start)
        var endMinute = parse(end)
        if (endMinute <= startMinute) endMinute += 24 * 60
        return endMinute - startMinute
    }

    fun totalNetMinutes(entries: Iterable<ShiftEntry>, workplaceId: String? = null): Int =
        entries.asSequence()
            .filter { workplaceId == null || it.workplaceId == workplaceId }
            .sumOf { duration(it).netMinutes }

    private fun parse(value: String): Int {
        require(value.matches(Regex("""(?:[01]\d|2[0-3]):[0-5]\d"""))) {
            "Time must use HH:mm."
        }
        val (hour, minute) = value.split(":").map(String::toInt)
        return hour * 60 + minute
    }
}
