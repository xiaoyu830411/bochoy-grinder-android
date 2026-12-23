package com.yanglinkui.bochoy.grinder.diagnostics

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.yanglinkui.bochoy.grinder.BuildConfig
import com.yanglinkui.bochoy.grinder.core.ble.DiagnosticLog
import java.io.File
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Writes an app-private text file and exposes it only through the user's system Share action. */
object DiagnosticLogExporter {
    fun createShareIntent(context: Context, diagnostics: DiagnosticLog): Intent {
        val directory = File(context.cacheDir, "diagnostics").apply { mkdirs() }
        val timestamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
            .withZone(ZoneOffset.UTC)
            .format(Instant.now())
        val file = File(directory, "bochoy-diagnostics-$timestamp.txt")
        val header = buildString {
            append("Bochoy Grinder ")
            append(BuildConfig.VERSION_NAME)
            append(" (")
            append(BuildConfig.VERSION_CODE)
            append(")\nVariant: ")
            append(if (BuildConfig.DEMO_MODE) "demo" else "real")
            append("\nAndroid: ")
            append(android.os.Build.VERSION.RELEASE)
            append(" / API ")
            appendLine(android.os.Build.VERSION.SDK_INT)
            appendLine("---")
        }
        file.writeText(header + diagnostics.export())
        val uri = FileProvider.getUriForFile(
            context,
            context.packageName + ".fileprovider",
            file,
        )
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            clipData = android.content.ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
