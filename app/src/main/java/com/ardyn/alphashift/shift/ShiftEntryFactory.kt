package com.ardyn.alphashift.shift

import com.ardyn.alphashift.domain.ShiftCode
import com.ardyn.alphashift.domain.ShiftEntry
import com.ardyn.alphashift.domain.Workplace

/**
 * Creates a dated shift from the verified template belonging to a workplace.
 * Keeps workplace-specific times and break rules in one source of truth.
 */
object ShiftEntryFactory {
    fun fromTemplate(
        id: String,
        workplace: Workplace,
        jalaliDate: String,
        code: ShiftCode
    ): ShiftEntry {
        val template = requireNotNull(ShiftTemplates.find(workplace.category, code)) {
            "This shift code is not available for the selected workplace."
        }
        return ShiftEntry(
            id = id,
            workplaceId = workplace.id,
            jalaliDate = jalaliDate,
            code = template.code,
            start = template.start,
            end = template.end,
            breakMinutes = template.breakMinutes
        )
    }
}
