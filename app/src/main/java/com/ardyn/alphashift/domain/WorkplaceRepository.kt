package com.ardyn.alphashift.domain

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import com.ardyn.alphashift.shift.ShiftRepository

/**
 * Offline-first user-configurable workplaces.
 * The two original workplaces are seeded for existing users; the user may
 * disable either one, rename it, or add any number of custom workplaces.
 */
class WorkplaceRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = com.ardyn.alphashift.SecurePreferences.get(appContext,"alpha_shift_workplaces")

    @Synchronized
    fun getAll(): List<Workplace> {
        val raw = prefs.getString(KEY_WORKPLACES, null)
        if (raw == null) {
            saveAll(DefaultWorkplaces.all)
            return DefaultWorkplaces.all
        }
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    add(
                        Workplace(
                            id = item.getString("id"),
                            name = item.getString("name"),
                            category = WorkplaceCategory.valueOf(item.getString("category")),
                            defaultTravelMinutes = item.optInt("defaultTravelMinutes", 15),
                            isEnabled = item.optBoolean("isEnabled", true)
                        )
                    )
                }
            }
        }.getOrElse {
            // Preserve a usable configuration if a damaged preference is encountered.
            DefaultWorkplaces.all
        }
    }

    @Synchronized
    fun save(workplace: Workplace) {
        require(workplace.name.isNotBlank()) { "نام محل کار نمی‌تواند خالی باشد." }
        require(workplace.defaultTravelMinutes in 0..360) { "زمان رفت‌وآمد باید بین صفر تا ۳۶۰ دقیقه باشد." }
        val current = getAll().toMutableList()
        val index = current.indexOfFirst { it.id == workplace.id }
        if (index >= 0) current[index] = workplace else current.add(workplace)
        saveAll(current)
    }

    @Synchronized
    fun deleteCustom(id: String) {
        val target = getAll().firstOrNull { it.id == id } ?: return
        require(target.category == WorkplaceCategory.CUSTOM) {
            "محل‌های کاری پیش‌فرض حذف نمی‌شوند؛ می‌توانی آن‌ها را غیرفعال کنی."
        }
        require(ShiftRepository(appContext).getForWorkplace(id).isEmpty()) {
            "این محل کار سوابق شیفت دارد؛ برای حفظ سوابق، ابتدا آن‌ها را آرشیو یا منتقل کن."
        }
        saveAll(getAll().filterNot { it.id == id })
    }

    @Synchronized
    fun setEnabled(id: String, enabled: Boolean) {
        val current = getAll()
        val target = current.firstOrNull { it.id == id } ?: return
        save(target.copy(isEnabled = enabled))
    }

    private fun saveAll(items: List<Workplace>) {
        val ids = items.map { it.id }
        require(ids.distinct().size == ids.size) { "شناسه محل‌های کار باید یکتا باشد." }
        val array = JSONArray()
        items.forEach { wp ->
            array.put(
                JSONObject()
                    .put("id", wp.id)
                    .put("name", wp.name)
                    .put("category", wp.category.name)
                    .put("defaultTravelMinutes", wp.defaultTravelMinutes)
                    .put("isEnabled", wp.isEnabled)
            )
        }
        check(prefs.edit().putString(KEY_WORKPLACES, array.toString()).commit()) {
            "ذخیره تنظیمات محل‌های کار انجام نشد."
        }
    }

    private companion object {
        const val KEY_WORKPLACES = "workplace_list_v1"
    }
}
