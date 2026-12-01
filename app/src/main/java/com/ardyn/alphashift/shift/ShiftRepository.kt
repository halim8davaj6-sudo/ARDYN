package com.ardyn.alphashift.shift

import android.content.Context
import com.ardyn.alphashift.backup.BackupScheduler
import com.ardyn.alphashift.domain.ShiftCode
import com.ardyn.alphashift.domain.ShiftEntry
import org.json.JSONArray
import org.json.JSONObject

/**
 * Small offline-first local store for shift entries.
 * Uses Android SharedPreferences so essential shift data remains available offline.
 */
class ShiftRepository(context: Context) {
    private val preferencesContext = context.applicationContext
    private val preferences = preferencesContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE
    )

    fun getAll(): List<ShiftEntry> {
        val raw = preferences.getString(KEY_ENTRIES, null) ?: return emptyList()
        val array = JSONArray(raw)
        return buildList {
            for (index in 0 until array.length()) {
                val item = array.getJSONObject(index)
                add(
                    ShiftEntry(
                        id = item.getString("id"),
                        workplaceId = item.getString("workplaceId"),
                        jalaliDate = item.getString("jalaliDate"),
                        code = ShiftCode.valueOf(item.getString("code")),
                        start = item.getString("start"),
                        end = item.getString("end"),
                        breakMinutes = item.optInt("breakMinutes", 0)
                    )
                )
            }
        }
    }

    fun getForDate(jalaliDate: String): List<ShiftEntry> =
        getAll().filter { it.jalaliDate == jalaliDate }

    fun getForWorkplace(workplaceId: String): List<ShiftEntry> =
        getAll().filter { it.workplaceId == workplaceId }

    fun upsert(entry: ShiftEntry) {
        val updated = getAll().filterNot { it.id == entry.id } + entry
        saveAll(updated)
    }

    fun delete(id: String) {
        saveAll(getAll().filterNot { it.id == id })
    }

    fun saveAll(entries: List<ShiftEntry>) {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("workplaceId", entry.workplaceId)
                    .put("jalaliDate", entry.jalaliDate)
                    .put("code", entry.code.name)
                    .put("start", entry.start)
                    .put("end", entry.end)
                    .put("breakMinutes", entry.breakMinutes)
            )
        }
        check(preferences.edit().putString(KEY_ENTRIES, array.toString()).commit()) {
            "Could not save shift entries locally."
        }
        BackupScheduler.requestNow(preferencesContext)
    }

    private companion object {
        const val PREFERENCES_NAME = "alpha_shift_local_data"
        const val KEY_ENTRIES = "shift_entries"
    }
}
