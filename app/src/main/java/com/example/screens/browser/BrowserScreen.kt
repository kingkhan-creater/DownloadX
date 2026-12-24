package com.example.screens.browser

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.R
import com.example.browser.BrowserDownloadListener
import com.example.browser.BrowserMediaDetector
import com.example.browser.BrowserSecurityConfig
import com.example.browser.DetectedBrowserMedia
import com.example.components.DownloadConfirmationSheet
import com.example.security.Redaction
import com.example.security.RequestSessionHeaders
import com.example.ui.theme.MetricTextStyle
import com.example.ui.theme.StatusSuccess
import com.example.ui.theme.appString

private data class PendingBrowserDownload(
    val url: String,
    val fileName: String,
    val mimeType: String?,
    val contentLength: Long?
)

@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BrowserScreen(
    initialUrl: String,
    onVisitRecorded: (url: String, title: String) -> Unit,
    onConfirmDownload: (
        url: String,
        fileName: String,
        mimeType: String?,
        contentLength: Long?,
        sessionHeaders: RequestSessionHeaders?
    ) -> Unit,
    onAnalyzeUrl: (String) -> Unit,
    onClearHistory: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var addressText by remember { mutableStateOf(initialUrl) }
    var currentUrl by remember { mutableStateOf(initialUrl) }
    var pageProgress by remember { mutableIntStateOf(0) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var pendingDownload by remember { mutableStateOf<PendingBrowserDownload?>(null) }
    var showDetectedSheet by remember { mutableStateOf(false) }
    val detectedMedia = remember { mutableStateListOf<DetectedBrowserMedia>() }
    val seenKeys = remember { mutableSetOf<String>() }

    fun resetDetectionsForNewPage() {
        detectedMedia.clear()
        seenKeys.clear()
    }

    LaunchedEffect(initialUrl) {
        if (initialUrl.isNotBlank() && initialUrl != currentUrl) {
            resetDetectionsForNewPage()
            addressText = initialUrl
            currentUrl = initialUrl
            webViewRef?.loadUrl(initialUrl)
        }
    }

    fun navigateToInput(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val target = when {
            trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true) -> trimmed
            trimmed.contains('.') && !trimmed.contains(' ') -> "https://$trimmed"
            else -> "https://duckduckgo.com/?q=${Uri.encode(trimmed)}"
        }
        resetDetectionsForNewPage()
        addressText = target
        currentUrl = target
        webViewRef?.loadUrl(target)
    }

    val isSecure = currentUrl.startsWith("https://", ignoreCase = true)

    Column(modifier = modifier.fillMaxSize()) {
        // Address bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = addressText,
                        onValueChange = { addressText = it },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("browser_address_field"),
                        placeholder = { Text(appString(R.string.browser_url_hint)) },
                        leadingIcon = {
                            Icon(
                                imageVector = if (isSecure) Icons.Filled.Lock else Icons.Filled.Public,
                                contentDescription = if (isSecure) appString(R.string.browser_secure_connection) else "HTTP",
                                tint = if (isSecure) StatusSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go
                        ),
                        keyboardActions = KeyboardActions(onGo = { navigateToInput(addressText) })
                    )
                    IconButton(
                        onClick = { webViewRef?.reload() },
                        modifier = Modifier.testTag("browser_refresh_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                }
                if (pageProgress in 1..99) {
                    LinearProgressIndicator(
                        progress = { pageProgress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                    )
                }
            }
        }

        // WebView + floating passive media detection button
        Box(modifier = Modifier.weight(1f)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        BrowserSecurityConfig.apply(this)
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                if (!url.isNullOrBlank()) {
                                    currentUrl = url
                                    addressText = url
                                    onVisitRecorded(url, view?.title.orEmpty())
                                }
                            }

                            // Passively observe ordinary requests made by the page (no blocking/modifying/JS injection).
                            override fun shouldInterceptRequest(
                                view: WebView?,
                                request: WebResourceRequest?
                            ): WebResourceResponse? {
                                val reqUrl = request?.url?.toString()
                                val accept = request?.requestHeaders?.entries
                                    ?.firstOrNull { it.key.equals("Accept", ignoreCase = true) }
                                    ?.value
                                val detected = BrowserMediaDetector.inspectRequestUrl(reqUrl, accept)
                                if (detected != null) {
                                    val key = Redaction.stripQuery(detected.url)
                                    mainHandler.post {
                                        if (seenKeys.add(key) && detectedMedia.size < 40) {
                                            detectedMedia.add(0, detected)
                                        }
                                    }
                                }
                                return null
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                pageProgress = newProgress
                            }
                        }
                        setDownloadListener(
                            BrowserDownloadListener { url, suggestedName, mimeType, contentLength ->
                                pendingDownload = PendingBrowserDownload(
                                    url = url,
                                    fileName = suggestedName ?: "download.bin",
                                    mimeType = mimeType,
                                    contentLength = contentLength
                                )
                            }
                        )
                        loadUrl(initialUrl)
                        webViewRef = this
                    }
                }
            )

            // Passive media detection floating badge (appears only when real media/file requests are observed)
            androidx.compose.animation.AnimatedVisibility(
                visible = detectedMedia.isNotEmpty(),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(16.dp)
            ) {
                ExtendedFloatingActionButton(
                    onClick = { showDetectedSheet = true },
                    icon = { Icon(Icons.Filled.Download, contentDescription = null) },
                    text = {
                        Text("${appString(R.string.browser_detected_badge)} (${detectedMedia.size})")
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("browser_detected_fab")
                )
            }
        }

        // Bottom browser toolbar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { if (webViewRef?.canGoBack() == true) webViewRef?.goBack() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                IconButton(onClick = { if (webViewRef?.canGoForward() == true) webViewRef?.goForward() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Forward")
                }
                IconButton(onClick = { navigateToInput("https://developer.android.com") }) {
                    Icon(Icons.Filled.Home, contentDescription = "Browser Home")
                }
                IconButton(onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)))
                    }
                }) {
                    Icon(Icons.Filled.OpenInBrowser, contentDescription = appString(R.string.action_open_browser))
                }
                IconButton(onClick = {
                    BrowserSecurityConfig.clearBrowsingData(webViewRef)
                    resetDetectionsForNewPage()
                    onClearHistory()
                }) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = appString(R.string.browser_clear_data))
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.stopLoading()
            webViewRef?.destroy()
            webViewRef = null
        }
    }

    if (showDetectedSheet) {
        ModalBottomSheet(
            onDismissRequest = { showDetectedSheet = false },
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${appString(R.string.browser_detected_title)} (${detectedMedia.size})",
                        style = MaterialTheme.typography.titleLarge
                    )
                    OutlinedButton(
                        onClick = {
                            resetDetectionsForNewPage()
                            showDetectedSheet = false
                        }
                    ) {
                        Text(appString(R.string.action_clear))
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = appString(R.string.browser_detected_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.heightIn(max = 360.dp)
                ) {
                    items(detectedMedia, key = { it.url }) { item ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = item.fileName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${item.kindLabel} • ${item.host}",
                                    style = MetricTextStyle,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            showDetectedSheet = false
                                            onAnalyzeUrl(item.url)
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Text(appString(R.string.action_details))
                                    }
                                    Button(
                                        onClick = {
                                            showDetectedSheet = false
                                            val cookie = runCatching { CookieManager.getInstance().getCookie(item.url) }.getOrNull()
                                            val referer = currentUrl.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                                            onConfirmDownload(
                                                item.url,
                                                item.fileName,
                                                item.mimeType,
                                                null,
                                                RequestSessionHeaders(referer = referer, cookie = cookie)
                                            )
                                        },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(appString(R.string.action_download))
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }

    pendingDownload?.let { dl ->
        DownloadConfirmationSheet(
            fileName = dl.fileName,
            url = dl.url,
            mimeType = dl.mimeType,
            contentLength = dl.contentLength,
            onConfirm = {
                val cookie = runCatching { CookieManager.getInstance().getCookie(dl.url) }.getOrNull()
                val referer = currentUrl.takeIf { it.startsWith("http://", true) || it.startsWith("https://", true) }
                onConfirmDownload(
                    dl.url,
                    dl.fileName,
                    dl.mimeType,
                    dl.contentLength,
                    RequestSessionHeaders(referer = referer, cookie = cookie)
                )
                pendingDownload = null
            },
            onAnalyzeFirst = {
                val target = dl.url
                pendingDownload = null
                onAnalyzeUrl(target)
            },
            onDismiss = { pendingDownload = null }
        )
    }
}
