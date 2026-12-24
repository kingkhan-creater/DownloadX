package com.example.util

import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    private val oneDecimal = DecimalFormat("#,##0.#")

    fun formatBytes(bytes: Long?): String {
        if (bytes == null || bytes < 0L) return "Unknown"
        if (bytes < 1024L) return "$bytes B"
        val units = arrayOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unitIdx = -1
        while (value >= 1024.0 && unitIdx < units.lastIndex) {
            value /= 1024.0
            unitIdx++
        }
        return "${oneDecimal.format(value)} ${units[unitIdx]}"
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "0 B/s"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(remainingBytes: Long?, bytesPerSec: Long): String {
        if (remainingBytes == null || remainingBytes <= 0L || bytesPerSec <= 0L) return "—"
        val totalSeconds = remainingBytes / bytesPerSec
        if (totalSeconds < 60L) return "${totalSeconds}s"
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        if (minutes < 60L) return "${minutes}m ${seconds}s"
        val hours = minutes / 60L
        val remMin = minutes % 60L
        return "${hours}h ${remMin}m"
    }

    fun formatDuration(seconds: Double?): String {
        if (seconds == null || seconds <= 0.0) return "—"
        val total = seconds.toLong()
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun formatDate(epochMillis: Long): String {
        val formatter = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US)
        return formatter.format(Date(epochMillis))
    }
}
