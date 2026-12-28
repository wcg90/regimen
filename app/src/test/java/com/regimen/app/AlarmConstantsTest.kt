package com.regimen.app.alarms

import com.regimen.app.data.model.TimeBlock
import org.junit.Assert.assertEquals
import org.junit.Test

class AlarmConstantsTest {

    @Test
    fun requestCodesAreUniqueAcrossSchedulesAndActions() {
        val codes = mutableSetOf<Int>()
        for (scheduleId in 1L..20L) {
            codes.add(AlarmConstants.primaryRequestCode(scheduleId))
            for (nag in 1..AlarmConstants.MAX_NAG_COUNT) {
                codes.add(AlarmConstants.nagRequestCode(scheduleId, nag))
            }
            codes.add(AlarmConstants.snoozeRequestCode(scheduleId))
            codes.add(AlarmConstants.takenActionRequestCode(scheduleId))
            codes.add(AlarmConstants.snoozeActionRequestCode(scheduleId))
            codes.add(AlarmConstants.skipActionRequestCode(scheduleId))
        }
        assertEquals(20 * (1 + AlarmConstants.MAX_NAG_COUNT + 4), codes.size)
    }

    @Test
    fun slotActionRequestCodesAreUniqueAcrossTakenSnoozeAndSkip() {
        val slotId = AlarmConstants.slotNotificationId(20_800L, TimeBlock.BEDTIME, 1320)
        val codes = setOf(
            AlarmConstants.slotTakenActionRequestCode(slotId),
            AlarmConstants.slotSnoozeActionRequestCode(slotId),
            AlarmConstants.slotSkipActionRequestCode(slotId)
        )
        assertEquals(3, codes.size)
    }

    @Test(expected = IllegalArgumentException::class)
    fun nagRequestCodeRejectsNagCountAboveMax() {
        AlarmConstants.nagRequestCode(1L, AlarmConstants.MAX_NAG_COUNT + 1)
    }

    @Test
    fun habitAndSystemIdsDoNotCollideWithMedicationIds() {
        val allCodes = mutableSetOf<Int>()
        for (scheduleId in 1L..20L) {
            allCodes.add(AlarmConstants.primaryRequestCode(scheduleId))
            allCodes.add(AlarmConstants.notificationId(scheduleId))
            allCodes.add(AlarmConstants.snoozeRequestCode(scheduleId))
            allCodes.add(AlarmConstants.takenActionRequestCode(scheduleId))
            allCodes.add(AlarmConstants.snoozeActionRequestCode(scheduleId))
            allCodes.add(AlarmConstants.skipActionRequestCode(scheduleId))
        }
        val slotId = AlarmConstants.slotNotificationId(20_800L, TimeBlock.MORNING, 480)
        allCodes.add(slotId)
        allCodes.add(AlarmConstants.slotTakenActionRequestCode(slotId))
        allCodes.add(AlarmConstants.slotSnoozeActionRequestCode(slotId))
        allCodes.add(AlarmConstants.slotSkipActionRequestCode(slotId))
        allCodes.add(AlarmConstants.slotSnoozeRequestCode(TimeBlock.MORNING, 480))
        allCodes.add(AlarmConstants.slotNagRequestCode(TimeBlock.MORNING, 480, 1))

        for (habitId in 1L..20L) {
            allCodes.add(AlarmConstants.habitPrimaryRequestCode(habitId))
            allCodes.add(AlarmConstants.habitSnoozeRequestCode(habitId))
            allCodes.add(AlarmConstants.habitNotificationId(habitId))
            allCodes.add(AlarmConstants.habitDoneActionRequestCode(habitId))
            allCodes.add(AlarmConstants.habitSnoozeActionRequestCode(habitId))
            allCodes.add(AlarmConstants.habitSkipActionRequestCode(habitId))
            allCodes.add(AlarmConstants.habitLogActionRequestCode(habitId))
        }
        val habitSlotId = AlarmConstants.habitSlotNotificationId(20_800L, TimeBlock.MORNING, 510)
        allCodes.add(habitSlotId)
        allCodes.add(AlarmConstants.habitSlotSnoozeRequestCode(TimeBlock.MORNING, 510))
        allCodes.add(AlarmConstants.habitSlotDoneActionRequestCode(habitSlotId))
        allCodes.add(AlarmConstants.habitSlotSnoozeActionRequestCode(habitSlotId))
        allCodes.add(AlarmConstants.habitSlotSkipActionRequestCode(habitSlotId))
        allCodes.add(AlarmConstants.habitSlotLogActionRequestCode(habitSlotId))

        allCodes.add(AlarmConstants.REFILL_ALERT_NOTIFICATION_ID)
        allCodes.add(AlarmConstants.MIDNIGHT_ROLLOVER_REQUEST_CODE)

        val expectedCount = (20 * 6) + 6 + (20 * 7) + 6 + 2
        assertEquals(expectedCount, allCodes.size)
    }

    @Test
    fun habitSlotIdsAndActionRequestCodesAreUniqueAcrossBlocksAndDays() {
        val codes = mutableSetOf<Int>()
        for (day in 20_800L..20_802L) {
            for (block in TimeBlock.entries) {
                val mins = block.defaultTimeMinutes
                val slotId = AlarmConstants.habitSlotNotificationId(day, block, mins)
                codes.add(slotId)
                codes.add(AlarmConstants.habitSlotDoneActionRequestCode(slotId))
                codes.add(AlarmConstants.habitSlotSnoozeActionRequestCode(slotId))
                codes.add(AlarmConstants.habitSlotSkipActionRequestCode(slotId))
                codes.add(AlarmConstants.habitSlotLogActionRequestCode(slotId))
            }
        }
        assertEquals(3 * TimeBlock.entries.size * 5, codes.size)

        val snoozeCodes = TimeBlock.entries.map { block ->
            AlarmConstants.habitSlotSnoozeRequestCode(block, block.defaultTimeMinutes)
        }.toSet()
        assertEquals(TimeBlock.entries.size, snoozeCodes.size)
    }
}
