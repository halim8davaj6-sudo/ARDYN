package com.ardyn.alphashift.calendar

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Official-holiday cache for Iran's Solar Hijri calendar.
 *
 * Data endpoint: Persian-Calendar.com public holidays API.
 * The API marks not-yet-confirmed lunar dates with estimate=true.
 * Estimated dates are retained for display but are NOT counted as confirmed
 * holidays in clinic required-hours calculations.
 *
 * Call refreshYear() from an IO/background thread. Cached data remains
 * available offline after the first successful download.
 */
data class CalendarHoliday(
    val jalaliDate: String,
    val title: String,
    val estimated: Boolean
)

data class HolidayCalendarResult(
    val year: Int,
    val holidays: List<CalendarHoliday>,
    val fromCache: Boolean,
    val source: String = SOURCE_URL
) {
    val confirmedDates: Set<String>
        get() = holidays.filterNot { it.estimated }.map { it.jalaliDate }.toSet()

    val estimatedDates: Set<String>
        get() = holidays.filter { it.estimated }.map { it.jalaliDate }.toSet()

    companion object {
        const val SOURCE_URL = "https://www.persian-calendar.com/api/holidays"
    }
}

class HolidayCalendarRepository(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "alpha_shift_holiday_calendar",
        Context.MODE_PRIVATE
    )

    /**
     * Downloads a year once and caches the complete JSON response.
     * If offline or the service is unavailable, returns the last cached year.
     */
    fun refreshYear(year: Int): HolidayCalendarResult {
        require(year in 1347..1500) { "Unsupported Solar Hijri year." }
        val cacheKey = "holidays_$year"
        val connection = (URL("${HolidayCalendarResult.SOURCE_URL}?year=$year")
            .openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 12_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "ALPHA-Shift/0.4")
        }

        try {
            connection.connect()
            if (connection.responseCode !in 200..299) {
                return cachedOrThrow(year, cacheKey, "Calendar service returned HTTP ${connection.responseCode}.")
            }
            val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val parsed = parse(year, body, fromCache = false)
            check(prefs.edit().putString(cacheKey, body).commit()) {
                "Could not cache official-holiday calendar."
            }
            return parsed
        } catch (error: Exception) {
            return cachedOrThrow(year, cacheKey, error.message ?: "Calendar download failed.")
        } finally {
            connection.disconnect()
        }
    }

    fun cachedYear(year: Int): HolidayCalendarResult? {
        val raw = prefs.getString("holidays_$year", null) ?: return null
        return runCatching { parse(year, raw, fromCache = true) }.getOrNull()
    }

    private fun cachedOrThrow(year: Int, key: String, message: String): HolidayCalendarResult {
        val raw = prefs.getString(key, null)
            ?: throw IllegalStateException("$message No offline calendar cache exists.", null)
        return parse(year, raw, fromCache = true)
    }

    private fun parse(year: Int, raw: String, fromCache: Boolean): HolidayCalendarResult {
        val root = JSONObject(raw)
        require(root.optInt("year") == year) { "Calendar response year does not match request." }
        val data = root.getJSONArray("data")
        val holidays = buildList {
            for (index in 0 until data.length()) {
                val day = data.getJSONObject(index)
                val events = day.getJSONArray("events")
                val titles = mutableListOf<String>()
                var hasHoliday = false
                for (eventIndex in 0 until events.length()) {
                    val event = events.getJSONObject(eventIndex)
                    if (event.optBoolean("is_holiday", false)) {
                        hasHoliday = true
                        titles += event.optString("title_fa", "تعطیل رسمی")
                    }
                }
                if (hasHoliday) {
                    val date = "%04d/%02d/%02d".format(
                        day.getInt("year_sh"),
                        day.getInt("month_sh"),
                        day.getInt("day_sh")
                    )
                    add(
                        CalendarHoliday(
                            jalaliDate = date,
                            title = titles.joinToString("، "),
                            estimated = day.optBoolean("estimate", false)
                        )
                    )
                }
            }
        }
        return HolidayCalendarResult(year, holidays, fromCache)
    }
}
