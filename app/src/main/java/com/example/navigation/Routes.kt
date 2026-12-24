package com.example.navigation

object Routes {
    const val HOME = "home"
    const val DOWNLOADS = "downloads"
    const val BROWSER = "browser"
    const val FILES = "files"
    const val SETTINGS = "settings"
    const val ANALYZER = "analyzer"
    const val DOWNLOAD_DETAILS = "download_details/{taskId}"
    const val TORRENT_ADD = "torrent_add"
    const val TORRENT_DETAILS = "torrent_details/{torrentId}"
    const val ONBOARDING = "onboarding"
    const val PERMISSION_RATIONALE = "permission_rationale"

    fun downloadDetails(taskId: String): String = "download_details/$taskId"
    fun torrentDetails(torrentId: String): String = "torrent_details/$torrentId"
}
