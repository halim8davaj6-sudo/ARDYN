package com.ardyn.alphashift.domain

data class ShiftTemplate(
    val code: ShiftCode,
    val start: String,
    val end: String,
    val breakMinutes: Int = 0
)

object ShiftTemplates {
    fun forWorkplace(type: WorkplaceType): List<ShiftTemplate> = when (type) {
        WorkplaceType.EMERGENCY_115 -> listOf(
            ShiftTemplate(ShiftCode.D, "07:30", "13:30"),
            ShiftTemplate(ShiftCode.E, "13:30", "19:30"),
            ShiftTemplate(ShiftCode.DE, "07:30", "19:30"),
            ShiftTemplate(ShiftCode.N, "19:30", "07:30"),
            ShiftTemplate(ShiftCode.EN, "13:30", "07:30"),
            ShiftTemplate(ShiftCode.A, "07:30", "07:30"),
            ShiftTemplate(ShiftCode.B, "07:30", "07:30")
        )
        WorkplaceType.CLINIC -> listOf(
            ShiftTemplate(ShiftCode.M, "07:15", "14:30"),
            ShiftTemplate(ShiftCode.E, "13:30", "20:00"),
            ShiftTemplate(ShiftCode.N, "19:00", "08:00"),
            ShiftTemplate(ShiftCode.EN, "13:30", "08:00"),
            ShiftTemplate(ShiftCode.ME, "07:15", "20:00", 30),
            ShiftTemplate(ShiftCode.H, "07:15", "14:15"),
            ShiftTemplate(ShiftCode.S, "07:15", "14:15"),
            ShiftTemplate(ShiftCode.OFF, "00:00", "00:00")
        )
    }
}