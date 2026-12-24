package com.example.resolver.adapters

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class CloudAdapterResult(
    val providerName: String,
    val directCandidateUrl: String? = null,
    val requiresAuth: Boolean = false,
    val noteEn: String,
    val noteUr: String
)

interface CloudProviderAdapter {
    val providerName: String
    fun matches(url: String): Boolean
    fun inspect(url: String): CloudAdapterResult
}

class GoogleDriveAdapter : CloudProviderAdapter {
    override val providerName: String = "Google Drive"

    override fun matches(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: return false
        return host == "drive.google.com" || host == "docs.google.com"
    }

    override fun inspect(url: String): CloudAdapterResult {
        val fileId = Regex("""/file/d/([a-zA-Z0-9_-]+)""").find(url)?.groupValues?.get(1)
            ?: url.toHttpUrlOrNull()?.queryParameter("id")
        return if (fileId != null) {
            CloudAdapterResult(
                providerName = providerName,
                directCandidateUrl = null, // Do not bypass confirmation pages or quotas.
                requiresAuth = true,
                noteEn = "Google Drive links may require sign-in or virus-scan confirmation. Open in Browser to authorize the official download.",
                noteUr = "Google Drive link ke liye sign-in ya confirmation page zaroori ho sakta hai. Official download ke liye Browser mein kholein."
            )
        } else {
            CloudAdapterResult(
                providerName = providerName,
                requiresAuth = true,
                noteEn = "This Google Drive page does not expose a direct public download URL.",
                noteUr = "Is Google Drive page se direct public download link nahi mila."
            )
        }
    }
}

class DropboxAdapter : CloudProviderAdapter {
    override val providerName: String = "Dropbox"

    override fun matches(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: return false
        return host == "dropbox.com" || host == "www.dropbox.com" || host == "dl.dropboxusercontent.com"
    }

    override fun inspect(url: String): CloudAdapterResult {
        val parsed = url.toHttpUrlOrNull()
        if (parsed?.host?.equals("dl.dropboxusercontent.com", ignoreCase = true) == true) {
            return CloudAdapterResult(
                providerName = providerName,
                directCandidateUrl = url,
                requiresAuth = false,
                noteEn = "Public Dropbox direct link detected.",
                noteUr = "Public Dropbox direct link mil gaya hai."
            )
        }
        return CloudAdapterResult(
            providerName = providerName,
            directCandidateUrl = null,
            requiresAuth = true,
            noteEn = "Dropbox share pages may require confirmation or sign-in. Open in Browser to trigger the official download.",
            noteUr = "Dropbox share page ke liye browser confirmation ya sign-in zaroori ho sakta hai."
        )
    }
}

class OneDriveAdapter : CloudProviderAdapter {
    override val providerName: String = "OneDrive"

    override fun matches(url: String): Boolean {
        val host = url.toHttpUrlOrNull()?.host?.lowercase() ?: return false
        return host == "onedrive.live.com" || host == "1drv.ms" || host.endsWith(".sharepoint.com")
    }

    override fun inspect(url: String): CloudAdapterResult = CloudAdapterResult(
        providerName = providerName,
        requiresAuth = true,
        noteEn = "OneDrive/SharePoint requires an official browser or account sign-in flow to authorize downloads.",
        noteUr = "OneDrive/SharePoint download ke liye official browser ya account sign-in zaroori hai."
    )
}
