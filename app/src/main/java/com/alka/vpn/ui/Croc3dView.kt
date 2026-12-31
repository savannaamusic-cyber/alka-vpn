package com.alka.vpn.ui

import android.annotation.SuppressLint
import android.graphics.Color as AndroidColor
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.alka.vpn.R
import com.alka.vpn.engine.EngineState

private fun jsState(state: EngineState): String = when (state) {
    is EngineState.Connected -> "connected"
    EngineState.Connecting -> "connecting"
    EngineState.Disconnecting -> "disconnecting"
    else -> "idle"
}

/**
 * 3D crocodile (Three.js, fully offline from assets/croc3d/).
 * Falls back to the mascot PNG if the WebView fails to load.
 * Rendering pauses when the lifecycle is not RESUMED.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun Croc3dView(state: EngineState, animationsEnabled: Boolean, modifier: Modifier = Modifier) {
    var failed by remember { mutableStateOf(false) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var pageReady by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current

    if (failed) {
        Image(
            painter = painterResource(R.drawable.alka_connected),
            contentDescription = "تمساح ALKANG",
            contentScale = ContentScale.Fit,
            modifier = modifier
        )
        return
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            val wv = webView ?: return@LifecycleEventObserver
            when (event) {
                Lifecycle.Event.ON_PAUSE -> wv.evaluateJavascript("window.setPaused && window.setPaused(true)", null)
                Lifecycle.Event.ON_RESUME -> wv.evaluateJavascript("window.setPaused && window.setPaused(false)", null)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            webView?.apply {
                evaluateJavascript("window.setPaused && window.setPaused(true)", null)
                stopLoading()
                destroy()
            }
            webView = null
        }
    }

    LaunchedEffect(state, pageReady, animationsEnabled) {
        val wv = webView ?: return@LaunchedEffect
        if (!pageReady) return@LaunchedEffect
        wv.evaluateJavascript("window.setState && window.setState('${jsState(state)}')", null)
        wv.evaluateJavascript(
            "window.setPaused && window.setPaused(${if (animationsEnabled) "false" else "true"})", null
        )
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                setBackgroundColor(AndroidColor.TRANSPARENT)
                isVerticalScrollBarEnabled = false
                isHorizontalScrollBarEnabled = false
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = false
                settings.allowFileAccess = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, url: String?) {
                        pageReady = true
                        view?.evaluateJavascript(
                            "window.setState && window.setState('${jsState(state)}')", null
                        )
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onReceivedError(
                        view: WebView?, errorCode: Int, description: String?, failingUrl: String?
                    ) {
                        failed = true
                    }
                }
                webView = this
                loadUrl("file:///android_asset/croc3d/croc.html")
            }
        }
    )
}
