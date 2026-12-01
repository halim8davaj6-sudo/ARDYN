package com.ardyn.alphashift.domain

enum class ShiftCode { D, E, DE, N, EN, A, B, M, H, S, ME, OFF }

data class ShiftEntry(
    val id: String,
    val workplaceId: String,
    val jalaliDate: String,
    val code: ShiftCode,
    val start: String,
    val end: String,
    val breakMinutes: Int = 0
)

/** Duration in minutes; handles shifts ending after midnight. */
fun ShiftEntry.durationMinutes(): Int {
    fun toMinutes(value: String): Int {
        val parts = value.split(":")
        require(parts.size == 2) { "Time must use HH:mm" }
        return parts[0].toInt() * 60 + parts[1].toInt()
    }
    val startMinutes = toMinutes(start)
    var endMinutes = toMinutes(end)
    if (endMinutes < startMinutes || (endMinutes == startMinutes && code in setOf(ShiftCode.A, ShiftCode.B))) endMinutes += 24 * 60
    return (endMinutes - startMinutes - breakMinutes).coerceAtLeast(0)
}