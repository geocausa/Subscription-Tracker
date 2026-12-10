package com.outflow.util

import org.junit.Assert.*
import org.junit.Test

class CrashPrivacyTest {
    @Test fun crashTraceOmitsSensitiveMessagesAndSuppressedText() {
        val error = IllegalStateException("SECRET_SUBSCRIPTION_NOTE", IllegalArgumentException("SECRET_URI"))
        error.addSuppressed(RuntimeException("SECRET_PAYMENT"))
        val trace = CrashHandler.sanitizedTrace(error)
        assertTrue(trace.contains("IllegalStateException"))
        assertTrue(trace.contains("IllegalArgumentException"))
        assertFalse(trace.contains("SECRET_"))
    }

    @Test fun longTraceIsBounded() {
        val error = IllegalStateException("private")
        error.stackTrace = Array(1024) { StackTraceElement("C".repeat(240), "m".repeat(160), "private-file", it) }
        val trace = CrashHandler.sanitizedTrace(error)
        assertTrue(trace.length <= 16384)
        assertFalse(trace.contains("private"))
    }
}
