package com.ardyn.alphashift.shift

import com.ardyn.alphashift.domain.ShiftCode
import com.ardyn.alphashift.domain.WorkplaceCategory

data class ShiftTemplate(
    val code: ShiftCode,
    val start: String,
    val end: String,
    val breakMinutes: Int = 0,
    val countsAsWork: Boolean = true
)

/** Verified default shift times supplied for the two workplaces. */
object ShiftTemplates {
    private val emergency115 = listOf(
        ShiftTemplate(ShiftCode.D, "07:30", "13:30"),
        ShiftTemplate(ShiftCode.E, "13:30", "19:30"),
        ShiftTemplate(ShiftCode.DE, "07:30", "19:30"),
        ShiftTemplate(ShiftCode.N, "19:30", "07:30"),
        ShiftTemplate(ShiftCode.EN, "13:30", "07:30"),
        ShiftTemplate(ShiftCode.A, "07:30", "07:30"),
        ShiftTemplate(ShiftCode.B, "07:30", "07:30")
    )

    private val clinic = listOf(
        ShiftTemplate(ShiftCode.M, "07:15", "14:30"),
        ShiftTemplate(ShiftCode.E, "13:30", "20:00"),
        ShiftTemplate(ShiftCode.N, "19:00", "08:00"),
        ShiftTemplate(ShiftCode.EN, "13:30", "08:00"),
        ShiftTemplate(ShiftCode.ME, "07:15", "20:00", breakMinutes = 30),
        ShiftTemplate(ShiftCode.H, "00:00", "00:00", countsAsWork = false),
        ShiftTemplate(ShiftCode.S, "00:00", "00:00", countsAsWork = false)
    )

    fun forWorkplace(category: WorkplaceCategory): List<ShiftTemplate> = when (category) {
        WorkplaceCategory.EMERGENCY_115 -> emergency115
        WorkplaceCategory.SOCIAL_SECURITY_CLINIC -> clinic
        WorkplaceCategory.CUSTOM -> emptyList()
    }

    fun find(category: WorkplaceCategory, code: ShiftCode): ShiftTemplate? =
        forWorkplace(category).firstOrNull { it.code == code }
}
