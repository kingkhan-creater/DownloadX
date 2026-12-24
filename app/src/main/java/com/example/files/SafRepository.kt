package com.example.files

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Storage Access Framework helper for user-selected destination folders.
 */
class SafRepository(private val context: Context) {
    fun persistTreePermission(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
    }

    fun readableFolderName(treeUriString: String?): String {
        if (treeUriString.isNullOrBlank()) return "Downloads/DownloadX (Default)"
        return runCatching {
            val uri = Uri.parse(treeUriString)
            uri.lastPathSegment?.substringAfterLast(':')?.ifBlank { "Selected folder" } ?: "Selected folder"
        }.getOrDefault("Selected folder")
    }
}
