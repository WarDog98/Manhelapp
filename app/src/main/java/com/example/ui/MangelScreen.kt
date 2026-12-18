package com.example.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.NetworkMonitor

@Composable
fun MangelScreen(viewModel: MangelViewModel) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  val networkMonitor = remember(context) { NetworkMonitor(context) }
  LaunchedEffect(networkMonitor) {
    networkMonitor.isOnline.collect { online -> viewModel.onOnlineStatusChanged(online) }
  }

  var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  var customVideoView by remember { mutableStateOf<View?>(null) }
  var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
  var webViewRef by remember { mutableStateOf<WebView?>(null) }

  val fileChooserLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      val callback = pendingFileCallback
      pendingFileCallback = null
      if (callback == null) return@rememberLauncherForActivityResult

      val uris =
        if (result.resultCode == Activity.RESULT_OK) {
          extractSelectedUris(result.data)
        } else {
          null
        }
      callback.onReceiveValue(uris)
    }

  val exitFullscreenVideo = {
    customViewCallback?.onCustomViewHidden()
    customViewCallback = null
    customVideoView = null
    viewModel.onFullscreenVideoChanged(false)
  }

  val callbacks = remember {
    WebViewCallbacks(
      onPageStarted = { viewModel.onPageStarted() },
      onProgressChanged = { viewModel.onProgressChanged(it) },
      onPageFinished = { viewModel.onPageFinished(it) },
      onError = { viewModel.onLoadError(it) },
      onHistoryUpdated = { viewModel.onHistoryUpdated(it) },
      onFileChooser = { callback, params ->
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = callback
        val chooserIntent = createFileChooserIntent(context, params)
        runCatching { fileChooserLauncher.launch(chooserIntent) }
          .onFailure {
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
          }
          .isSuccess
      },
      onShowCustomView = { view, callback ->
        customVideoView = view
        customViewCallback = callback
        viewModel.onFullscreenVideoChanged(true)
      },
      onHideCustomView = {
        customVideoView = null
        customViewCallback = null
        viewModel.onFullscreenVideoChanged(false)
      },
      onShowJsDialog = { dialog -> viewModel.showJsDialog(dialog) },
      onRenderProcessGone = { didCrash ->
        customVideoView = null
        customViewCallback = null
        pendingFileCallback?.onReceiveValue(null)
        pendingFileCallback = null
        webViewRef = null
        viewModel.onRenderProcessGone(didCrash)
      },
      isOnline = { viewModel.uiState.value.isOnline },
    )
  }

  // Lifecycle management and cookie flushing
  DisposableEffect(lifecycleOwner, webViewRef) {
    val observer = LifecycleEventObserver { _, event ->
      val wv = webViewRef ?: return@LifecycleEventObserver
      when (event) {
        Lifecycle.Event.ON_RESUME -> wv.onResume()
        Lifecycle.Event.ON_PAUSE -> {
          wv.onPause()
          CookieManager.getInstance().flush()
        }
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      pendingFileCallback?.onReceiveValue(null)
      pendingFileCallback = null
    }
  }

  BackHandler(enabled = uiState.isFullscreenVideo || uiState.canGoBack) {
    when {
      uiState.isFullscreenVideo -> exitFullscreenVideo()
      webViewRef?.canGoBack() == true -> webViewRef?.goBack()
    }
  }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .windowInsetsPadding(WindowInsets.safeDrawing)
  ) {
    key(uiState.webViewInstanceKey) {
      AndroidView(
        factory = { ctx ->
          createConfiguredWebView(
              context = ctx,
              callbacks = callbacks,
              useSoftwareLayer = uiState.useSoftwareLayer,
            )
            .also { webViewRef = it }
        },
        modifier = Modifier.fillMaxSize().testTag("mangel_webview"),
        onRelease = { wv ->
          runCatching { CookieManager.getInstance().flush() }
          runCatching {
            wv.stopLoading()
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.removeAllViews()
            wv.destroy()
          }
          if (webViewRef === wv) webViewRef = null
        },
      )
    }

    // Subtle slim progress indicator for in-app navigation after initial load
    AnimatedVisibility(
      visible = uiState.isLoading && !uiState.isInitialLoad && uiState.errorType == null,
      enter = fadeIn(tween(150)),
      exit = fadeOut(tween(250)),
      modifier = Modifier.align(Alignment.TopCenter),
    ) {
      val progressDesc = stringResource(R.string.loading_progress_description)
      LinearProgressIndicator(
        progress = { (uiState.loadProgress / 100f).coerceIn(0.05f, 1f) },
        modifier =
          Modifier.fillMaxWidth()
            .height(2.5.dp)
            .semantics { contentDescription = progressDesc }
            .testTag("top_progress_bar"),
        color = MaterialTheme.colorScheme.primary,
        trackColor = Color.Transparent,
        strokeCap = StrokeCap.Square,
      )
    }

    // Native splash/loading overlay for initial launch
    AnimatedVisibility(
      visible = uiState.isInitialLoad && uiState.errorType == null,
      enter = fadeIn(tween(200)),
      exit = fadeOut(tween(320)),
      modifier = Modifier.fillMaxSize(),
    ) {
      LoadingOverlay(isSlowLoad = uiState.isSlowLoad)
    }

    // Native offline/error recovery screen
    AnimatedVisibility(
      visible = uiState.errorType != null,
      enter = fadeIn(tween(220)),
      exit = fadeOut(tween(200)),
      modifier = Modifier.fillMaxSize(),
    ) {
      val errorType = uiState.errorType ?: LoadErrorType.SERVER_ERROR
      ErrorOverlay(
        errorType = errorType,
        onRetry = {
          val wv = webViewRef
          if (wv == null) {
            viewModel.onRetryRequested(recreateWebView = true)
          } else {
            viewModel.onRetryRequested(recreateWebView = false)
            val currentUrl = wv.url
            if (currentUrl.isNullOrBlank() || currentUrl == "about:blank") {
              wv.loadUrl(MangelViewModel.TARGET_URL)
            } else {
              wv.reload()
            }
          }
        },
      )
    }

    // Native fullscreen HTML5 video container when requested by the web page
    customVideoView?.let { videoView ->
      AndroidView(
        factory = { ctx ->
          FrameLayout(ctx).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
            layoutParams =
              ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              )
            (videoView.parent as? ViewGroup)?.removeView(videoView)
            addView(
              videoView,
              FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              ),
            )
          }
        },
        modifier = Modifier.fillMaxSize(),
      )
    }

    // Native JS dialog handler (alert / confirm / prompt)
    uiState.jsDialog?.let { dialog ->
      JsDialogHost(
        dialog = dialog,
        onDismiss = { viewModel.dismissJsDialog() },
      )
    }
  }
}

@Composable
private fun LoadingOverlay(isSlowLoad: Boolean) {
  val infiniteTransition = rememberInfiniteTransition(label = "logo_pulse")
  val pulseScale by
    infiniteTransition.animateFloat(
      initialValue = 0.96f,
      targetValue = 1.04f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "pulse_scale",
    )

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(
          Brush.verticalGradient(
            colors =
              listOf(
                MaterialTheme.colorScheme.background,
                MaterialTheme.colorScheme.surface,
                MaterialTheme.colorScheme.background,
              )
          )
        )
        .testTag("loading_overlay"),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier = Modifier.widthIn(max = 360.dp).padding(horizontal = 32.dp),
    ) {
      Surface(
        modifier = Modifier.size(104.dp).scale(pulseScale),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 8.dp,
        shadowElevation = 16.dp,
      ) {
        Image(
          painter = painterResource(id = R.drawable.mangel_icon_fg_1797615640468),
          contentDescription = stringResource(R.string.cd_mangel_logo),
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(28.dp)),
        )
      }

      Spacer(modifier = Modifier.height(24.dp))

      Text(
        text = stringResource(R.string.loading_title),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
      )

      Spacer(modifier = Modifier.height(6.dp))

      Text(
        text = stringResource(R.string.loading_subtitle),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Spacer(modifier = Modifier.height(28.dp))

      LinearProgressIndicator(
        modifier = Modifier.width(180.dp).height(4.dp).clip(CircleShape),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        strokeCap = StrokeCap.Round,
      )

      Spacer(modifier = Modifier.height(20.dp))

      AnimatedVisibility(
        visible = isSlowLoad,
        enter = fadeIn(tween(400)),
        exit = fadeOut(tween(200)),
      ) {
        Text(
          text = stringResource(R.string.loading_slow_hint),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
    }
  }
}

@Composable
private fun ErrorOverlay(
  errorType: LoadErrorType,
  onRetry: () -> Unit,
) {
  val icon =
    when (errorType) {
      LoadErrorType.OFFLINE -> Icons.Rounded.WifiOff
      LoadErrorType.SSL_ERROR -> Icons.Rounded.GppBad
      LoadErrorType.SERVER_ERROR -> Icons.Rounded.CloudOff
    }
  val titleRes =
    when (errorType) {
      LoadErrorType.OFFLINE -> R.string.error_offline_title
      LoadErrorType.SSL_ERROR -> R.string.error_load_title
      LoadErrorType.SERVER_ERROR -> R.string.error_load_title
    }
  val messageRes =
    when (errorType) {
      LoadErrorType.OFFLINE -> R.string.error_offline_message
      LoadErrorType.SSL_ERROR -> R.string.error_ssl_message
      LoadErrorType.SERVER_ERROR -> R.string.error_load_message
    }

  Box(
    modifier =
      Modifier.fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("error_overlay"),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier = Modifier.widthIn(max = 400.dp).padding(horizontal = 32.dp),
    ) {
      Surface(
        modifier = Modifier.size(80.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = icon,
            contentDescription = stringResource(R.string.cd_error_icon),
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(38.dp),
          )
        }
      }

      Spacer(modifier = Modifier.height(24.dp))

      Text(
        text = stringResource(titleRes),
        style = MaterialTheme.typography.headlineSmall,
        color = MaterialTheme.colorScheme.onBackground,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(10.dp))

      Text(
        text = stringResource(messageRes),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
      )

      Spacer(modifier = Modifier.height(32.dp))

      Button(
        onClick = onRetry,
        modifier = Modifier.height(50.dp).widthIn(min = 180.dp).testTag("retry_button"),
        shape = RoundedCornerShape(14.dp),
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
      ) {
        Icon(
          imageVector = Icons.Rounded.Refresh,
          contentDescription = null,
          modifier = Modifier.size(20.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.action_retry),
          style = MaterialTheme.typography.labelLarge,
        )
      }
    }
  }
}

@Composable
private fun JsDialogHost(
  dialog: JsDialogState,
  onDismiss: () -> Unit,
) {
  when (dialog) {
    is JsDialogState.Alert -> {
      AlertDialog(
        onDismissRequest = {
          dialog.onConfirm()
          onDismiss()
        },
        text = { Text(text = dialog.message) },
        confirmButton = {
          TextButton(
            onClick = {
              dialog.onConfirm()
              onDismiss()
            },
            modifier = Modifier.testTag("js_alert_ok"),
          ) {
            Text(text = stringResource(R.string.action_ok))
          }
        },
      )
    }

    is JsDialogState.Confirm -> {
      AlertDialog(
        onDismissRequest = {
          dialog.onCancel()
          onDismiss()
        },
        text = { Text(text = dialog.message) },
        confirmButton = {
          TextButton(
            onClick = {
              dialog.onConfirm()
              onDismiss()
            },
            modifier = Modifier.testTag("js_confirm_ok"),
          ) {
            Text(text = stringResource(R.string.action_ok))
          }
        },
        dismissButton = {
          TextButton(
            onClick = {
              dialog.onCancel()
              onDismiss()
            },
            modifier = Modifier.testTag("js_confirm_cancel"),
          ) {
            Text(text = stringResource(R.string.action_cancel))
          }
        },
      )
    }

    is JsDialogState.Prompt -> {
      var inputText by remember(dialog) { mutableStateOf(dialog.defaultValue) }
      AlertDialog(
        onDismissRequest = {
          dialog.onCancel()
          onDismiss()
        },
        text = {
          Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (dialog.message.isNotEmpty()) {
              Text(text = dialog.message)
            }
            OutlinedTextField(
              value = inputText,
              onValueChange = { inputText = it },
              singleLine = true,
              modifier = Modifier.fillMaxWidth().testTag("js_prompt_input"),
            )
          }
        },
        confirmButton = {
          TextButton(
            onClick = {
              dialog.onConfirm(inputText)
              onDismiss()
            },
            modifier = Modifier.testTag("js_prompt_ok"),
          ) {
            Text(text = stringResource(R.string.action_ok))
          }
        },
        dismissButton = {
          TextButton(
            onClick = {
              dialog.onCancel()
              onDismiss()
            },
            modifier = Modifier.testTag("js_prompt_cancel"),
          ) {
            Text(text = stringResource(R.string.action_cancel))
          }
        },
      )
    }
  }
}

private fun createFileChooserIntent(
  context: android.content.Context,
  params: WebChromeClient.FileChooserParams,
): Intent {
  val contentIntent =
    Intent(Intent.ACTION_GET_CONTENT).apply {
      addCategory(Intent.CATEGORY_OPENABLE)
      val acceptTypes = params.acceptTypes.filter { it.isNotBlank() }
      if (acceptTypes.size == 1) {
        type = acceptTypes.first()
      } else {
        type = "*/*"
        if (acceptTypes.size > 1) {
          putExtra(Intent.EXTRA_MIME_TYPES, acceptTypes.toTypedArray())
        }
      }
      if (params.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE) {
        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
      }
    }
  return Intent.createChooser(contentIntent, context.getString(R.string.file_chooser_title))
}

private fun extractSelectedUris(data: Intent?): Array<Uri>? {
  if (data == null) return null
  val clipData = data.clipData
  if (clipData != null && clipData.itemCount > 0) {
    return Array(clipData.itemCount) { index -> clipData.getItemAt(index).uri }
  }
  val singleUri = data.data
  return if (singleUri != null) arrayOf(singleUri) else null
}
