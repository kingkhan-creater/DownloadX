package com.example.files

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import com.example.domain.model.FileCategory
import com.example.resolver.ResourceClassifier
import java.io.File

data class LocalFileItem(
    val id: String,
    val name: String,
    val sizeBytes: Long,
    val mimeType: String?,
    val category: FileCategory,
    val lastModified: Long,
    val uriString: String,
    val internalFile: File? = null,
    val apkPackageName: String? = null,
    val apkVersionName: String? = null
)

class FileRepository(private val context: Context) {
    val managedDownloadsDir: File
        get() = File(context.filesDir, "downloads").apply { mkdirs() }

    val tempDir: File
        get() = File(context.filesDir, "temp_downloads").apply { mkdirs() }

    fun listManagedFiles(): List<LocalFileItem> {
        val files = managedDownloadsDir.listFiles()?.filter { it.isFile } ?: emptyList()
        return files.sortedByDescending { it.lastModified() }.map { file ->
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val ext = file.extension.lowercase()
            val mime = guessMime(ext)
            val apkInfo = if (ext == "apk") inspectApk(file) else null
            LocalFileItem(
                id = file.absolutePath,
                name = file.name,
                sizeBytes = file.length(),
                mimeType = mime,
                category = ResourceClassifier.categorize(file.name, mime),
                lastModified = file.lastModified(),
                uriString = uri.toString(),
                internalFile = file,
                apkPackageName = apkInfo?.first,
                apkVersionName = apkInfo?.second
            )
        }
    }

    fun calculateTempSizeBytes(): Long =
        tempDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun calculateManagedSizeBytes(): Long =
        managedDownloadsDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun clearTempFiles(): Long {
        val freed = calculateTempSizeBytes()
        tempDir.listFiles()?.forEach { it.deleteRecursively() }
        return freed
    }

    fun renameFile(item: LocalFileItem, newName: String): Boolean {
        val file = item.internalFile ?: return false
        val safeName = com.example.download.FilenameSanitizer.sanitize(newName, file.name)
        val target = File(file.parentFile, safeName)
        if (target.exists()) return false
        return file.renameTo(target)
    }

    fun deleteFile(item: LocalFileItem): Boolean {
        val file = item.internalFile
        if (file != null && file.exists()) {
            return file.delete()
        }
        return runCatching {
            context.contentResolver.delete(Uri.parse(item.uriString), null, null) > 0
        }.getOrDefault(false)
    }

    fun openFileIntent(uriString: String, mimeType: String?): Intent {
        val uri = Uri.parse(uriString)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun shareFileIntent(uriString: String, mimeType: String?, fileName: String): Intent {
        val uri = Uri.parse(uriString)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType ?: "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, fileName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun inspectApk(file: File): Pair<String, String>? = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(file.absolutePath, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageArchiveInfo(file.absolutePath, 0)
        }
        val pkg = info?.packageName ?: return null
        val ver = info.versionName ?: "unknown"
        pkg to ver
    }.getOrNull()

    private fun guessMime(ext: String): String = when (ext) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "ts" -> "video/mp2t"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "flac" -> "audio/flac"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "pdf" -> "application/pdf"
        "txt" -> "text/plain"
        "zip" -> "application/zip"
        "apk" -> "application/vnd.android.package-archive"
        "torrent" -> "application/x-bittorrent"
        else -> "*/*"
    }
}
