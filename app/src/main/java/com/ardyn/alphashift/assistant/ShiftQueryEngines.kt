package com.ardyn.alphashift.assistant

import android.content.Context
import com.ardyn.alphashift.calendar.JalaliDate
import com.ardyn.alphashift.colleagues.ColleagueShiftRepository
import com.ardyn.alphashift.domain.ShiftCode
import com.ardyn.alphashift.domain.WorkplaceRepository
import com.ardyn.alphashift.shift.ShiftRepository

class TodayShiftQueryEngine : AlphaFeatureEngine {
    override fun handle(command: String, context: Context): AlphaEngineResult? {
        val asksAboutToday = command.contains("امروز") || command.contains("امروزم")
        val asksAboutShift = command.contains("شیفت") || command.contains("کار") || command.contains("حضور")
        if (!asksAboutToday || !asksAboutShift) return null

        val today = JalaliDate.today().formatted()
        val workplaces = WorkplaceRepository(context).getAll().filter { it.isEnabled }
        val shifts = ShiftRepository(context).getForDate(today)
            .filter { entry -> workplaces.any { it.id == entry.workplaceId } }
            .sortedBy { it.start }

        if (shifts.isEmpty()) {
            return AlphaEngineResult(
                "برای امروز ($today) شیفتی در محل‌های کار فعال پیدا نکردم. تاریخ و فعال‌بودن محل کار را در تقویم بررسی کن."
            )
        }

        val details = shifts.joinToString("؛ ") { entry ->
            val workplace = workplaces.firstOrNull { it.id == entry.workplaceId }?.name ?: "محل کار"
            val label = when (entry.code) {
                ShiftCode.OFF -> "آف"
                ShiftCode.H -> "مرخصی استحقاقی"
                ShiftCode.S -> "مرخصی استعلاجی"
                else -> "شیفت \${entry.code.name}"
            }
            "\${workplace}: \${label}، ساعت \${entry.start} تا \${entry.end}"
        }
        return AlphaEngineResult("برنامهٔ امروز ($today): $details.")
    }
}

class ColleagueShiftQueryEngine : AlphaFeatureEngine {
    override fun handle(command: String, context: Context): AlphaEngineResult? {
        val asksAboutColleague = command.contains("همکار")
        val asksAboutShift = command.contains("شیفت") || command.contains("همراه") || command.contains("با کی")
        if (!asksAboutColleague || !asksAboutShift) return null

        val today = JalaliDate.today().formatted()
        val workplaces = WorkplaceRepository(context).getAll().filter { it.isEnabled }
        val activeIds = workplaces.map { it.id }.toSet()
        val ownShifts = ShiftRepository(context).getForDate(today)
            .filter { it.workplaceId in activeIds && it.durationMinutes() > 0 }

        if (ownShifts.isEmpty()) {
            return AlphaEngineResult("برای امروز شیفت فعالی پیدا نکردم تا همکار مشترک آن را بررسی کنم.")
        }

        val colleagueEntries = ColleagueShiftRepository(context).getAll()
            .filter { it.jalaliDate == today && it.workplaceId in activeIds }
        if (colleagueEntries.isEmpty()) {
            return AlphaEngineResult(
                "برنامه همکاران برای امروز هنوز ثبت نشده است. ابتدا نام همکار و ساعت شیفت او را در بخش همکاران وارد کن."
            )
        }

        val matches = colleagueEntries.filter { colleague ->
            ownShifts.any { own -> colleague.overlaps(own) }
        }.distinctBy { colleague -> "\${colleague.colleagueName}|\${colleague.workplaceId}" }

        if (matches.isEmpty()) {
            return AlphaEngineResult("در اطلاعات ثبت‌شده، همکار دارای ساعت مشترک با شیفت امروزت پیدا نکردم.")
        }

        val details = matches.joinToString("؛ ") { colleague ->
            val workplace = workplaces.firstOrNull { it.id == colleague.workplaceId }?.name ?: "محل کار"
            "\${workplace}: \${colleague.colleagueName} (\${colleague.start} تا \${colleague.end})"
        }
        return AlphaEngineResult("همکاران دارای شیفت هم‌زمان امروزت: $details.")
    }
}
