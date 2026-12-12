package com.regimen.app.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

class DailyAutoBackupPolicyTest {

    private val utc = ZoneId.of("UTC")

    @Test
    fun computeInitialDelayTargetsSameDayWhenTimeIsInFuture() {
        val now = ZonedDateTime.of(2026, 12, 12, 8, 30, 0, 0, utc)
        val delay = DailyAutoBackupPolicy.computeInitialDelayMillis(
            now = now,
            hour = 10,
            minute = 0,
            forceNextDay = false
        )
        assertEquals(TimeUnit.MINUTES.toMillis(90), delay)
    }

    @Test
    fun computeInitialDelayRollsOverWhenTimePassedOrEqual() {
        val afterTarget = ZonedDateTime.of(2026, 12, 12, 11, 0, 0, 0, utc)
        val delayAfter = DailyAutoBackupPolicy.computeInitialDelayMillis(
            now = afterTarget,
            hour = 10,
            minute = 0,
            forceNextDay = false
        )
        assertEquals(TimeUnit.HOURS.toMillis(23), delayAfter)

        val exactTarget = ZonedDateTime.of(2026, 12, 12, 10, 0, 0, 0, utc)
        val delayExact = DailyAutoBackupPolicy.computeInitialDelayMillis(
            now = exactTarget,
            hour = 10,
            minute = 0,
            forceNextDay = false
        )
        assertEquals(TimeUnit.HOURS.toMillis(24), delayExact)
    }

    @Test
    fun computeInitialDelayRollsOverWhenForceNextDayIsTrue() {
        val beforeTarget = ZonedDateTime.of(2026, 12, 12, 9, 0, 0, 0, utc)
        val delay = DailyAutoBackupPolicy.computeInitialDelayMillis(
            now = beforeTarget,
            hour = 10,
            minute = 0,
            forceNextDay = true
        )
        assertEquals(TimeUnit.HOURS.toMillis(25), delay)
    }

    @Test
    fun onSuccessRecordsTimestampClearsErrorAndSchedulesTomorrow() {
        val decision = DailyAutoBackupPolicy.onSuccess()
        assertEquals(BackupWorkerOutcome.SUCCESS, decision.outcome)
        assertTrue(decision.shouldScheduleTomorrow)
        assertTrue(decision.clearError)
        assertTrue(decision.recordSuccessTimestamp)
        assertNull(decision.errorToRecord)
    }

    @Test
    fun transientFailureRetriesUntilAttemptsExhaustedThenSchedulesTomorrow() {
        val ioError = IOException("Network timeout")

        for (attempt in 0 until DailyAutoBackupPolicy.MAX_RETRY_ATTEMPTS) {
            val retryDecision = DailyAutoBackupPolicy.onFailure(ioError, attempt)
            assertEquals(BackupWorkerOutcome.RETRY, retryDecision.outcome)
            assertFalse(retryDecision.shouldScheduleTomorrow)
            assertNull(retryDecision.errorToRecord)
        }

        val exhaustedDecision = DailyAutoBackupPolicy.onFailure(
            ioError,
            DailyAutoBackupPolicy.MAX_RETRY_ATTEMPTS
        )
        assertEquals(BackupWorkerOutcome.FAILURE, exhaustedDecision.outcome)
        assertTrue(exhaustedDecision.shouldScheduleTomorrow)
        assertEquals("Auto-backup failed: Network timeout", exhaustedDecision.errorToRecord)
        assertFalse(exhaustedDecision.recordSuccessTimestamp)
    }

    @Test
    fun securityExceptionStopsRetryingDoesNotRescheduleAndRecordsAccessExpiredMessage() {
        val directDecision = DailyAutoBackupPolicy.onFailure(
            SecurityException("Permission denial"),
            runAttemptCount = 0
        )
        assertEquals(BackupWorkerOutcome.FAILURE, directDecision.outcome)
        assertFalse(directDecision.shouldScheduleTomorrow)
        assertEquals(DailyAutoBackupPolicy.ACCESS_EXPIRED_ERROR, directDecision.errorToRecord)

        val wrappedDecision = DailyAutoBackupPolicy.onFailure(
            IllegalStateException("Wrapper", SecurityException("Revoked")),
            runAttemptCount = 0
        )
        assertEquals(BackupWorkerOutcome.FAILURE, wrappedDecision.outcome)
        assertFalse(wrappedDecision.shouldScheduleTomorrow)
        assertEquals(DailyAutoBackupPolicy.ACCESS_EXPIRED_ERROR, wrappedDecision.errorToRecord)
    }
}
