package com.example.ui

enum class LoadErrorType {
  OFFLINE,
  SERVER_ERROR,
  SSL_ERROR,
}

sealed interface JsDialogState {
  val message: String

  data class Alert(
    override val message: String,
    val onConfirm: () -> Unit,
  ) : JsDialogState

  data class Confirm(
    override val message: String,
    val onConfirm: () -> Unit,
    val onCancel: () -> Unit,
  ) : JsDialogState

  data class Prompt(
    override val message: String,
    val defaultValue: String,
    val onConfirm: (String) -> Unit,
    val onCancel: () -> Unit,
  ) : JsDialogState
}

data class MangelUiState(
  val loadProgress: Int = 0,
  val isInitialLoad: Boolean = true,
  val isLoading: Boolean = true,
  val isSlowLoad: Boolean = false,
  val errorType: LoadErrorType? = null,
  val canGoBack: Boolean = false,
  val isOnline: Boolean = true,
  val isFullscreenVideo: Boolean = false,
  val webViewInstanceKey: Int = 0,
  val useSoftwareLayer: Boolean = false,
  val jsDialog: JsDialogState? = null,
)
