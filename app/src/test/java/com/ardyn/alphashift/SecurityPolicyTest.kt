package com.ardyn.alphashift

import org.junit.Assert.assertEquals
import org.junit.Test

class SecurityPolicyTest {
    @Test fun firstFourFailuresDoNotLock() {
        for (attempt in 1..4) assertEquals(0L, SecurityPolicy.lockoutDurationMillis(attempt))
    }
    @Test fun fifthFailureLocksForThirtySeconds() {
        assertEquals(30_000L, SecurityPolicy.lockoutDurationMillis(5))
        assertEquals(30_000L, SecurityPolicy.lockoutDurationMillis(9))
    }
    @Test fun tenthFailureLocksForFiveMinutes() {
        assertEquals(300_000L, SecurityPolicy.lockoutDurationMillis(10))
        assertEquals(300_000L, SecurityPolicy.lockoutDurationMillis(20))
    }
}
