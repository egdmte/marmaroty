package com.avtgelt.marmaroty.ui.auth

import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.ProgressBar
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import com.avtgelt.marmaroty.R
import com.avtgelt.marmaroty.util.applyTopSystemBarPadding
import com.avtgelt.marmaroty.data.AvarIdRepository
import com.avtgelt.marmaroty.data.EmergencyContactRepository
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

/**
 * Do not use hotlinks while handling login.
 * This is not a hotlink algorithm.
 *
 * Using this SDK means you read our Privacy Policy and Terms of Service
 * and you agree to it. Using our SDK for malicious purposes will result with
 * your Avar account's termination. You need a valid Avar ID dev token to make
 * this work, which is connected to your Avar account.
 *
 * Do not leave users' Avar ID tokens in your app or server logs. This is a security risk.
 * Users consent to YOUR application, and therefore, you are responsible for the data
 * you store using Marmarotay information (such as a Marmarotay addon).
 *
 * You need to share your application with us before you share this application
 * in Play Store, App Store or other services (such as FDroid), or your app will
 * be blacklisted from all Avar endpoints.
 *
 * Your application must explicitly tell which data is collected, how they are stored and
 * what protection laws or encyrption mechanics (such as E2E) are used. Your users must
 * explicitly agree to your reasoning by taking a second action (such as writing I AGREE, or
 * take a word from your sentence, write it down and allow a pop-up warning.)
 *
 * Tell users which countries your data will be stored (third-party services), if this
 * is your own server (if it is a VDS, tell which service gave this VDS), and what data
 * protections apply in those countries. Tell them what permissions are used, for what reason
 * and make sure they have an easy-to-understand, easy-to-reach and easy-to-progress delete
 * button. You cannot use dark pattern or other ways to make sure a user doesn't give up
 * or change their mind from deleting the data. (You will delete the data on your servers,
 * not what Avar stores)
 *
 * Have a valid Privacy Policy ready.
 */
class WebLoginActivity : AppCompatActivity() {

    private val avarIdRepo by lazy { AvarIdRepository(applicationContext) }

    companion object {
        private const val LOGIN_URL = "https://avartech.net/marmarotay/panel/giris.html?mobile=1"
        /**
         * Speficy which linkt to allow to launch Webview instead of Chrome.
         * Launching Chrome disconnects Marmarotay, we want the login page
         * to make sure the app connects to it.
         *
         * Backend detects if this is a valid avartech.net link.
         */
        private val TRUSTED_HOSTS = setOf("avartech.net", "www.avartech.net")
    }

    private inner class AndroidAuthBridge {
        @JavascriptInterface
        fun onLoginSuccess(token: String?, refreshToken: String?, userJsonStr: String?) {
            runOnUiThread {
                // addJavascriptInterface exposes this bridge to whatever page/frame
                // is loaded, so only accept a session while the top-level page is
                // still our https login site. (An iframe on that page could still
                // reach it - the full fix is WebViewCompat.addWebMessageListener
                // with an origin allow-list, which needs the web page to switch to
                // postMessage. See PROJECT_LOG.md.)
                if (!isTrustedUrl(webView?.url)) {
                    return@runOnUiThread
                }
                if (token.isNullOrBlank() || userJsonStr.isNullOrBlank()) {
                    setResult(Activity.RESULT_CANCELED)
                    finish()
                    return@runOnUiThread
                }

                val userJson = try {
                    JSONObject(userJsonStr)
                } catch (e: Exception) {
                    setResult(Activity.RESULT_CANCELED)
                    finish()
                    return@runOnUiThread
                }

                avarIdRepo.saveSession(token, refreshToken, userJson)
                // Emergency alerts reach this phone only once its push token is on the account
                // (onNewToken only runs when Firebase issues a new token, not on login)
                val appContext = applicationContext
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching { FirebaseMessaging.getInstance().token.await() }.getOrNull()
                        ?.let { EmergencyContactRepository(appContext).registerPushToken(it) }
                }
                setResult(Activity.RESULT_OK)
                finish()
            }
        }
    }

    private var webView: WebView? = null

    private fun isTrustedUrl(url: String?): Boolean {
        val uri = url?.let { Uri.parse(it) } ?: return false
        return uri.scheme == "https" && TRUSTED_HOSTS.contains(uri.host)
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_web_login)
        applyTopSystemBarPadding()

        val webView = findViewById<WebView>(R.id.webLoginView)
        this.webView = webView
        val progressBar = findViewById<ProgressBar>(R.id.webLoginProgress)
        val backButton = findViewById<ImageView>(R.id.btnWebLoginBack)

        backButton.setOnClickListener {
            if (webView.canGoBack()) {
                webView.goBack()
            } else {
                setResult(Activity.RESULT_CANCELED)
                finish()
            }
        }
        /**
         * Keep the login functional
         */
        webView.settings.javaScriptEnabled = true
        webView.settings.domStorageEnabled = true
        // The login page never needs local files/content providers or plain-http subresources
        webView.settings.allowFileAccess = false
        webView.settings.allowContentAccess = false
        webView.settings.mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
        webView.addJavascriptInterface(AndroidAuthBridge(), "AndroidAuth")

        // The app itself is forced into dark mode everywhere, but this WebView
        // loads our own website (avartech.net) which is a light-mode design -
        // explicitly opt this WebView OUT of forced/algorithmic dark so it
        // doesn't get its colors auto-inverted and broken.
        if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
            WebSettingsCompat.setAlgorithmicDarkeningAllowed(webView.settings, false)
        } else if (WebViewFeature.isFeatureSupported(WebViewFeature.FORCE_DARK)) {
            @Suppress("DEPRECATION")
            WebSettingsCompat.setForceDark(webView.settings, WebSettingsCompat.FORCE_DARK_OFF)
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val uri = request.url
                /**
                 * Checks if this is a trusted link.
                 * If not, launch Chrome to cut app connection.
                 */
                // Plain http to our own host is treated as untrusted too: on an
                // unencrypted page anyone on the network could inject script that
                // reaches the AndroidAuth bridge.
                if (!isTrustedUrl(uri.toString())) {
                    try {
                        startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, uri))
                    } catch (e: Exception) {
                        // No app can handle it; just ignore rather than crash.
                    }
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                progressBar.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView, url: String?) {
                progressBar.visibility = View.GONE
            }
        }

        webView.loadUrl(LOGIN_URL)

        // Back goes back inside the login page first. A callback, not onBackPressed(): with
        // targetSdk 36 (predictive back) onBackPressed() is no longer called.
        onBackPressedDispatcher.addCallback(this) {
            if (webView.canGoBack()) {
                webView.goBack()
            } else {
                isEnabled = false
                onBackPressedDispatcher.onBackPressed()
            }
        }
    }
}
