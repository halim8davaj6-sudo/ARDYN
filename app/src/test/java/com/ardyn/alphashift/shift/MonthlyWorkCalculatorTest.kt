package com.ardyn.alphashift.shift

import com.ardyn.alphashift.domain.ShiftCode
import com.ardyn.alphashift.domain.ShiftEntry
import org.junit.Assert.assertEquals
import org.junit.Test

class MonthlyWorkCalculatorTest {
    @Test fun clinicAnnualAndSickLeaveAreCreditedAtSevenHoursPerDay() {
        val entries = listOf(
            ShiftEntry("h1", "social-security-clinic", "1405/09/03", ShiftCode.H, "00:00", "00:00"),
            ShiftEntry("s1", "social-security-clinic", "1405/09/04", ShiftCode.S, "00:00", "00:00"),
            ShiftEntry("other", "emergency-115", "1405/09/05", ShiftCode.H, "00:00", "00:00"),
            ShiftEntry("other-month", "social-security-clinic", "1405/08/05", ShiftCode.H, "00:00", "00:00")
        )

        val credit = MonthlyWorkCalculator.clinicLeaveCreditMinutes(
            entries = entries,
            workplaceId = "social-security-clinic",
            year = 1405,
            month = 9
        )

        assertEquals(14 * 60, credit)
    }
}
