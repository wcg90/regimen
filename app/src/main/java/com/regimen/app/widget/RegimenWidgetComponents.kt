package com.regimen.app.widget

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.regimen.app.MainActivity
import com.regimen.app.alarms.AlarmConstants

fun openTabAction(context: Context, destinationRoute: String): Action {
    val intent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra(AlarmConstants.EXTRA_NAV_DESTINATION, destinationRoute)
    }
    return actionStartActivity(intent)
}

@Composable
fun GlanceModifier.regimenWidgetSurface(): GlanceModifier {
    val radiusModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        cornerRadius(android.R.dimen.system_app_widget_background_radius)
    } else {
        cornerRadius(24.dp)
    }
    return this
        .fillMaxSize()
        .appWidgetBackground()
        .background(GlanceTheme.colors.primaryContainer)
        .then(radiusModifier)
}

@Composable
fun WidgetActionButton(
    text: String,
    onClick: Action,
    isCircular: Boolean = false,
    isSecondary: Boolean = false,
    compact: Boolean = false
) {
    val bgColor = if (isSecondary) {
        GlanceTheme.colors.surfaceVariant
    } else {
        GlanceTheme.colors.primary
    }
    val contentColor = if (isSecondary) {
        GlanceTheme.colors.onSurfaceVariant
    } else {
        GlanceTheme.colors.onPrimary
    }

    if (isCircular) {
        val diameter = if (compact) 40.dp else 48.dp
        Box(
            modifier = GlanceModifier
                .size(diameter)
                .cornerRadius(diameter / 2)
                .background(bgColor)
                .clickable(onClick),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                maxLines = 1,
                style = TextStyle(
                    color = contentColor,
                    fontSize = if (compact) 14.sp else 15.sp,
                    fontWeight = FontWeight.Bold
                )
            )
        }
    } else {
        val height = if (compact) 38.dp else 44.dp
        val hPad = if (compact) 12.dp else 16.dp
        Box(
            modifier = GlanceModifier
                .height(height)
                .cornerRadius(height / 2)
                .background(bgColor)
                .clickable(onClick)
                .padding(horizontal = hPad),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                maxLines = 1,
                style = TextStyle(
                    color = contentColor,
                    fontSize = if (compact) 13.sp else 14.sp,
                    fontWeight = if (isSecondary) FontWeight.Medium else FontWeight.Bold
                )
            )
        }
    }
}

@Composable
fun WidgetEmptyState(
    title: String,
    subtitle: String? = null,
    onClick: Action = actionStartActivity(Intent(androidx.glance.LocalContext.current, MainActivity::class.java))
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .clickable(onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = TextStyle(
                color = GlanceTheme.colors.onPrimaryContainer,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        )
        if (subtitle != null) {
            Spacer(GlanceModifier.height(2.dp))
            Text(
                text = subtitle,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurfaceVariant,
                    fontSize = 12.sp
                )
            )
        }
    }
}
