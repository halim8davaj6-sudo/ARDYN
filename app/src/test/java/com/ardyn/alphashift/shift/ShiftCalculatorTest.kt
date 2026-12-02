package com.ardyn.alphashift.shift

import com.ardyn.alphashift.domain.ShiftCode
import com.ardyn.alphashift.domain.ShiftEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class ShiftCalculatorTest {
    private fun entry(code: ShiftCode, start: String, end: String, breakMinutes: Int = 0) =
        ShiftEntry("test", "workplace", "1405/09/12", code, start, end, breakMinutes)

    @Test fun nightShiftCrossesMidnight() {
        assertEquals(780, ShiftCalculator.duration(entry(ShiftCode.N,"19:00","08:00")).netMinutes)
    }
    @Test fun twentyFourHourShiftIsOneDay() {
        assertEquals(1440, ShiftCalculator.duration(entry(ShiftCode.A,"07:30","07:30")).netMinutes)
    }
    @Test fun breakIsSubtractedFromGrossDuration() {
        assertEquals(735, ShiftCalculator.duration(entry(ShiftCode.ME,"07:15","20:00",30)).netMinutes)
    }
    @Test fun invalidTimeIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            ShiftCalculator.grossDuration("25:00","08:00")
        }
    }
}
