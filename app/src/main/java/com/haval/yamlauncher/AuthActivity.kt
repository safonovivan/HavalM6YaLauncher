package com.haval.yamlauncher

import android.app.Activity
import android.graphics.Bitmap
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

class AuthActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        CookieManager.getInstance().setAcceptCookie(true)

        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean = handle(url)

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (handle(url)) return
                super.onPageStarted(view, url, favicon)
            }
        }

        web.loadUrl(YandexAuth.AUTH_URL)
        setContentView(web, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
    }

    private fun handle(url: String?): Boolean {
        val token = YandexAuth.extractToken(url) ?: return false
        YandexAuth.save(this, token)
        setResult(RESULT_OK)
        finish()
        return true
    }
}
