package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.pdf.PdfError
import com.example.pdf.PdfProcessResult
import com.example.pdf.PdfProcessor
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class LockerTab {
  LOCK,
  UNLOCK,
  CHANGE,
}

sealed interface StatusMessage {
  data class Success(@param:StringRes val messageRes: Int, val fileName: String) : StatusMessage

  data class Error(@param:StringRes val messageRes: Int) : StatusMessage

  data class Info(@param:StringRes val messageRes: Int) : StatusMessage
}

data class PendingSaveRequest(
  val suggestedFileName: String,
  val tab: LockerTab,
)

data class PdfLockerUiState(
  val selectedTab: LockerTab = LockerTab.LOCK,
  val selectedUri: Uri? = null,
  val selectedFileName: String? = null,
  val password: String = "",
  val confirmPassword: String = "",
  val currentPassword: String = "",
  val newPassword: String = "",
  val confirmNewPassword: String = "",
  val isProcessing: Boolean = false,
  val isCompleted: Boolean = false,
  val statusMessage: StatusMessage? = null,
  val pendingSaveRequest: PendingSaveRequest? = null,
)

class PdfLockerViewModel(application: Application) : AndroidViewModel(application) {
  private val pdfProcessor = PdfProcessor(application)

  private val _uiState = MutableStateFlow(PdfLockerUiState())
  val uiState: StateFlow<PdfLockerUiState> = _uiState.asStateFlow()

  private var pendingTempFile: File? = null

  fun onTabSelected(tab: LockerTab) {
    if (_uiState.value.isProcessing || _uiState.value.selectedTab == tab) return
    clearPendingTempFile()
    _uiState.value = PdfLockerUiState(selectedTab = tab)
  }

  fun onPdfSelected(uri: Uri?) {
    if (uri == null || _uiState.value.isProcessing) return
    viewModelScope.launch {
      val displayName = pdfProcessor.resolveDisplayName(uri)
      clearPendingTempFile()
      _uiState.update {
        it.copy(
          selectedUri = uri,
          selectedFileName = displayName,
          isCompleted = false,
          statusMessage = null,
        )
      }
    }
  }

  fun onPasswordChange(value: String) {
    _uiState.update { it.copy(password = value, statusMessage = null, isCompleted = false) }
  }

  fun onConfirmPasswordChange(value: String) {
    _uiState.update { it.copy(confirmPassword = value, statusMessage = null, isCompleted = false) }
  }

  fun onCurrentPasswordChange(value: String) {
    _uiState.update { it.copy(currentPassword = value, statusMessage = null, isCompleted = false) }
  }

  fun onNewPasswordChange(value: String) {
    _uiState.update { it.copy(newPassword = value, statusMessage = null, isCompleted = false) }
  }

  fun onConfirmNewPasswordChange(value: String) {
    _uiState.update { it.copy(confirmNewPassword = value, statusMessage = null, isCompleted = false) }
  }

  fun onSubmit() {
    val state = _uiState.value
    if (state.isProcessing) return

    val sourceUri = state.selectedUri
    if (sourceUri == null) {
      setError(R.string.error_no_file_selected)
      return
    }

    when (state.selectedTab) {
      LockerTab.LOCK -> {
        if (state.password.isEmpty()) {
          setError(R.string.error_empty_password)
          return
        }
        if (state.password != state.confirmPassword) {
          setError(R.string.error_passwords_do_not_match)
          return
        }
        processPdf(
          tab = LockerTab.LOCK,
          suffix = "locked",
          originalFileName = state.selectedFileName ?: "document.pdf",
        ) {
          pdfProcessor.prepareLockedPdf(sourceUri, state.password)
        }
      }

      LockerTab.UNLOCK -> {
        if (state.currentPassword.isEmpty()) {
          setError(R.string.error_empty_current_password)
          return
        }
        processPdf(
          tab = LockerTab.UNLOCK,
          suffix = "unlocked",
          originalFileName = state.selectedFileName ?: "document.pdf",
        ) {
          pdfProcessor.prepareUnlockedPdf(sourceUri, state.currentPassword)
        }
      }

      LockerTab.CHANGE -> {
        if (state.currentPassword.isEmpty()) {
          setError(R.string.error_empty_current_password)
          return
        }
        if (state.newPassword.isEmpty()) {
          setError(R.string.error_empty_new_password)
          return
        }
        if (state.newPassword != state.confirmNewPassword) {
          setError(R.string.error_passwords_do_not_match)
          return
        }
        if (state.newPassword == state.currentPassword) {
          setError(R.string.error_same_password)
          return
        }
        processPdf(
          tab = LockerTab.CHANGE,
          suffix = "updated",
          originalFileName = state.selectedFileName ?: "document.pdf",
        ) {
          pdfProcessor.prepareChangedPasswordPdf(
            sourceUri = sourceUri,
            currentPassword = state.currentPassword,
            newPassword = state.newPassword,
          )
        }
      }
    }
  }

  fun onSaveDestinationSelected(destinationUri: Uri?) {
    val request = _uiState.value.pendingSaveRequest
    val tempFile = pendingTempFile
    pendingTempFile = null

    if (destinationUri == null || tempFile == null || request == null) {
      tempFile?.delete()
      _uiState.update {
        it.copy(
          isProcessing = false,
          pendingSaveRequest = null,
          statusMessage = StatusMessage.Info(R.string.status_save_cancelled),
        )
      }
      return
    }

    viewModelScope.launch {
      _uiState.update { it.copy(isProcessing = true, pendingSaveRequest = null) }
      val saved = pdfProcessor.writeTempFileToDestination(tempFile, destinationUri)
      if (saved) {
        val outputName = pdfProcessor.resolveDisplayName(destinationUri)
        val successRes =
          when (request.tab) {
            LockerTab.LOCK -> R.string.status_lock_success
            LockerTab.UNLOCK -> R.string.status_unlock_success
            LockerTab.CHANGE -> R.string.status_change_success
          }
        _uiState.update {
          it.copy(
            isProcessing = false,
            isCompleted = true,
            password = "",
            confirmPassword = "",
            currentPassword = "",
            newPassword = "",
            confirmNewPassword = "",
            statusMessage = StatusMessage.Success(successRes, outputName),
          )
        }
      } else {
        _uiState.update {
          it.copy(
            isProcessing = false,
            statusMessage = StatusMessage.Error(R.string.error_save_failed),
          )
        }
      }
    }
  }

  fun onReset() {
    if (_uiState.value.isProcessing) return
    clearPendingTempFile()
    val currentTab = _uiState.value.selectedTab
    _uiState.value = PdfLockerUiState(selectedTab = currentTab)
  }

  private fun processPdf(
    tab: LockerTab,
    suffix: String,
    originalFileName: String,
    action: suspend () -> PdfProcessResult,
  ) {
    clearPendingTempFile()
    viewModelScope.launch {
      _uiState.update { it.copy(isProcessing = true, statusMessage = null, isCompleted = false) }
      when (val result = action()) {
        is PdfProcessResult.Success -> {
          pendingTempFile = result.tempFile
          val suggestedName = pdfProcessor.buildSuggestedOutputName(originalFileName, suffix)
          _uiState.update {
            it.copy(
              isProcessing = false,
              pendingSaveRequest = PendingSaveRequest(suggestedFileName = suggestedName, tab = tab),
            )
          }
        }

        is PdfProcessResult.Failure -> {
          _uiState.update {
            it.copy(
              isProcessing = false,
              statusMessage = StatusMessage.Error(mapErrorToStringRes(result.error)),
            )
          }
        }
      }
    }
  }

  private fun setError(@StringRes messageRes: Int) {
    _uiState.update {
      it.copy(statusMessage = StatusMessage.Error(messageRes), isCompleted = false)
    }
  }

  private fun mapErrorToStringRes(error: PdfError): Int =
    when (error) {
      PdfError.AlreadyEncrypted -> R.string.error_already_encrypted
      PdfError.NotEncrypted -> R.string.error_not_encrypted
      PdfError.NotEncryptedUseLock -> R.string.error_not_encrypted_use_lock
      PdfError.IncorrectPassword -> R.string.error_incorrect_password
      PdfError.InvalidOrCorruptPdf -> R.string.error_invalid_or_corrupt_pdf
      PdfError.SaveFailed -> R.string.error_save_failed
    }

  private fun clearPendingTempFile() {
    pendingTempFile?.delete()
    pendingTempFile = null
  }

  override fun onCleared() {
    clearPendingTempFile()
    super.onCleared()
  }
}
