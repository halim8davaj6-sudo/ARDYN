package com.ardyn.alphashift.colleagues

import com.ardyn.alphashift.domain.ShiftCode
import com.ardyn.alphashift.domain.ShiftEntry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ColleagueShiftMatchingTest {
    private fun ownShift(
        date: String = "1405/09/14",
        workplaceId: String = "115",
        start: String = "19:30",
        end: String = "07:30"
    ) = ShiftEntry(
        id = "own",
        workplaceId = workplaceId,
        jalaliDate = date,
        code = ShiftCode.N,
        start = start,
        end = end
    )

    @Test
    fun overnightColleagueShiftOverlaps() {
        val colleague = ColleagueShift(
            id = "c1",
            colleagueName = "همکار",
            workplaceId = "115",
            jalaliDate = "1405/09/14",
            start = "20:00",
            end = "08:00"
        )
        assertTrue(colleague.overlaps(ownShift()))
    }

    @Test
    fun daytimeShiftDoesNotOverlapNightShift() {
        val colleague = ColleagueShift(
            id = "c2",
            colleagueName = "همکار",
            workplaceId = "115",
            jalaliDate = "1405/09/14",
            start = "08:00",
            end = "16:00"
        )
        assertFalse(colleague.overlaps(ownShift()))
    }

    @Test
    fun differentWorkplaceOrDateDoesNotMatch() {
        val colleague = ColleagueShift(
            id = "c3",
            colleagueName = "همکار",
            workplaceId = "clinic",
            jalaliDate = "1405/09/14",
            start = "20:00",
            end = "08:00"
        )
        assertFalse(colleague.overlaps(ownShift()))
    }
}
