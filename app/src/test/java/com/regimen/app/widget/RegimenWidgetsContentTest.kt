package com.regimen.app.widget

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.testing.unit.runGlanceAppWidgetUnitTest
import androidx.glance.testing.unit.hasText
import com.regimen.app.MainActivity
import com.regimen.app.data.model.HabitType
import com.regimen.app.data.model.TimeBlock
import com.regimen.app.ui.theme.ThemeMode
import com.regimen.app.ui.theme.ThemeSettings
import org.junit.Test

class RegimenWidgetsContentTest {

    private val theme = ThemeSettings(themeMode = ThemeMode.LIGHT, dynamicColor = false)
    private val openAction = actionStartActivity<MainActivity>()

    @Test
    fun medsWidget_emptyState() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(220.dp, 140.dp))
        val widget = MedsWidget()
        provideComposable {
            RegimenGlanceTheme.Apply(theme) {
                widget.MedsWidgetContent(
                    snapshot = MedsWidgetSnapshot(emptyList(), totalTodayCount = 0, takenTodayCount = 0),
                    showSingleCard = false,
                    isCompactWidth = false,
                    openActionOverride = openAction
                )
            }
        }
        onNode(hasText("No doses scheduled today")).assertExists()
    }

    @Test
    fun medsWidget_allCaughtUpState() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(220.dp, 140.dp))
        val widget = MedsWidget()
        provideComposable {
            RegimenGlanceTheme.Apply(theme) {
                widget.MedsWidgetContent(
                    snapshot = MedsWidgetSnapshot(emptyList(), totalTodayCount = 3, takenTodayCount = 3),
                    showSingleCard = false,
                    isCompactWidth = false,
                    openActionOverride = openAction
                )
            }
        }
        onNode(hasText("All caught up")).assertExists()
        onNode(hasText("3/3 taken today")).assertExists()
    }

    @Test
    fun medsWidget_dueNowList() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(220.dp, 140.dp))
        val widget = MedsWidget()
        provideComposable {
            RegimenGlanceTheme.Apply(theme) {
                widget.MedsWidgetContent(
                    snapshot = MedsWidgetSnapshot(
                        pendingGroups = listOf(
                            WidgetMedGroupRow(
                                timeBlock = TimeBlock.MORNING,
                                dueMinutes = 480,
                                pendingCount = 2,
                                isOverdue = false,
                                medNamesSummary = "Vitamin D, Magnesium"
                            )
                        ),
                        totalTodayCount = 4,
                        takenTodayCount = 2
                    ),
                    showSingleCard = false,
                    isCompactWidth = false,
                    openActionOverride = openAction
                )
            }
        }
        onNode(hasText("Meds")).assertExists()
        onNode(hasText("2/4")).assertExists()
    }

    @Test
    fun habitsWidget_emptyAndCompletedStates() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(220.dp, 140.dp))
        val widget = HabitsWidget()
        provideComposable {
            RegimenGlanceTheme.Apply(theme) {
                widget.HabitsWidgetContent(
                    snapshot = HabitsWidgetSnapshot(emptyList(), completedCount = 0, totalActiveCount = 0),
                    showSingleCard = false,
                    isCompactWidth = false,
                    openActionOverride = openAction
                )
            }
        }
        onNode(hasText("No active habits")).assertExists()
    }

    @Test
    fun habitsWidget_dueNowAndProgress() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(220.dp, 140.dp))
        val widget = HabitsWidget()
        provideComposable {
            RegimenGlanceTheme.Apply(theme) {
                widget.HabitsWidgetContent(
                    snapshot = HabitsWidgetSnapshot(
                        habits = listOf(
                            WidgetHabitRow(1L, "Walk", HabitType.YES_NO, false, 0.0, 1.0, null, 540),
                            WidgetHabitRow(2L, "Water", HabitType.NUMERIC, true, 8.0, 8.0, "cups", null)
                        ),
                        completedCount = 1,
                        totalActiveCount = 2
                    ),
                    showSingleCard = false,
                    isCompactWidth = false,
                    openActionOverride = openAction
                )
            }
        }
        onNode(hasText("Habits")).assertExists()
        onNode(hasText("1/2")).assertExists()
    }

    @Test
    fun nextUpWidget_emptyState() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(220.dp, 140.dp))
        val widget = NextUpWidget()
        provideComposable {
            RegimenGlanceTheme.Apply(theme) {
                widget.NextUpContent(
                    queue = emptyList(),
                    showSingleCard = false,
                    isCompactWidth = false,
                    openActionOverride = openAction
                )
            }
        }
        onNode(hasText("All caught up")).assertExists()
        onNode(hasText("No meds or habits due")).assertExists()
    }

    @Test
    fun nextUpWidget_populatedQueue() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(220.dp, 140.dp))
        val widget = NextUpWidget()
        val queue = listOf(
            NextUpItem.MedGroup(
                timeBlock = TimeBlock.MORNING,
                dueMinutes = 480,
                pendingCount = 2,
                isOverdue = false,
                medNamesSummary = "Vitamin D, Magnesium"
            ),
            NextUpItem.HabitTask(
                habitId = 42L,
                name = "Read 20 min",
                type = HabitType.YES_NO,
                dueMinutes = 1200,
                isOverdue = false,
                currentValue = 0.0,
                targetValue = 1.0,
                unit = null,
                sortOrder = 1
            )
        )
        provideComposable {
            RegimenGlanceTheme.Apply(theme) {
                widget.NextUpContent(
                    queue = queue,
                    showSingleCard = false,
                    isCompactWidth = false,
                    openActionOverride = openAction
                )
            }
        }
        onNode(hasText("Morning Meds (2)")).assertExists()
        onNode(hasText("Read 20 min")).assertExists()
    }

    @Test
    fun nextUpWidget_singleCardSeparatesMoreCountOntoSecondLine() = runGlanceAppWidgetUnitTest {
        setAppWidgetSize(DpSize(140.dp, 80.dp))
        val widget = NextUpWidget()
        val queue = listOf(
            NextUpItem.HabitTask(
                habitId = 1L,
                name = "Walk",
                type = HabitType.YES_NO,
                dueMinutes = 18 * 60,
                isOverdue = false,
                currentValue = 0.0,
                targetValue = 1.0,
                unit = null,
                sortOrder = 0
            )
        ) + (2L..5L).map { id ->
            NextUpItem.HabitTask(
                habitId = id,
                name = "Task $id",
                type = HabitType.YES_NO,
                dueMinutes = 19 * 60,
                isOverdue = false,
                currentValue = 0.0,
                targetValue = 1.0,
                unit = null,
                sortOrder = id.toInt()
            )
        }
        provideComposable {
            RegimenGlanceTheme.Apply(theme) {
                widget.NextUpContent(
                    queue = queue,
                    showSingleCard = true,
                    isCompactWidth = true,
                    openActionOverride = openAction
                )
            }
        }
        onNode(hasText("Walk")).assertExists()
        onNode(hasText("Due 6:00 PM")).assertExists()
        onNode(hasText("+4 more")).assertExists()
        onNode(hasText("• +4 more")).assertDoesNotExist()
    }
}
