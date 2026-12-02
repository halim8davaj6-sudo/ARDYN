package com.ardyn.alphashift

/** Pure security policy so retry/lockout thresholds can be unit-tested. */
internal object SecurityPolicy {
    fun lockoutDurationMillis(failedAttempts: Int): Long = when {
        failedAttempts >= 10 -> 5 * 60 * 1000L
        failedAttempts >= 5 -> 30 * 1000L
        else -> 0L
    }
}
