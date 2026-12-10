package io.github.pylypenko99.anitube.ui.account

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import io.github.pylypenko99.anitube.data.Session
import io.github.pylypenko99.anitube.data.SessionStore
import io.github.pylypenko99.anitube.data.SiteClient
import io.github.pylypenko99.anitube.data.SiteConstants
import kotlinx.coroutines.launch

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    siteClient: SiteClient,
    sessionStore: SessionStore,
    onSuccess: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var progress by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf(false) }
    var completed by remember { mutableStateOf(false) }
    var webViewUserAgent by remember { mutableStateOf(SiteConstants.USER_AGENT) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    fun checkSession(manual: Boolean) {
        if (checking || completed) return
        val rawCookies = CookieManager.getInstance().getCookie(SiteConstants.BASE)
        val cookies = Session.parseCookieString(rawCookies)
        if (cookies.isEmpty()) {
            if (manual) {
                scope.launch {
                    snackbarHostState.showSnackbar("Cookies не знайдено — увійдіть на сайті")
                }
            }
            return
        }
        checking = true
        scope.launch {
            try {
                val identified = siteClient.identify(cookies, webViewUserAgent)
                if (identified != null) {
                    completed = true
                    sessionStore.save(identified)
                    onSuccess()
                } else if (manual) {
                    snackbarHostState.showSnackbar("Вхід ще не виконано на сайті")
                }
            } catch (e: Exception) {
                if (manual) {
                    snackbarHostState.showSnackbar(e.message ?: "Помилка перевірки сесії")
                }
            } finally {
                checking = false
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Вхід на anitube.in.ua") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Назад")
                    }
                },
                actions = {
                    TextButton(
                        onClick = { checkSession(manual = true) },
                        enabled = !checking,
                    ) {
                        Icon(Icons.Outlined.Check, contentDescription = null)
                        Text("Перевірити")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (progress in 1..99) {
                LinearProgressIndicator(
                    progress = { progress / 100f },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(modifier = Modifier.fillMaxSize()) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            webViewRef = this
                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString = SiteConstants.USER_AGENT
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            webViewUserAgent = SiteConstants.USER_AGENT
                            webChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView?, url: String?) {
                                    super.onPageFinished(view, url)
                                    CookieManager.getInstance().flush()
                                    checkSession(manual = false)
                                }
                            }
                            loadUrl("${SiteConstants.BASE}/")
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
