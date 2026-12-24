package com.example.browser

import android.webkit.DownloadListener
import com.example.download.FilenameSanitizer
import com.example.resolver.UrlValidator
import com.example.resolver.ValidationResult

/**
 * Standard Android WebView DownloadListener that hands off normal downloadable
 * responses to the LinkAnalyzer confirmation sheet — never silently downloads
 * and never injects scripts to scrape protected media.
 */
class BrowserDownloadListener(
    private val urlValidator: UrlValidator = UrlValidator(),
    private val onDownloadRequested: (url: String, suggestedName: String?, mimeType: String?, contentLength: Long?) -> Unit
) : DownloadListener {
    override fun onDownloadStart(
        url: String?,
        userAgent: String?,
        contentDisposition: String?,
        mimetype: String?,
        contentLength: Long
    ) {
        if (url.isNullOrBlank()) return
        val check = urlValidator.validate(url)
        if (check is ValidationResult.Invalid) return
        val name = FilenameSanitizer.parseContentDispositionFilename(contentDisposition)
            ?: FilenameSanitizer.extractFilenameFromUrl(url)
        onDownloadRequested(
            url,
            name,
            mimetype?.takeIf { it.isNotBlank() },
            contentLength.takeIf { it > 0L }
        )
    }
}
