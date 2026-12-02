package com.ardyn.alphashift.domain

enum class ShiftCode { D, E, DE, N, EN, A, B, M, H, S, ME, OFF }

data class ShiftEntry(
    val id: String,
    val workplaceId: String,
    /** Solar Hijri date in yyyy/MM/dd format. */
    val jalaliDate: String,
    val code: ShiftCode,
    /** Local 24-hour time, HH:mm. */
    val start: String,
    /** Local 24-hour time, HH:mm. */
    val end: String,
    val breakMinutes: Int = 0
) {
    init {
        require(breakMinutes >= 0) { "Break minutes cannot be negative." }
        require(jalaliDate.matches(Regex("""\d{4}/\d{2}/\d{2}"""))) {
            "Date must use yyyy/MM/dd."
        }
    }

    fun durationMinutes(): Int {
        if (code == ShiftCode.OFF || code == ShiftCode.H || code == ShiftCode.S) return 0
        fun parseTime(value: String): Int {
            require(value.matches(Regex("""(?:[01]\d|2[0-3]):[0-5]\d"""))) {
                "Time must use HH:mm."
            }
            val (hour, minute) = value.split(":").map(String::toInt)
            return hour * 60 + minute
        }
        val startMinutes = parseTime(start)
        var endMinutes = parseTime(end)
        if (endMinutes <= startMinutes) endMinutes += 24 * 60
        return (endMinutes - startMinutes - breakMinutes).coerceAtLeast(0)
    }
}
