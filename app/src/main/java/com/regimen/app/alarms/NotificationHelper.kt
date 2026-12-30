package com.regimen.app.alarms

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.regimen.app.MainActivity
import com.regimen.app.R
import com.regimen.app.data.entity.Habit
import com.regimen.app.data.entity.MedSchedule
import com.regimen.app.data.entity.Medication
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.ui.navigation.RegimenDestination

object NotificationHelper {

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        if (manager.getNotificationChannel(AlarmConstants.CHANNEL_ID_MED_REMINDERS) == null) {
            val channel = NotificationChannel(
                AlarmConstants.CHANNEL_ID_MED_REMINDERS,
                "Medication Reminders",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Exact-time medication dose reminders and follow-up nags"
                enableVibration(true)
                setShowBadge(true)
            }
            manager.createNotificationChannel(channel)
        }

        if (manager.getNotificationChannel(AlarmConstants.CHANNEL_ID_HABIT_REMINDERS) == null) {
            val habitChannel = NotificationChannel(
                AlarmConstants.CHANNEL_ID_HABIT_REMINDERS,
                "Habit Reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Gentle reminders for scheduled daily and weekly habits"
                setShowBadge(true)
            }
            manager.createNotificationChannel(habitChannel)
        }

        if (manager.getNotificationChannel(AlarmConstants.CHANNEL_ID_REFILL_ALERTS) == null) {
            val refillChannel = NotificationChannel(
                AlarmConstants.CHANNEL_ID_REFILL_ALERTS,
                "Refill Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "Privacy-safe alerts when medication supply reaches its refill threshold"
                setShowBadge(true)
            }
            manager.createNotificationChannel(refillChannel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun isNotificationActive(context: Context, notificationId: Int): Boolean {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return false
        return manager.activeNotifications.any { it.id == notificationId }
    }

    fun showGroupedMedicationReminder(
        context: Context,
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int,
        scheduledFor: Long,
        pendingCount: Int,
        nagCount: Int,
        isSnoozed: Boolean,
        snoozeMinutes: Int,
        onlyAlertOnce: Boolean,
        snoozeCount: Int = 0
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val slotId = AlarmConstants.slotNotificationId(dateEpochDay, timeBlock, timeMinutes)
        val copy = GroupedReminderFormatter.format(
            timeBlock = timeBlock,
            pendingCount = pendingCount,
            nagCount = nagCount,
            isSnoozed = isSnoozed,
            snoozeMinutes = snoozeMinutes,
            snoozeCount = snoozeCount
        )

        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmConstants.EXTRA_NAV_DESTINATION, RegimenDestination.MEDS.route)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            slotId,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val takenIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = AlarmConstants.ACTION_NOTIFICATION_TAKEN
            putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
            putExtra(AlarmConstants.EXTRA_TIME_BLOCK, timeBlock.name)
            putExtra(AlarmConstants.EXTRA_TIME_MINUTES, timeMinutes)
            putExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, scheduledFor)
        }
        val takenPendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.slotTakenActionRequestCode(slotId),
            takenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = AlarmConstants.ACTION_NOTIFICATION_SNOOZE
            putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
            putExtra(AlarmConstants.EXTRA_TIME_BLOCK, timeBlock.name)
            putExtra(AlarmConstants.EXTRA_TIME_MINUTES, timeMinutes)
            putExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, scheduledFor)
            putExtra(AlarmConstants.EXTRA_NAG_COUNT, nagCount)
            putExtra(AlarmConstants.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
            putExtra(AlarmConstants.EXTRA_SNOOZE_COUNT, snoozeCount)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.slotSnoozeActionRequestCode(slotId),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val skipIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = AlarmConstants.ACTION_NOTIFICATION_SKIP_BLOCK
            putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
            putExtra(AlarmConstants.EXTRA_TIME_BLOCK, timeBlock.name)
            putExtra(AlarmConstants.EXTRA_TIME_MINUTES, timeMinutes)
            putExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, scheduledFor)
        }
        val skipPendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.slotSkipActionRequestCode(slotId),
            skipIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, AlarmConstants.CHANNEL_ID_MED_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_pill)
            .setContentTitle(copy.title)
            .setContentText(copy.body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .setOnlyAlertOnce(onlyAlertOnce)
            .setContentIntent(contentPendingIntent)
            .addAction(0, copy.primaryActionLabel, takenPendingIntent)
        copy.snoozeActionLabel?.let { snoozeLabel ->
            builder.addAction(0, snoozeLabel, snoozePendingIntent)
        }
        builder.addAction(0, copy.skipActionLabel, skipPendingIntent)
        val notification = builder.build()

        try {
            NotificationManagerCompat.from(context).notify(slotId, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; fail safely.
        }
    }

    fun dismissSlotNotification(
        context: Context,
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ) {
        NotificationManagerCompat.from(context)
            .cancel(AlarmConstants.slotNotificationId(dateEpochDay, timeBlock, timeMinutes))
    }

    fun showMedicationReminder(
        context: Context,
        medication: Medication,
        schedule: MedSchedule,
        scheduledFor: Long,
        nagCount: Int,
        isSnoozed: Boolean
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmConstants.EXTRA_NAV_DESTINATION, RegimenDestination.MEDS.route)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            AlarmConstants.notificationId(schedule.id),
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val takenIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = AlarmConstants.ACTION_NOTIFICATION_TAKEN
            putExtra(AlarmConstants.EXTRA_SCHEDULE_ID, schedule.id)
            putExtra(AlarmConstants.EXTRA_MED_ID, medication.id)
            putExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, scheduledFor)
        }
        val takenPendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.takenActionRequestCode(schedule.id),
            takenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = AlarmConstants.ACTION_NOTIFICATION_SNOOZE
            putExtra(AlarmConstants.EXTRA_SCHEDULE_ID, schedule.id)
            putExtra(AlarmConstants.EXTRA_MED_ID, medication.id)
            putExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, scheduledFor)
            putExtra(AlarmConstants.EXTRA_NAG_COUNT, nagCount)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.snoozeActionRequestCode(schedule.id),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val skipIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = AlarmConstants.ACTION_NOTIFICATION_SKIP_BLOCK
            putExtra(AlarmConstants.EXTRA_SCHEDULE_ID, schedule.id)
            putExtra(AlarmConstants.EXTRA_MED_ID, medication.id)
            putExtra(AlarmConstants.EXTRA_SCHEDULED_FOR, scheduledFor)
        }
        val skipPendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.skipActionRequestCode(schedule.id),
            skipIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dosageText = medication.formattedDosage()
        val title = if (dosageText.isNotEmpty()) {
            "${medication.name} • $dosageText"
        } else {
            medication.name
        }

        val subtitle = when {
            isSnoozed -> "${schedule.timeBlock.displayName} dose • Snoozed reminder"
            nagCount > 0 -> "${schedule.timeBlock.displayName} dose • Reminder $nagCount/${AlarmConstants.MAX_NAG_COUNT}"
            else -> "${schedule.timeBlock.displayName} dose due now"
        }

        val notification = NotificationCompat.Builder(context, AlarmConstants.CHANNEL_ID_MED_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_pill)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(false)
            .setOnlyAlertOnce(false)
            .setContentIntent(contentPendingIntent)
            .addAction(0, "Taken", takenPendingIntent)
            .addAction(0, "Snooze 15m", snoozePendingIntent)
            .addAction(0, "Skip", skipPendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context)
                .notify(AlarmConstants.notificationId(schedule.id), notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; fail safely.
        }
    }

    fun dismissNotification(context: Context, scheduleId: Long) {
        NotificationManagerCompat.from(context)
            .cancel(AlarmConstants.notificationId(scheduleId))
    }

    fun showHabitReminder(
        context: Context,
        habit: Habit,
        dateEpochDay: Long,
        currentValue: Double,
        snoozeMinutes: Int,
        snoozeCount: Int = 0,
        isSnoozed: Boolean = false
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val notificationId = AlarmConstants.habitNotificationId(habit.id)
        val copy = HabitReminderHelper.formatCopy(
            habit = habit,
            currentValue = currentValue,
            snoozeMinutes = snoozeMinutes,
            snoozeCount = snoozeCount,
            isSnoozed = isSnoozed
        )

        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmConstants.EXTRA_NAV_DESTINATION, RegimenDestination.HABITS.route)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val primaryPendingIntent = if (copy.isNumericLogAction) {
            val logIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(AlarmConstants.EXTRA_NAV_DESTINATION, RegimenDestination.HABITS.route)
                putExtra(AlarmConstants.EXTRA_OPEN_NUMERIC_HABIT_ID, habit.id)
            }
            PendingIntent.getActivity(
                context,
                AlarmConstants.habitLogActionRequestCode(habit.id),
                logIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        } else {
            val doneIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = AlarmConstants.ACTION_HABIT_NOTIFICATION_DONE
                putExtra(AlarmConstants.EXTRA_HABIT_ID, habit.id)
                putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
            }
            PendingIntent.getBroadcast(
                context,
                AlarmConstants.habitDoneActionRequestCode(habit.id),
                doneIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val snoozeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = AlarmConstants.ACTION_HABIT_NOTIFICATION_SNOOZE
            putExtra(AlarmConstants.EXTRA_HABIT_ID, habit.id)
            putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
            putExtra(AlarmConstants.EXTRA_SNOOZE_COUNT, snoozeCount)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.habitSnoozeActionRequestCode(habit.id),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val skipIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = AlarmConstants.ACTION_HABIT_NOTIFICATION_SKIP
            putExtra(AlarmConstants.EXTRA_HABIT_ID, habit.id)
            putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
        }
        val skipPendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.habitSkipActionRequestCode(habit.id),
            skipIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, AlarmConstants.CHANNEL_ID_HABIT_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_pill)
            .setContentTitle(copy.title)
            .setContentText(copy.body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .addAction(0, copy.primaryActionLabel, primaryPendingIntent)

        copy.snoozeActionLabel?.let { snoozeLabel ->
            builder.addAction(0, snoozeLabel, snoozePendingIntent)
        }
        builder.addAction(0, copy.skipActionLabel, skipPendingIntent)

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked concurrently; fail safely.
        }
    }

    fun dismissHabitNotification(context: Context, habitId: Long) {
        NotificationManagerCompat.from(context)
            .cancel(AlarmConstants.habitNotificationId(habitId))
    }

    fun showGroupedHabitReminder(
        context: Context,
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int,
        pendingHabits: List<PendingHabitReminder>,
        snoozeMinutes: Int,
        snoozeCount: Int = 0,
        isSnoozed: Boolean = false,
        onlyAlertOnce: Boolean = false
    ) {
        if (pendingHabits.isEmpty()) return
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val slotId = AlarmConstants.habitSlotNotificationId(dateEpochDay, timeBlock, timeMinutes)
        val copy = HabitReminderHelper.formatSlotCopy(
            timeBlock = timeBlock,
            pendingHabits = pendingHabits,
            snoozeMinutes = snoozeMinutes,
            snoozeCount = snoozeCount,
            isSnoozed = isSnoozed
        )

        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmConstants.EXTRA_NAV_DESTINATION, RegimenDestination.HABITS.route)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            slotId,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val primaryPendingIntent = when (copy.primaryAction) {
            HabitSlotPrimaryAction.DONE_SINGLE -> {
                val habitId = pendingHabits.first().habit.id
                val doneIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                    action = AlarmConstants.ACTION_HABIT_NOTIFICATION_DONE
                    putExtra(AlarmConstants.EXTRA_HABIT_ID, habitId)
                    putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
                    putExtra(AlarmConstants.EXTRA_TIME_BLOCK, timeBlock.name)
                    putExtra(AlarmConstants.EXTRA_TIME_MINUTES, timeMinutes)
                }
                PendingIntent.getBroadcast(
                    context,
                    AlarmConstants.habitSlotDoneActionRequestCode(slotId),
                    doneIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            HabitSlotPrimaryAction.LOG_SINGLE -> {
                val habitId = pendingHabits.first().habit.id
                val logIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(AlarmConstants.EXTRA_NAV_DESTINATION, RegimenDestination.HABITS.route)
                    putExtra(AlarmConstants.EXTRA_OPEN_NUMERIC_HABIT_ID, habitId)
                }
                PendingIntent.getActivity(
                    context,
                    AlarmConstants.habitSlotLogActionRequestCode(slotId),
                    logIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            HabitSlotPrimaryAction.DONE_ALL -> {
                val doneAllIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                    action = AlarmConstants.ACTION_HABIT_NOTIFICATION_DONE
                    putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
                    putExtra(AlarmConstants.EXTRA_TIME_BLOCK, timeBlock.name)
                    putExtra(AlarmConstants.EXTRA_TIME_MINUTES, timeMinutes)
                }
                PendingIntent.getBroadcast(
                    context,
                    AlarmConstants.habitSlotDoneActionRequestCode(slotId),
                    doneAllIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            HabitSlotPrimaryAction.OPEN_HABITS -> {
                val openIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra(AlarmConstants.EXTRA_NAV_DESTINATION, RegimenDestination.HABITS.route)
                }
                PendingIntent.getActivity(
                    context,
                    AlarmConstants.habitSlotLogActionRequestCode(slotId),
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }
        }

        val snoozeIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = AlarmConstants.ACTION_HABIT_NOTIFICATION_SNOOZE
            putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
            putExtra(AlarmConstants.EXTRA_TIME_BLOCK, timeBlock.name)
            putExtra(AlarmConstants.EXTRA_TIME_MINUTES, timeMinutes)
            putExtra(AlarmConstants.EXTRA_SNOOZE_COUNT, snoozeCount)
        }
        val snoozePendingIntent = PendingIntent.getBroadcast(
            context,
            AlarmConstants.habitSlotSnoozeActionRequestCode(slotId),
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val publicVersion = NotificationCompat.Builder(context, AlarmConstants.CHANNEL_ID_HABIT_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_pill)
            .setContentTitle("${timeBlock.displayName} Habits")
            .setContentText(copy.publicBody)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()

        val builder = NotificationCompat.Builder(context, AlarmConstants.CHANNEL_ID_HABIT_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_pill)
            .setContentTitle(copy.title)
            .setContentText(copy.body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setOnlyAlertOnce(onlyAlertOnce)
            .setPublicVersion(publicVersion)
            .setContentIntent(contentPendingIntent)
            .addAction(0, copy.primaryActionLabel, primaryPendingIntent)

        if (copy.expandedLines.isNotEmpty()) {
            val inboxStyle = NotificationCompat.InboxStyle()
                .setBigContentTitle(copy.title)
            copy.expandedSummary?.let { inboxStyle.setSummaryText(it) }
            copy.expandedLines.forEach { inboxStyle.addLine(it) }
            builder.setStyle(inboxStyle)
        }

        copy.snoozeActionLabel?.let { snoozeLabel ->
            builder.addAction(0, snoozeLabel, snoozePendingIntent)
        }

        copy.skipActionLabel?.let { skipLabel ->
            val skipIntent = Intent(context, NotificationActionReceiver::class.java).apply {
                action = AlarmConstants.ACTION_HABIT_NOTIFICATION_SKIP
                if (pendingHabits.size == 1) {
                    putExtra(AlarmConstants.EXTRA_HABIT_ID, pendingHabits.first().habit.id)
                }
                putExtra(AlarmConstants.EXTRA_DATE_EPOCH_DAY, dateEpochDay)
                putExtra(AlarmConstants.EXTRA_TIME_BLOCK, timeBlock.name)
                putExtra(AlarmConstants.EXTRA_TIME_MINUTES, timeMinutes)
            }
            val skipPendingIntent = PendingIntent.getBroadcast(
                context,
                AlarmConstants.habitSlotSkipActionRequestCode(slotId),
                skipIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, skipLabel, skipPendingIntent)
        }

        try {
            NotificationManagerCompat.from(context).notify(slotId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked concurrently; fail safely.
        }
    }

    fun dismissHabitSlotNotification(
        context: Context,
        dateEpochDay: Long,
        timeBlock: TimeBlock,
        timeMinutes: Int
    ) {
        NotificationManagerCompat.from(context)
            .cancel(AlarmConstants.habitSlotNotificationId(dateEpochDay, timeBlock, timeMinutes))
    }

    fun showLowSupplyAlert(context: Context, lowSupplyCount: Int) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val copy = RefillAlertHelper.formatCopy(lowSupplyCount)
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmConstants.EXTRA_NAV_DESTINATION, RegimenDestination.MEDS.route)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            AlarmConstants.REFILL_ALERT_NOTIFICATION_ID,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, AlarmConstants.CHANNEL_ID_REFILL_ALERTS)
            .setSmallIcon(R.drawable.ic_notification_pill)
            .setContentTitle(copy.title)
            .setContentText(copy.body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context)
                .notify(AlarmConstants.REFILL_ALERT_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; fail safely.
        }
    }

    fun dismissLowSupplyAlert(context: Context) {
        NotificationManagerCompat.from(context)
            .cancel(AlarmConstants.REFILL_ALERT_NOTIFICATION_ID)
    }

    fun showSedentaryNudge(
        context: Context,
        inactiveHours: Int,
        activeHoursSoFar: Int,
        targetHours: Int
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmConstants.EXTRA_NAV_DESTINATION, RegimenDestination.HABITS.route)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            AlarmConstants.SEDENTARY_NUDGE_NOTIFICATION_ID,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hourWord = if (inactiveHours == 1) "hour" else "hours"
        val notification = NotificationCompat.Builder(context, AlarmConstants.CHANNEL_ID_HABIT_REMINDERS)
            .setSmallIcon(R.drawable.ic_notification_pill)
            .setContentTitle("Time to stretch your legs")
            .setContentText("Still for $inactiveHours $hourWord — $activeHoursSoFar of $targetHours active hours logged today.")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context)
                .notify(AlarmConstants.SEDENTARY_NUDGE_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // Permission revoked concurrently; fail safely.
        }
    }
}
