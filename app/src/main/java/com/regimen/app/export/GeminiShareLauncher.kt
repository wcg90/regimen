package com.regimen.app.export

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast

object GeminiShareLauncher {

    private const val GEMINI_PACKAGE = "com.google.android.apps.bard"

    fun launchGemini(context: Context, payload: String) {
        val geminiIntent = buildSendIntent(context, payload).apply {
            setPackage(GEMINI_PACKAGE)
        }
        try {
            context.startActivity(geminiIntent)
        } catch (_: ActivityNotFoundException) {
            val fallbackChooser = Intent.createChooser(
                buildSendIntent(context, payload),
                "Analyze with AI"
            ).apply {
                if (context !is Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(fallbackChooser)
        }
    }

    fun launchGenericShare(context: Context, payload: String) {
        val chooser = Intent.createChooser(
            buildSendIntent(context, payload),
            "Share Regimen Report"
        ).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        context.startActivity(chooser)
    }

    fun copyToClipboard(context: Context, payload: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("Regimen Compliance Report", payload))
        Toast.makeText(context, "Copied report to clipboard", Toast.LENGTH_SHORT).show()
    }

    private fun buildSendIntent(context: Context, payload: String): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Regimen Compliance Report")
            putExtra(Intent.EXTRA_TEXT, payload)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
