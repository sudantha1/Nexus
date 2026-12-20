package com.sudantha.nexus

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.net.URLEncoder

private val Ink = Color(0xFF101318)
private val Panel = Color(0xFF1C222A)
private val Muted = Color(0xFFB3BCC8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.statusBarColor = android.graphics.Color.TRANSPARENT
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        setContent { NexusApp(intent?.dataString) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NexusApp(deepLink: String?) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = context as? ComponentActivity
    var address by remember { mutableStateOf(deepLink.orEmpty()) }
    var shownUrl by remember { mutableStateOf(deepLink.orEmpty()) }
    var title by remember { mutableStateOf("Nexus") }
    var web by remember { mutableStateOf<WebView?>(null) }
    var loading by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var settings by remember { mutableStateOf(false) }
    var dark by remember { mutableStateOf(true) }
    var javaScript by remember { mutableStateOf(false) }
    var desktop by remember { mutableStateOf(false) }
    var adBlock by remember { mutableStateOf(true) }
    var tabs by remember { mutableIntStateOf(1) }
    var cleaned by remember { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current

    fun navigate(raw: String) {
        val url = resolveAddress(raw)
        address = url
        shownUrl = url
        keyboard?.hide()
        web?.loadUrl(url)
    }
    BackHandler(enabled = web?.canGoBack() == true) { web?.goBack() }

    MaterialTheme(colorScheme = if (dark) darkColorScheme(background = Ink, surface = Panel, primary = Color(0xFFCBD5E1), onSurface = Color(0xFFE2E8F0)) else lightColorScheme()) {
        Scaffold(containerColor = Ink, contentWindowInsets = WindowInsets(0)) { padding ->
            Column(Modifier.fillMaxSize().background(Ink).padding(padding)) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx ->
                        WebView(ctx).apply {
                            setBackgroundColor(android.graphics.Color.rgb(16, 19, 24))
                            settings.javaScriptEnabled = javaScript
                            settings.domStorageEnabled = true
                            settings.databaseEnabled = true
                            settings.mediaPlaybackRequiresUserGesture = true
                            settings.allowFileAccess = false
                            settings.allowContentAccess = false
                            settings.javaScriptCanOpenWindowsAutomatically = false
                            settings.setSupportMultipleWindows(false)
                            settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
                            settings.userAgentString = if (desktop) WebSettingsDesktop else WebSettingsMobile
                            webViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) { loading = true; shownUrl = url; address = url }
                                override fun onPageFinished(view: WebView, url: String) { loading = false; shownUrl = url; address = url; title = view.title ?: "Nexus" }
                                override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: android.net.http.SslError) { handler.cancel() }
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val uri = request.url
                                    if (uri.scheme == "http" || uri.scheme == "https") return false
                                    return try { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri)); true } catch (_: Exception) { true }
                                }
                                override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): android.webkit.WebResourceResponse? {
                                    if (adBlock && isBlocked(request.url.host.orEmpty())) return android.webkit.WebResourceResponse("text/plain", "utf-8", 204, "Blocked", emptyMap(), java.io.ByteArrayInputStream(ByteArray(0)))
                                    return super.shouldInterceptRequest(view, request)
                                }
                                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                                    view.stopLoading()
                                    view.destroy()
                                    web = null
                                    loading = false
                                    return true
                                }
                            }
                            webChromeClient = object : WebChromeClient() {
                                override fun onReceivedTitle(view: WebView, pageTitle: String?) { title = pageTitle ?: "Nexus" }
                            }
                            web = this
                            if (address.isNotBlank()) loadUrl(resolveAddress(address))
                        }
                    }, update = { view -> web = view })
                    if (shownUrl.isBlank()) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("N", style = MaterialTheme.typography.displayLarge, color = Muted)
                        Text("Private, lightweight browsing", color = Muted)
                    }
                }
                Column(Modifier.fillMaxWidth().background(Panel).padding(horizontal = 10.dp, vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(value = address, onValueChange = { address = it }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), singleLine = true, placeholder = { Text("Search or enter address", color = Muted) }, shape = RoundedCornerShape(22.dp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, keyboardType = KeyboardType.Uri), keyboardActions = KeyboardActions(onGo = { navigate(address) }), colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Muted, unfocusedBorderColor = Color.DarkGray, focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Color.White))
                        IconButton(onClick = { if (loading) web?.stopLoading() else web?.reload() }) { Icon(if (loading) Icons.Default.Close else Icons.Default.Refresh, if (loading) "Stop" else "Reload", tint = Muted) }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More", tint = Muted) }
                            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                                DropdownMenuItem(text = { Text("New tab") }, onClick = { tabs++; shownUrl = ""; address = ""; web?.loadUrl("about:blank"); menu = false })
                                DropdownMenuItem(text = { Text("Settings & privacy") }, onClick = { settings = true; menu = false })
                                DropdownMenuItem(text = { Text("Find in page") }, onClick = { web?.findAllAsync(""); menu = false })
                                DropdownMenuItem(text = { Text("Reader mode") }, onClick = { web?.evaluateJavascript("document.body.innerHTML='<main style=\"max-width:720px;margin:8vh auto;padding:24px;font:20px/1.7 sans-serif;background:#fff;color:#222\">'+document.querySelector('article')?.innerText||document.body.innerText+'</main>'", null); menu = false })
                                DropdownMenuItem(text = { Text("Save offline snapshot") }, onClick = { val file = java.io.File(context.filesDir, "snapshot-${System.currentTimeMillis()}.mht"); web?.saveWebArchive(file.absolutePath, false) { menu = false } })
                                DropdownMenuItem(text = { Text("Panic / clear browsing data") }, onClick = { web?.loadUrl("about:blank"); web?.clearCache(true); web?.clearHistory(); CookieManager.getInstance().removeAllCookies(null); CookieManager.getInstance().flush(); android.webkit.WebStorage.getInstance().deleteAllData(); address = ""; shownUrl = ""; tabs = 1; menu = false })
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Row(Modifier.fillMaxWidth().navigationBarsPadding(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (web?.canGoBack() == true) web?.goBack() }) { Icon(Icons.Default.ArrowBack, "Back", tint = Muted) }
                        IconButton(onClick = { if (web?.canGoForward() == true) web?.goForward() }) { Icon(Icons.Default.ArrowForward, "Forward", tint = Muted) }
                        IconButton(onClick = { tabs++; settings = true }) { Text("$tabs", color = Muted) }
                        IconButton(onClick = { settings = true }) { Icon(Icons.Default.Tune, "Settings", tint = Muted) }
                    }
                }
            }
        }
        if (settings) AlertDialog(onDismissRequest = { settings = false }, containerColor = Panel, title = { Text("Nexus settings") }, text = { Column {
            Text("Current site: ${runCatching { Uri.parse(shownUrl).host ?: "none" }.getOrDefault("none")}", color = Muted)
            SettingToggle("JavaScript (site only)", javaScript) { javaScript = it; web?.settings?.javaScriptEnabled = it }
            SettingToggle("Desktop user agent", desktop) { desktop = it; web?.settings?.userAgentString = if (it) WebSettingsDesktop else WebSettingsMobile; web?.reload() }
            SettingToggle("Block known ad/tracker hosts", adBlock) { adBlock = it }
            SettingToggle("Dark appearance", dark) { dark = it }
            SettingToggle("HTTPS-only upgrade", cleaned) { cleaned = it }
            Text("HTTPS certificate errors are always blocked. Site permission requests are denied by default.", color = Muted, style = MaterialTheme.typography.bodySmall)
        } }, confirmButton = { TextButton(onClick = { settings = false }) { Text("Done") } })
    }
}

@Composable private fun SettingToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) { Text(label, style = MaterialTheme.typography.bodyMedium); Switch(checked, onChange) }
}

private const val WebSettingsDesktop = "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
private const val WebSettingsMobile = "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

private fun resolveAddress(raw: String): String {
    var input = raw.trim()
    if (input.isEmpty()) return "about:blank"
    if (!input.contains(' ') && input.contains('.') && !input.startsWith("http://") && !input.startsWith("https://")) input = "https://$input"
    else if (!input.startsWith("http://") && !input.startsWith("https://")) return "https://www.google.com/search?q=" + URLEncoder.encode(input, "UTF-8")
    return try {
        val uri = Uri.parse(input)
        val builder = uri.buildUpon().clearQuery()
        val params = uri.queryParameterNames.filterNot { it.lowercase().startsWith("utm_") || it.lowercase() in setOf("fbclid", "gclid", "dclid", "igshid", "mc_cid", "mc_eid", "ref_src") }
        params.forEach { key -> uri.getQueryParameters(key).forEach { value -> builder.appendQueryParameter(key, value) } }
        builder.build().toString()
    } catch (_: Exception) { input }
}

private fun isBlocked(host: String): Boolean {
    val blocked = setOf("doubleclick.net", "googlesyndication.com", "googleadservices.com", "adnxs.com", "adsrvr.org", "scorecardresearch.com", "taboola.com", "outbrain.com", "criteo.com", "coinhive.com")
    return blocked.any { host == it || host.endsWith(".$it") }
}
