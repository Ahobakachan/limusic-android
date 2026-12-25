package com.simohypers.limusic.ui.metadata

import android.net.Uri
import android.util.Base64
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import limusic.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection

private const val MAX_IMAGE_BYTES = 8 * 1024 * 1024

// Fixed CDN origins only. No credentials, non-HTTPS URLs, arbitrary site downloads,
// or redirects (which could target a private service). TLS uses normal platform validation.
private fun allowedImageHost(host: String) =
    host in setOf("i.ytimg.com", "yt3.ggpht.com", "yt3.googleusercontent.com", "lh3.googleusercontent.com",
        "lh4.googleusercontent.com", "lh5.googleusercontent.com", "lh6.googleusercontent.com") ||
        host.matches(Regex("encrypted-tbn[0-9]+\\.gstatic\\.com"))

internal actual suspend fun downloadMetadataCover(url: String): String? = withContext(Dispatchers.IO) {
    try {
        val bytes = if (url.startsWith("data:image/")) {
            require(url.length < MAX_IMAGE_BYTES * 2 && url.substringBefore(',') in setOf("data:image/jpeg;base64", "data:image/png;base64", "data:image/webp;base64", "data:image/gif;base64"))
            Base64.decode(url.substringAfter(','), Base64.DEFAULT).also { require(it.size <= MAX_IMAGE_BYTES) }
        } else {
            val parsed = URL(url)
            require(parsed.protocol == "https" && parsed.userInfo == null && (parsed.port == -1 || parsed.port == 443) &&
                allowedImageHost(parsed.host.lowercase()))
            val connection = parsed.openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 12_000
                connection.readTimeout = 12_000
                connection.useCaches = false
                connection.setRequestProperty("Accept", "image/*")
                require(connection.responseCode == 200 && connection.contentLengthLong <= MAX_IMAGE_BYTES)
                connection.inputStream.use { input ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    val deadline = android.os.SystemClock.elapsedRealtime() + 30_000
                    while (true) {
                        require(android.os.SystemClock.elapsedRealtime() < deadline)
                        val count = input.read(buffer)
                        if (count < 0) break
                        require(out.size() + count <= MAX_IMAGE_BYTES)
                        out.write(buffer, 0, count)
                    }
                    out.toByteArray()
                }
            } finally { connection.disconnect() }
        }
        encodeMetadataCover { bytes.inputStream() }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { null }
}

@Composable
actual fun MetadataGoogleCoverPicker(query: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val callback by rememberUpdatedState(onSelect)
    var text by remember { mutableStateOf(query) }
    var view by remember { mutableStateOf<WebView?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun searchUrl() = Uri.parse("https://www.google.com/search").buildUpon()
        .appendQueryParameter("tbm", "isch").appendQueryParameter("q", text).build().toString()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.metadata_cover_google)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(Res.string.metadata_cover_search)) })
                TextButton(enabled = text.isNotBlank() && !busy, onClick = { view?.loadUrl(searchUrl()) }) {
                    Text(stringResource(Res.string.metadata_cover_search))
                }
                Text(stringResource(Res.string.metadata_cover_google_hint), style = MaterialTheme.typography.bodySmall)
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (failed) Text(stringResource(Res.string.metadata_cover_error), color = MaterialTheme.colorScheme.error)
                AndroidView(
                    modifier = Modifier.fillMaxWidth().height(330.dp),
                    factory = { context ->
                        WebView(context).apply {
                            settings.javaScriptEnabled = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.domStorageEnabled = false
                            settings.setSupportMultipleWindows(false)
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val uri = request.url
                                    return uri.scheme != "https" || (request.isForMainFrame &&
                                        (uri.host !in setOf("www.google.com", "consent.google.com") || uri.port !in setOf(-1, 443)))
                                }
                            }
                            setOnLongClickListener {
                                if (busy) return@setOnLongClickListener true
                                val result = hitTestResult
                                val url = result.extra
                                if (result.type != WebView.HitTestResult.IMAGE_TYPE &&
                                    result.type != WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE || url == null) return@setOnLongClickListener false
                                busy = true; failed = false
                                scope.launch {
                                    try {
                                        val jpeg = downloadMetadataCover(url)
                                        if (jpeg == null) failed = true else callback(jpeg)
                                    } finally { busy = false }
                                }
                                true
                            }
                            view = this
                            loadUrl(searchUrl())
                        }
                    },
                    onRelease = { web -> web.stopLoading(); web.destroy(); view = null },
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.metadata_edit_cancel)) } },
    )
}
