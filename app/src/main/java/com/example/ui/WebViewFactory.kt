package com.example.ui

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Environment
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import com.example.R

class WebViewCallbacks(
  val onPageStarted: () -> Unit,
  val onProgressChanged: (Int) -> Unit,
  val onPageFinished: (canGoBack: Boolean) -> Unit,
  val onError: (LoadErrorType) -> Unit,
  val onHistoryUpdated: (canGoBack: Boolean) -> Unit,
  val onFileChooser: (ValueCallback<Array<Uri>>, WebChromeClient.FileChooserParams) -> Boolean,
  val onShowCustomView: (View, WebChromeClient.CustomViewCallback) -> Unit,
  val onHideCustomView: () -> Unit,
  val onShowJsDialog: (JsDialogState) -> Unit,
  val onRenderProcessGone: (didCrash: Boolean) -> Unit,
  val isOnline: () -> Boolean,
)

@SuppressLint("SetJavaScriptEnabled")
fun createConfiguredWebView(
  context: Context,
  callbacks: WebViewCallbacks,
  useSoftwareLayer: Boolean = false,
): WebView {
  return WebView(context).apply {
    layoutParams =
      ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
      )
    setBackgroundColor(android.graphics.Color.parseColor("#0E1629"))
    if (useSoftwareLayer) {
      setLayerType(View.LAYER_TYPE_SOFTWARE, null)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, true)
    }
    isFocusable = true
    isFocusableInTouchMode = true

    settings.apply {
      javaScriptEnabled = true
      domStorageEnabled = true
      useWideViewPort = true
      loadWithOverviewMode = true
      setSupportZoom(true)
      builtInZoomControls = true
      displayZoomControls = false
      javaScriptCanOpenWindowsAutomatically = true
      setSupportMultipleWindows(true)
      mediaPlaybackRequiresUserGesture = false
      allowFileAccess = false
      allowContentAccess = true
      mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
      cacheMode = WebSettings.LOAD_DEFAULT
    }

    val webView = this
    CookieManager.getInstance().apply {
      setAcceptCookie(true)
      setAcceptThirdPartyCookies(webView, true)
    }

    webViewClient =
      object : WebViewClient() {
        override fun shouldOverrideUrlLoading(
          view: WebView,
          request: WebResourceRequest,
        ): Boolean {
          return handleUrlNavigation(context, view, request.url)
        }

        override fun onPageStarted(
          view: WebView,
          url: String?,
          favicon: android.graphics.Bitmap?,
        ) {
          callbacks.onPageStarted()
          callbacks.onHistoryUpdated(view.canGoBack())
        }

        override fun onPageFinished(view: WebView, url: String?) {
          CookieManager.getInstance().flush()
          callbacks.onPageFinished(view.canGoBack())
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
          callbacks.onHistoryUpdated(view.canGoBack())
        }

        override fun onReceivedError(
          view: WebView,
          request: WebResourceRequest,
          error: WebResourceError,
        ) {
          if (request.isForMainFrame) {
            val type =
              if (!callbacks.isOnline() || isOfflineErrorCode(error.errorCode)) {
                LoadErrorType.OFFLINE
              } else {
                LoadErrorType.SERVER_ERROR
              }
            callbacks.onError(type)
          }
        }

        override fun onReceivedHttpError(
          view: WebView,
          request: WebResourceRequest,
          errorResponse: WebResourceResponse,
        ) {
          if (request.isForMainFrame && errorResponse.statusCode >= 500) {
            callbacks.onError(LoadErrorType.SERVER_ERROR)
          }
        }

        override fun onReceivedSslError(
          view: WebView,
          handler: SslErrorHandler,
          error: SslError,
        ) {
          handler.cancel()
          callbacks.onError(LoadErrorType.SSL_ERROR)
        }

        override fun onRenderProcessGone(
          view: WebView,
          detail: RenderProcessGoneDetail,
        ): Boolean {
          val didCrash =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
              detail.didCrash()
            } else {
              true
            }
          callbacks.onRenderProcessGone(didCrash)
          return true
        }
      }

    webChromeClient =
      object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) {
          callbacks.onProgressChanged(newProgress)
        }

        override fun onCreateWindow(
          view: WebView,
          isDialog: Boolean,
          isUserGesture: Boolean,
          resultMsg: Message?,
        ): Boolean {
          // Route target="_blank" and popup links into the same WebView instead of an external browser.
          val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
          val popupBridge =
            WebView(view.context).apply {
              webViewClient =
                object : WebViewClient() {
                  override fun shouldOverrideUrlLoading(
                    popupView: WebView,
                    request: WebResourceRequest,
                  ): Boolean {
                    val handledExternally = handleUrlNavigation(context, view, request.url)
                    if (!handledExternally) {
                      view.loadUrl(request.url.toString())
                    }
                    popupView.post { runCatching { popupView.destroy() } }
                    return true
                  }
                }
            }
          transport.webView = popupBridge
          resultMsg.sendToTarget()
          return true
        }

        override fun onShowFileChooser(
          webView: WebView?,
          filePathCallback: ValueCallback<Array<Uri>>,
          fileChooserParams: FileChooserParams,
        ): Boolean {
          return callbacks.onFileChooser(filePathCallback, fileChooserParams)
        }

        override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
          if (view != null && callback != null) {
            callbacks.onShowCustomView(view, callback)
          }
        }

        override fun onHideCustomView() {
          callbacks.onHideCustomView()
        }

        override fun onJsAlert(
          view: WebView?,
          url: String?,
          message: String?,
          result: JsResult,
        ): Boolean {
          callbacks.onShowJsDialog(
            JsDialogState.Alert(
              message = message.orEmpty(),
              onConfirm = { result.confirm() },
            )
          )
          return true
        }

        override fun onJsConfirm(
          view: WebView?,
          url: String?,
          message: String?,
          result: JsResult,
        ): Boolean {
          callbacks.onShowJsDialog(
            JsDialogState.Confirm(
              message = message.orEmpty(),
              onConfirm = { result.confirm() },
              onCancel = { result.cancel() },
            )
          )
          return true
        }

        override fun onJsPrompt(
          view: WebView?,
          url: String?,
          message: String?,
          defaultValue: String?,
          result: JsPromptResult,
        ): Boolean {
          callbacks.onShowJsDialog(
            JsDialogState.Prompt(
              message = message.orEmpty(),
              defaultValue = defaultValue.orEmpty(),
              onConfirm = { input -> result.confirm(input) },
              onCancel = { result.cancel() },
            )
          )
          return true
        }
      }

    setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
      enqueueDownloadIfSupported(context, url, userAgent, contentDisposition, mimetype)
    }

    loadUrl(MangelViewModel.TARGET_URL)
  }
}

private fun handleUrlNavigation(
  context: Context,
  webView: WebView,
  uri: Uri,
): Boolean {
  val scheme = uri.scheme?.lowercase().orEmpty()
  if (scheme == "http" || scheme == "https") {
    // Keep all web navigation strictly inside the native WebView.
    return false
  }

  if (scheme == "intent") {
    val parsed =
      runCatching { Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME) }.getOrNull()
    val fallbackUrl = parsed?.getStringExtra("browser_fallback_url")
    if (!fallbackUrl.isNullOrBlank()) {
      webView.loadUrl(fallbackUrl)
      return true
    }
    if (parsed != null && parsed.resolveActivity(context.packageManager) != null) {
      runCatching { context.startActivity(parsed) }
      return true
    }
    return true
  }

  if (scheme in setOf("tel", "mailto", "sms", "smsto", "geo", "whatsapp")) {
    val intent = Intent(Intent.ACTION_VIEW, uri)
    try {
      context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
      Toast.makeText(context, R.string.external_app_error, Toast.LENGTH_SHORT).show()
    }
    return true
  }

  return true
}

private fun isOfflineErrorCode(errorCode: Int): Boolean {
  return errorCode == WebViewClient.ERROR_HOST_LOOKUP ||
    errorCode == WebViewClient.ERROR_CONNECT ||
    errorCode == WebViewClient.ERROR_IO
}

private fun enqueueDownloadIfSupported(
  context: Context,
  url: String?,
  userAgent: String?,
  contentDisposition: String?,
  mimetype: String?,
) {
  if (url.isNullOrBlank()) return
  val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return
  val scheme = uri.scheme?.lowercase()
  if (scheme != "http" && scheme != "https") {
    Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show()
    return
  }

  try {
    val fileName = URLUtil.guessFileName(url, contentDisposition, mimetype)
    val request =
      DownloadManager.Request(uri).apply {
        setMimeType(mimetype)
        setTitle(fileName)
        addRequestHeader("User-Agent", userAgent.orEmpty())
        val cookies = CookieManager.getInstance().getCookie(url)
        if (!cookies.isNullOrEmpty()) {
          addRequestHeader("Cookie", cookies)
        }
        setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
      }
    val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    dm.enqueue(request)
    Toast.makeText(context, R.string.download_started, Toast.LENGTH_SHORT).show()
  } catch (_: Exception) {
    Toast.makeText(context, R.string.download_failed, Toast.LENGTH_SHORT).show()
  }
}
