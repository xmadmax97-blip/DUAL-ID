package com.example.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import com.example.audio.DualMicAudioEngine
import com.example.extensions.ExtensionManager
import com.example.model.BrowserDeckState
import com.example.model.DeckId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Owns a single persistent WebView instance for one deck (A or B) so that
 * switching tabs, layouts, or extension drawers never interrupts audio playback
 * or microphone streaming.
 */
class DeckWebViewController(
    context: Context,
    val deckId: DeckId,
    private val audioEngine: DualMicAudioEngine,
    private val extensionManager: ExtensionManager
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow(BrowserDeckState(deckId = deckId))
    val state: StateFlow<BrowserDeckState> = _state.asStateFlow()

    private val mobileUserAgent =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
    private val desktopUserAgent =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"

    @Volatile
    private var isDestroyed = false

    val webView: WebView = createConfiguredWebView(context)

    init {
        audioEngine.setPcmListener(deckId) { base64Pcm, sampleRate ->
            if (!isDestroyed && !_state.value.showStartPage && _state.value.currentUrl.isNotBlank()) {
                webView.evaluateJavascript(
                    "if(window.__ddPushPcm){window.__ddPushPcm('$base64Pcm',$sampleRate);}",
                    null
                )
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createConfiguredWebView(context: Context): WebView {
        return WebView(context).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(android.graphics.Color.parseColor("#0B0E14"))
            setLayerType(android.view.View.LAYER_TYPE_HARDWARE, null)

            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                cacheMode = WebSettings.LOAD_DEFAULT
                mediaPlaybackRequiresUserGesture = false
                loadWithOverviewMode = true
                useWideViewPort = true
                builtInZoomControls = true
                displayZoomControls = false
                setSupportZoom(true)
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                allowFileAccess = false
                allowContentAccess = true
                javaScriptCanOpenWindowsAutomatically = false
                userAgentString = mobileUserAgent
                offscreenPreRaster = true
            }

            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            addJavascriptInterface(object {
                @JavascriptInterface
                fun onWebMicRequested(active: Boolean) {
                    mainHandler.post {
                        audioEngine.setWebMicActive(deckId, active)
                    }
                }
            }, "DualDeckBridge")

            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val reqUrl = request?.url?.toString() ?: return null
                    return extensionManager.interceptExtensionResource(deckId, reqUrl)
                        ?: super.shouldInterceptRequest(view, request)
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    super.onPageStarted(view, url, favicon)
                    val safeUrl = url.orEmpty()
                    _state.update {
                        it.copy(
                            currentUrl = safeUrl,
                            addressInput = safeUrl,
                            isLoading = true,
                            isSecure = safeUrl.startsWith("https://"),
                            showStartPage = false,
                            canGoBack = view?.canGoBack() ?: false,
                            canGoForward = view?.canGoForward() ?: false
                        )
                    }
                    view?.let { wv ->
                        injectAudioShim(wv)
                        injectExtensions(wv, safeUrl, phase = "document_start")
                    }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    val safeUrl = url.orEmpty()
                    view?.let { wv ->
                        injectAudioShim(wv)
                        val count = injectExtensions(wv, safeUrl, phase = "document_end")
                        _state.update {
                            it.copy(
                                currentUrl = safeUrl,
                                addressInput = safeUrl,
                                pageTitle = wv.title?.takeIf { t -> t.isNotBlank() } ?: safeUrl,
                                isLoading = false,
                                progress = 100,
                                injectedExtCount = count,
                                isSecure = safeUrl.startsWith("https://"),
                                canGoBack = wv.canGoBack(),
                                canGoForward = wv.canGoForward()
                            )
                        }
                    }
                }
            }

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    _state.update {
                        it.copy(
                            progress = newProgress,
                            isLoading = newProgress < 100
                        )
                    }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    if (!title.isNullOrBlank()) {
                        _state.update { it.copy(pageTitle = title) }
                    }
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                    if (request == null) return
                    val requested = request.resources ?: emptyArray()
                    val allowAudio = requested.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                    if (allowAudio && audioEngine.checkPermission()) {
                        request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                    } else {
                        super.onPermissionRequest(request)
                    }
                }
            }
        }
    }

    private fun injectAudioShim(wv: WebView) {
        val bus = if (deckId == DeckId.A) audioEngine.busA.value else audioEngine.busB.value
        val script = WebAudioAndMicShim.buildShimScript(
            deckId = deckId,
            outputVolume = bus.outputVolume,
            outputMuted = bus.outputMuted
        )
        wv.evaluateJavascript(script, null)
    }

    private fun injectExtensions(wv: WebView, url: String, phase: String): Int {
        val (count, payload) = extensionManager.buildInjectionPayload(deckId, url, phase)
        if (payload.isNotBlank()) {
            wv.evaluateJavascript(payload, null)
        }
        return count
    }

    fun applyOutputVolume(volume: Float, muted: Boolean) {
        if (isDestroyed) return
        val effective = if (muted) 0f else volume.coerceIn(0f, 2f)
        mainHandler.post {
            if (!isDestroyed) {
                webView.evaluateJavascript(
                    "if(window.__ddSetOutputVolume){window.__ddSetOutputVolume($effective);}",
                    null
                )
            }
        }
    }

    fun loadUrl(rawInput: String) {
        val normalized = normalizeUrl(rawInput)
        if (normalized.isBlank()) return
        _state.update {
            it.copy(
                addressInput = normalized,
                currentUrl = normalized,
                showStartPage = false,
                isLoading = true
            )
        }
        webView.loadUrl(normalized)
    }

    fun updateAddressInput(text: String) {
        _state.update { it.copy(addressInput = text) }
    }

    fun goHome() {
        webView.stopLoading()
        _state.update {
            it.copy(
                showStartPage = true,
                isLoading = false,
                addressInput = "",
                pageTitle = "${deckId.displayName} Start"
            )
        }
    }

    fun goBack() {
        if (webView.canGoBack()) {
            webView.goBack()
        } else {
            goHome()
        }
    }

    fun goForward() {
        if (webView.canGoForward()) {
            webView.goForward()
        }
    }

    fun reload() {
        if (!_state.value.showStartPage && _state.value.currentUrl.isNotBlank()) {
            webView.reload()
        }
    }

    fun toggleDesktopMode() {
        val next = !_state.value.isDesktopMode
        webView.settings.userAgentString = if (next) desktopUserAgent else mobileUserAgent
        webView.settings.useWideViewPort = true
        webView.settings.loadWithOverviewMode = true
        _state.update { it.copy(isDesktopMode = next) }
        if (!_state.value.showStartPage && _state.value.currentUrl.isNotBlank()) {
            webView.reload()
        }
    }

    fun reinjectActiveExtensions() {
        val url = _state.value.currentUrl
        if (url.isNotBlank() && !_state.value.showStartPage) {
            webView.reload()
        }
    }

    fun destroy() {
        isDestroyed = true
        audioEngine.setPcmListener(deckId, null)
        (webView.parent as? ViewGroup)?.removeView(webView)
        webView.stopLoading()
        webView.destroy()
    }

    companion object {
        fun normalizeUrl(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""
            if (trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
            ) {
                return trimmed
            }
            if (trimmed.contains(' ') || !trimmed.contains('.')) {
                val encoded = android.net.Uri.encode(trimmed)
                return "https://www.google.com/search?q=$encoded"
            }
            return "https://$trimmed"
        }
    }
}
