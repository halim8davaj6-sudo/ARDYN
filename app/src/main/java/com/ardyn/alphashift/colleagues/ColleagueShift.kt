package com.ardyn.alphashift.colleagues

import com.ardyn.alphashift.domain.ShiftEntry

data class ColleagueShift(
    val id: String,
    val colleagueName: String,
    val workplaceId: String,
    val jalaliDate: String,
    val start: String,
    val end: String
) {
    init {
        require(colleagueName.isNotBlank()) { "نام همکار الزامی است." }
        require(jalaliDate.matches(Regex("""\d{4}/\d{2}/\d{2}"""))) {
            "تاریخ باید به شکل yyyy/MM/dd باشد."
        }
        require(isValidTime(start) && isValidTime(end)) { "ساعت باید به شکل HH:mm باشد." }
    }

    fun overlaps(entry: ShiftEntry): Boolean {
        if (workplaceId != entry.workplaceId || jalaliDate != entry.jalaliDate) return false
        if (entry.durationMinutes() <= 0) return false
        val userInterval = interval(entry.start, entry.end)
        val colleagueInterval = interval(start, end)
        return userInterval.first < colleagueInterval.second &&
            colleagueInterval.first < userInterval.second
    }

    private fun interval(start: String, end: String): Pair<Int, Int> {
        val startMinute = toMinutes(start)
        var endMinute = toMinutes(end)
        if (endMinute <= startMinute) endMinute += 24 * 60
        return startMinute to endMinute
    }

    private fun toMinutes(value: String): Int {
        val parts = value.split(":").map(String::toInt)
        return parts[0] * 60 + parts[1]
    }

    private fun isValidTime(value: String): Boolean =
        value.matches(Regex("""(?:[01]\d|2[0-3]):[0-5]\d"""))
}
