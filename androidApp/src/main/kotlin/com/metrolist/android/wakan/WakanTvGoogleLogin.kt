/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.app.Activity
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Process
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import com.metrolist.android.ui.screens.LoginNavigationAction
import com.metrolist.android.ui.screens.awaitLoginAuthData
import com.metrolist.android.ui.screens.configureForLogin
import com.metrolist.android.ui.screens.loginNavigationAction
import com.metrolist.shared.auth.hasSupportedYouTubeAuthCookie
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.complete_sign_in
import com.metrolist.shared.generated.resources.wakan_link_google_connect
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.wakan.link.WakanTvLinkGoogle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jetbrains.compose.resources.stringResource
import java.io.File

/** The sign-in page's own WebView storage, apart from the app's: named in its folders on the phone. */
private const val STORAGE_SUFFIX = "wakan-tvlogin"

/** The process the sign-in page runs in, as the manifest names it. */
private const val PROCESS_SUFFIX = "tvlogin"

private const val EXTRA_COOKIE = "cookie"
private const val EXTRA_VISITOR_DATA = "visitorData"
private const val EXTRA_DATASYNC_ID = "dataSyncId"
private const val EXTRA_AUTH_USER = "authUser"

/**
 * A Google account for the TV, signed in on the phone. The sign-in page runs in a process of its own with
 * its own WebView storage, so the phone's own sign-in is neither seen nor touched; that storage is emptied
 * as soon as the account is read, and the account itself only travels back in memory.
 */
class WakanTvGoogleLoginActivity : ComponentActivity() {
    private var webView: WebView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        // Its cookies live in their own folder: set by App as this process starts (STORAGE_SUFFIX), once only.
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                SignInPage(
                    onWebView = { webView = it },
                    onSignedIn = { google ->
                        setResult(
                            Activity.RESULT_OK,
                            Intent()
                                .putExtra(EXTRA_COOKIE, google.cookie)
                                .putExtra(EXTRA_VISITOR_DATA, google.visitorData)
                                .putExtra(EXTRA_DATASYNC_ID, google.dataSyncId)
                                .putExtra(EXTRA_AUTH_USER, google.authUser),
                        )
                        finish()
                    },
                    onCancel = ::finish,
                )
            }
        }
    }

    override fun onDestroy() {
        webView?.apply {
            stopLoading()
            clearHistory()
            clearCache(true)
            clearFormData()
            destroy()
        }
        webView = null
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        WebStorage.getInstance().deleteAllData()
        super.onDestroy()
        // Nothing of the account stays in memory either: this process exists only for the sign-in.
        if (isFinishing) Process.killProcess(Process.myPid())
    }
}

/** Opens the sign-in page; gives the account read from it, or null when the user went back. */
class WakanTvGoogleLoginContract : ActivityResultContract<Unit, WakanTvLinkGoogle?>() {
    override fun createIntent(
        context: Context,
        input: Unit,
    ) = Intent(context, WakanTvGoogleLoginActivity::class.java)

    override fun parseResult(
        resultCode: Int,
        intent: Intent?,
    ): WakanTvLinkGoogle? {
        if (resultCode != Activity.RESULT_OK || intent == null) return null
        val cookie = intent.getStringExtra(EXTRA_COOKIE)?.takeIf(::hasSupportedYouTubeAuthCookie) ?: return null
        return WakanTvLinkGoogle(
            cookie = cookie,
            visitorData = intent.getStringExtra(EXTRA_VISITOR_DATA).orEmpty(),
            dataSyncId = intent.getStringExtra(EXTRA_DATASYNC_ID).orEmpty(),
            authUser = intent.getStringExtra(EXTRA_AUTH_USER).orEmpty(),
        )
    }
}

/** Where a separate WebView storage exists: from Android 9. Before, the page would share the app's cookies. */
val canSignInForTv: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P

/** Ends the sign-in page's process if it still runs, then removes what its WebView left in its folders. */
fun wipeTvGoogleLoginStorage(
    context: Context,
    endPage: Boolean = true,
) {
    // Same app, same user: the page's process can be ended from here, so it writes nothing after the wipe.
    // Not just before opening the page: it would then open in the process being ended and vanish.
    if (endPage) {
        context
            .getSystemService(ActivityManager::class.java)
            ?.runningAppProcesses
            ?.filter { it.processName == context.packageName + ":" + PROCESS_SUFFIX }
            ?.forEach { Process.killProcess(it.pid) }
    }
    listOfNotNull(context.dataDir, context.cacheDir)
        .flatMap { root -> root.listFiles().orEmpty().toList() + root.resolve("WebView").listFiles().orEmpty().toList() }
        .filter { STORAGE_SUFFIX in it.name }
        .forEach(File::deleteRecursively)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SignInPage(
    onWebView: (WebView) -> Unit,
    onSignedIn: (WakanTvLinkGoogle) -> Unit,
    onCancel: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(true) }
    var onYouTubeMusic by remember { mutableStateOf(false) }
    var view by remember { mutableStateOf<WebView?>(null) }
    var reading by remember { mutableStateOf(false) }
    BackHandler {
        val web = view
        if (web != null && web.canGoBack()) web.goBack() else onCancel()
    }

    // As the app's own sign-in reads it, once Google has sent the page on to YouTube Music.
    fun read(web: WebView) {
        val cookie = CookieManager.getInstance().getCookie("https://music.youtube.com")
        if (reading || cookie == null || !hasSupportedYouTubeAuthCookie(cookie)) return
        reading = true

        fun config(key: String): Deferred<String?> {
            val result = CompletableDeferred<String?>()
            web.evaluateJavascript(
                "window.location.origin === 'https://music.youtube.com' && window.yt && window.yt.config_ ? window.yt.config_.$key : null",
            ) { value ->
                result.complete(runCatching { (Json.parseToJsonElement(value) as? JsonPrimitive)?.contentOrNull }.getOrNull())
            }
            return result
        }
        scope.launch {
            val data = awaitLoginAuthData(cookie, config("VISITOR_DATA"), config("DATASYNC_ID"), config("SESSION_INDEX"))
            reading = false
            if (data != null) onSignedIn(WakanTvLinkGoogle(data.cookie, data.visitorData, data.dataSyncId, data.authUser))
        }
    }

    Scaffold(
        modifier = Modifier.safeDrawingPadding(),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(Res.string.wakan_link_google_connect), maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onCancel) {
                        Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(Res.string.back))
                    }
                },
                actions = {
                    // YouTube Music may open without a full page load: the user can then finish by hand.
                    if (onYouTubeMusic) {
                        TextButton(onClick = { view?.let(::read) }, enabled = !reading) {
                            Text(stringResource(Res.string.complete_sign_in))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        settings.configureForLogin(WebSettings.getDefaultUserAgent(context))
                        // No second window here: Google's pages open in this one.
                        settings.setSupportMultipleWindows(false)
                        webViewClient =
                            object : WebViewClient() {
                                override fun onPageFinished(
                                    web: WebView,
                                    url: String?,
                                ) {
                                    loading = false
                                    val uri = url?.toUri()
                                    onYouTubeMusic = uri?.scheme == "https" && uri.host == "music.youtube.com"
                                    if (onYouTubeMusic) read(web)
                                }

                                override fun shouldOverrideUrlLoading(
                                    web: WebView,
                                    request: WebResourceRequest,
                                ): Boolean {
                                    if (!request.isForMainFrame) return false
                                    return loginNavigationAction(request.url.toString(), isPopup = false) !=
                                        LoginNavigationAction.LOAD_IN_CURRENT_WEBVIEW
                                }
                            }
                        view = this
                        onWebView(this)
                        loadUrl("https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com")
                    }
                },
            )
            if (loading) LinearProgressIndicator(Modifier.align(Alignment.TopCenter))
        }
    }
}
