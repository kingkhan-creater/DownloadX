package com.example.resolver.stream

import com.example.resolver.MediaRendition
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

data class DashManifest(
    val isDrmProtected: Boolean,
    val drmReason: String? = null,
    val durationSeconds: Double? = null,
    val renditions: List<MediaRendition> = emptyList()
)

/**
 * Hardened XML parser for DASH (.mpd) manifests using standard DocumentBuilderFactory
 * (works identically on Android and JVM tests, with external entities disabled).
 * Detects <ContentProtection> DRM elements and marks protected streams unsupported.
 */
object DashParser {
    fun parse(manifestUrl: String, xmlContent: String): DashManifest {
        var hasDrm = false
        var durationSeconds: Double? = null
        val renditions = mutableListOf<MediaRendition>()
        val baseHttpUrl = manifestUrl.toHttpUrlOrNull()

        runCatching {
            val dbf = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = false
                isExpandEntityReferences = false
                runCatching { setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true) }
                runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
                runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
                runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            }
            val doc = dbf.newDocumentBuilder().parse(InputSource(StringReader(xmlContent)))
            val root = doc.documentElement ?: return@runCatching
            durationSeconds = parseIsoDurationSeconds(root.getAttribute("mediaPresentationDuration"))

            val allNodes = doc.getElementsByTagName("*")
            for (i in 0 until allNodes.length) {
                val el = allNodes.item(i) as? Element ?: continue
                val localName = el.tagName.substringAfterLast(':')
                if (localName == "ContentProtection") {
                    hasDrm = true
                }
            }

            for (i in 0 until allNodes.length) {
                val el = allNodes.item(i) as? Element ?: continue
                val localName = el.tagName.substringAfterLast(':')
                if (localName != "AdaptationSet") continue

                val adaptMime = el.getAttribute("mimeType").takeIf { it.isNotBlank() }
                val adaptContentType = el.getAttribute("contentType").takeIf { it.isNotBlank() }
                val adaptHasDrm = hasChildTag(el, "ContentProtection")

                val children = el.childNodes
                for (j in 0 until children.length) {
                    val rep = children.item(j) as? Element ?: continue
                    if (rep.tagName.substringAfterLast(':') != "Representation") continue

                    val repId = rep.getAttribute("id").takeIf { it.isNotBlank() } ?: "dash_${renditions.size}"
                    val repMime = rep.getAttribute("mimeType").takeIf { it.isNotBlank() } ?: adaptMime
                    val codecs = rep.getAttribute("codecs").takeIf { it.isNotBlank() }
                    val bandwidth = rep.getAttribute("bandwidth").toLongOrNull()
                    val width = rep.getAttribute("width").toIntOrNull()
                    val height = rep.getAttribute("height").toIntOrNull()
                    val repHasDrm = adaptHasDrm || hasDrm || hasChildTag(rep, "ContentProtection")
                    val baseUrlText = firstChildText(rep, "BaseURL")
                    val repUrl = if (!baseUrlText.isNullOrBlank()) {
                        baseHttpUrl?.resolve(baseUrlText)?.toString() ?: baseUrlText
                    } else manifestUrl

                    val isAudio = adaptContentType.equals("audio", ignoreCase = true) ||
                        repMime?.startsWith("audio/", ignoreCase = true) == true
                    val res = if (width != null && height != null) "${width}x${height}" else null
                    val label = buildString {
                        if (isAudio) append("Audio") else if (res != null) append(res) else append("Video")
                        if (bandwidth != null) append(" • ${bandwidth / 1000} kbps")
                        if (codecs != null) append(" • $codecs")
                    }
                    renditions.add(
                        MediaRendition(
                            id = repId,
                            label = label,
                            url = repUrl,
                            bandwidthBps = bandwidth,
                            resolution = res,
                            codecs = codecs,
                            mimeType = repMime,
                            isAudioOnly = isAudio,
                            isDrmProtected = repHasDrm,
                            durationSeconds = durationSeconds
                        )
                    )
                }
            }
        }

        return DashManifest(
            isDrmProtected = hasDrm,
            drmReason = if (hasDrm) "This DASH manifest declares DRM ContentProtection." else null,
            durationSeconds = durationSeconds,
            renditions = renditions.sortedByDescending { if (it.isAudioOnly) -1L else (it.bandwidthBps ?: 0L) }
        )
    }

    private fun hasChildTag(parent: Element, targetLocalName: String): Boolean {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i) as? Element ?: continue
            if (child.tagName.substringAfterLast(':') == targetLocalName) return true
        }
        return false
    }

    private fun firstChildText(parent: Element, targetLocalName: String): String? {
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val child = children.item(i) as? Element ?: continue
            if (child.tagName.substringAfterLast(':') == targetLocalName) {
                return child.textContent?.trim()?.takeIf { it.isNotEmpty() }
            }
        }
        return null
    }

    internal fun parseIsoDurationSeconds(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val regex = Regex("""PT(?:(\d+(?:\.\d+)?)H)?(?:(\d+(?:\.\d+)?)M)?(?:(\d+(?:\.\d+)?)S)?""")
        val m = regex.matchEntire(raw.trim()) ?: return null
        val hours = m.groupValues[1].toDoubleOrNull() ?: 0.0
        val minutes = m.groupValues[2].toDoubleOrNull() ?: 0.0
        val seconds = m.groupValues[3].toDoubleOrNull() ?: 0.0
        return hours * 3600 + minutes * 60 + seconds
    }
}
