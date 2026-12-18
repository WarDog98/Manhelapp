package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MangelViewModel : ViewModel() {
  private val _uiState = MutableStateFlow(MangelUiState())
  val uiState: StateFlow<MangelUiState> = _uiState.asStateFlow()

  private var slowLoadJob: Job? = null
  private var hasErrorForCurrentLoad: Boolean = false
  private var rendererRecoveryAttempts: Int = 0

  init {
    startSlowLoadTimer()
  }

  private fun startSlowLoadTimer() {
    slowLoadJob?.cancel()
    slowLoadJob =
      viewModelScope.launch {
        delay(SLOW_LOAD_THRESHOLD_MS)
        _uiState.update { state ->
          if (state.isInitialLoad && state.errorType == null) {
            state.copy(isSlowLoad = true)
          } else {
            state
          }
        }
      }
  }

  fun onOnlineStatusChanged(online: Boolean) {
    _uiState.update { it.copy(isOnline = online) }
  }

  fun onPageStarted() {
    hasErrorForCurrentLoad = false
    _uiState.update { state ->
      state.copy(
        isLoading = true,
        errorType = null,
        loadProgress = state.loadProgress.coerceAtLeast(8),
      )
    }
    if (_uiState.value.isInitialLoad) {
      startSlowLoadTimer()
    }
  }

  fun onProgressChanged(progress: Int) {
    val bounded = progress.coerceIn(0, 100)
    _uiState.update { state ->
      state.copy(
        loadProgress = bounded,
        isLoading = bounded < 100,
      )
    }
  }

  fun onPageFinished(canGoBack: Boolean) {
    slowLoadJob?.cancel()
    _uiState.update { state ->
      if (hasErrorForCurrentLoad) {
        state.copy(isLoading = false, canGoBack = canGoBack, isSlowLoad = false)
      } else {
        rendererRecoveryAttempts = 0
        state.copy(
          isInitialLoad = false,
          isLoading = false,
          isSlowLoad = false,
          loadProgress = 100,
          canGoBack = canGoBack,
        )
      }
    }
  }

  fun onLoadError(type: LoadErrorType) {
    hasErrorForCurrentLoad = true
    slowLoadJob?.cancel()
    _uiState.update { state ->
      state.copy(
        isLoading = false,
        isSlowLoad = false,
        errorType = type,
      )
    }
  }

  fun onRenderProcessGone(didCrash: Boolean) {
    slowLoadJob?.cancel()
    if (rendererRecoveryAttempts < MAX_RENDERER_RECOVERIES) {
      rendererRecoveryAttempts += 1
      hasErrorForCurrentLoad = false
      _uiState.update { state ->
        state.copy(
          isLoading = true,
          isInitialLoad = true,
          isSlowLoad = false,
          loadProgress = 10,
          errorType = null,
          canGoBack = false,
          isFullscreenVideo = false,
          jsDialog = null,
          webViewInstanceKey = state.webViewInstanceKey + 1,
          useSoftwareLayer = state.useSoftwareLayer || didCrash,
        )
      }
      startSlowLoadTimer()
    } else {
      hasErrorForCurrentLoad = true
      _uiState.update { state ->
        state.copy(
          isLoading = false,
          isSlowLoad = false,
          isFullscreenVideo = false,
          jsDialog = null,
          errorType = LoadErrorType.SERVER_ERROR,
        )
      }
    }
  }

  fun onRetryRequested(recreateWebView: Boolean = false) {
    hasErrorForCurrentLoad = false
    if (recreateWebView) {
      rendererRecoveryAttempts = 0
    }
    _uiState.update { state ->
      state.copy(
        isLoading = true,
        isSlowLoad = false,
        loadProgress = 10,
        errorType = null,
        webViewInstanceKey =
          if (recreateWebView) state.webViewInstanceKey + 1 else state.webViewInstanceKey,
      )
    }
    startSlowLoadTimer()
  }

  fun onHistoryUpdated(canGoBack: Boolean) {
    _uiState.update { it.copy(canGoBack = canGoBack) }
  }

  fun onFullscreenVideoChanged(isFullscreen: Boolean) {
    _uiState.update { it.copy(isFullscreenVideo = isFullscreen) }
  }

  fun showJsDialog(dialog: JsDialogState) {
    _uiState.update { it.copy(jsDialog = dialog) }
  }

  fun dismissJsDialog() {
    _uiState.update { it.copy(jsDialog = null) }
  }

  companion object {
    const val TARGET_URL = "https://mangel.onrender.com/"
    private const val SLOW_LOAD_THRESHOLD_MS = 6_000L
    private const val MAX_RENDERER_RECOVERIES = 2
  }
}
