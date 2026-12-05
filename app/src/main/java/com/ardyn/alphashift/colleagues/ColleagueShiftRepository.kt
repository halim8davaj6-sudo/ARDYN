package com.ardyn.alphashift.colleagues

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import com.ardyn.alphashift.SecurePreferences

/** Offline-first local storage for colleague schedules. */
class ColleagueShiftRepository(context: Context) {
    private val preferences = SecurePreferences.get(
        context.applicationContext,
        PREFERENCES_NAME
    )

    @Synchronized
    fun getAll(): List<ColleagueShift> {
        val raw = preferences.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.getJSONObject(index)
                    add(
                        ColleagueShift(
                            id = item.getString("id"),
                            colleagueName = item.getString("colleagueName"),
                            workplaceId = item.getString("workplaceId"),
                            jalaliDate = item.getString("jalaliDate"),
                            start = item.getString("start"),
                            end = item.getString("end")
                        )
                    )
                }
            }
        }.getOrElse { emptyList() }
    }

    @Synchronized
    fun upsert(entry: ColleagueShift) {
        val updated = getAll().filterNot { it.id == entry.id } + entry
        saveAll(updated)
    }

    @Synchronized
    fun delete(id: String) {
        saveAll(getAll().filterNot { it.id == id })
    }

    private fun saveAll(entries: List<ColleagueShift>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("colleagueName", entry.colleagueName)
                    .put("workplaceId", entry.workplaceId)
                    .put("jalaliDate", entry.jalaliDate)
                    .put("start", entry.start)
                    .put("end", entry.end)
            )
        }
        check(preferences.edit().putString(KEY_ENTRIES, array.toString()).commit()) {
            "ذخیره برنامه همکاران انجام نشد."
        }
    }

    private companion object {
        const val PREFERENCES_NAME = "alpha_shift_colleague_schedules"
        const val KEY_ENTRIES = "colleague_shift_entries"
    }
}
