package com.ardyn.alphashift.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ShiftEntryDurationTest {
    private fun entry(code: ShiftCode, start: String, end: String, breakMinutes: Int = 0) =
        ShiftEntry(
            id = "test",
            workplaceId = "test-workplace",
            jalaliDate = "1405/09/12",
            code = code,
            start = start,
            end = end,
            breakMinutes = breakMinutes
        )

    @Test
    fun clinicNightShiftIsOneContinuousThirteenHourShift() {
        assertEquals(780, entry(ShiftCode.N, "19:00", "08:00").durationMinutes())
    }

    @Test
    fun emergency115NightShiftIsOneContinuousTwelveHourShift() {
        assertEquals(720, entry(ShiftCode.N, "19:30", "07:30").durationMinutes())
    }

    @Test
    fun equalStartAndEndRepresentsTwentyFourHoursForAWorkShift() {
        assertEquals(1440, entry(ShiftCode.A, "07:30", "07:30").durationMinutes())
    }

    @Test
    fun nonWorkingLeaveCodesHaveZeroDuration() {
        assertEquals(0, entry(ShiftCode.H, "00:00", "00:00").durationMinutes())
        assertEquals(0, entry(ShiftCode.S, "00:00", "00:00").durationMinutes())
        assertEquals(0, entry(ShiftCode.OFF, "00:00", "00:00").durationMinutes())
    }

    @Test
    fun clinicMorningEveningShiftSubtractsItsThirtyMinuteBreak() {
        assertEquals(735, entry(ShiftCode.ME, "07:15", "20:00", 30).durationMinutes())
    }
}
