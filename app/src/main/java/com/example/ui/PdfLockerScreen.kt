package com.example.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R

@Composable
fun PdfLockerScreen(
  viewModel: PdfLockerViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val keyboardController = LocalSoftwareKeyboardController.current

  val openDocumentLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
      viewModel.onPdfSelected(uri)
    }

  val createDocumentLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.CreateDocument("application/pdf"),
    ) { uri ->
      viewModel.onSaveDestinationSelected(uri)
    }

  LaunchedEffect(uiState.pendingSaveRequest) {
    val request = uiState.pendingSaveRequest ?: return@LaunchedEffect
    createDocumentLauncher.launch(request.suggestedFileName)
  }

  Scaffold(
    modifier = Modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets.safeDrawing,
  ) { innerPadding ->
    Box(
      modifier =
        Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .imePadding(),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier =
          Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
      ) {
        Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.headlineSmall,
          color = MaterialTheme.colorScheme.onBackground,
        )

        ModeSelectorRow(
          selectedTab = uiState.selectedTab,
          enabled = !uiState.isProcessing,
          onTabSelected = { tab ->
            keyboardController?.hide()
            viewModel.onTabSelected(tab)
          },
        )

        PdfPickerRow(
          selectedFileName = uiState.selectedFileName,
          enabled = !uiState.isProcessing,
          onSelectPdf = {
            keyboardController?.hide()
            openDocumentLauncher.launch(arrayOf("application/pdf"))
          },
        )

        when (uiState.selectedTab) {
          LockerTab.LOCK -> {
            PasswordInputField(
              value = uiState.password,
              onValueChange = viewModel::onPasswordChange,
              label = stringResource(R.string.password_label),
              enabled = !uiState.isProcessing,
              imeAction = ImeAction.Next,
              testTag = "password_input",
            )
            PasswordInputField(
              value = uiState.confirmPassword,
              onValueChange = viewModel::onConfirmPasswordChange,
              label = stringResource(R.string.confirm_password_label),
              enabled = !uiState.isProcessing,
              imeAction = ImeAction.Done,
              onDone = {
                keyboardController?.hide()
                viewModel.onSubmit()
              },
              testTag = "confirm_password_input",
            )
          }

          LockerTab.UNLOCK -> {
            PasswordInputField(
              value = uiState.currentPassword,
              onValueChange = viewModel::onCurrentPasswordChange,
              label = stringResource(R.string.current_password_label),
              enabled = !uiState.isProcessing,
              imeAction = ImeAction.Done,
              onDone = {
                keyboardController?.hide()
                viewModel.onSubmit()
              },
              testTag = "current_password_input",
            )
          }

          LockerTab.CHANGE -> {
            PasswordInputField(
              value = uiState.currentPassword,
              onValueChange = viewModel::onCurrentPasswordChange,
              label = stringResource(R.string.current_password_label),
              enabled = !uiState.isProcessing,
              imeAction = ImeAction.Next,
              testTag = "current_password_input",
            )
            PasswordInputField(
              value = uiState.newPassword,
              onValueChange = viewModel::onNewPasswordChange,
              label = stringResource(R.string.new_password_label),
              enabled = !uiState.isProcessing,
              imeAction = ImeAction.Next,
              testTag = "new_password_input",
            )
            PasswordInputField(
              value = uiState.confirmNewPassword,
              onValueChange = viewModel::onConfirmNewPasswordChange,
              label = stringResource(R.string.confirm_new_password_label),
              enabled = !uiState.isProcessing,
              imeAction = ImeAction.Done,
              onDone = {
                keyboardController?.hide()
                viewModel.onSubmit()
              },
              testTag = "confirm_new_password_input",
            )
          }
        }

        val actionLabel =
          when (uiState.selectedTab) {
            LockerTab.LOCK -> stringResource(R.string.action_lock_pdf)
            LockerTab.UNLOCK -> stringResource(R.string.action_unlock_pdf)
            LockerTab.CHANGE -> stringResource(R.string.action_change_password)
          }

        Button(
          onClick = {
            keyboardController?.hide()
            viewModel.onSubmit()
          },
          enabled = !uiState.isProcessing,
          modifier =
            Modifier
              .fillMaxWidth()
              .height(52.dp)
              .testTag("primary_action_button"),
        ) {
          if (uiState.isProcessing) {
            CircularProgressIndicator(
              modifier = Modifier.size(20.dp),
              strokeWidth = 2.dp,
              color = MaterialTheme.colorScheme.onPrimary,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Text(text = stringResource(R.string.processing_label))
          } else {
            Icon(
              imageVector =
                when (uiState.selectedTab) {
                  LockerTab.LOCK -> Icons.Filled.Lock
                  LockerTab.UNLOCK -> Icons.Filled.LockOpen
                  LockerTab.CHANGE -> Icons.Filled.Key
                },
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(text = actionLabel)
          }
        }

        uiState.statusMessage?.let { status ->
          StatusFeedbackRow(
            status = status,
            showReset = uiState.isCompleted && !uiState.isProcessing,
            onReset = viewModel::onReset,
          )
        }
      }
    }
  }
}

@Composable
private fun ModeSelectorRow(
  selectedTab: LockerTab,
  enabled: Boolean,
  onTabSelected: (LockerTab) -> Unit,
) {
  val tabs =
    listOf(
      LockerTab.LOCK to Pair(R.string.tab_lock, "tab_lock"),
      LockerTab.UNLOCK to Pair(R.string.tab_unlock, "tab_unlock"),
      LockerTab.CHANGE to Pair(R.string.tab_change, "tab_change"),
    )

  SingleChoiceSegmentedButtonRow(
    modifier = Modifier.fillMaxWidth(),
  ) {
    tabs.forEachIndexed { index, (tab, labelAndTag) ->
      SegmentedButton(
        selected = selectedTab == tab,
        onClick = { onTabSelected(tab) },
        enabled = enabled,
        shape = SegmentedButtonDefaults.itemShape(index = index, count = tabs.size),
        modifier = Modifier.testTag(labelAndTag.second),
      ) {
        Text(
          text = stringResource(labelAndTag.first),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun PdfPickerRow(
  selectedFileName: String?,
  enabled: Boolean,
  onSelectPdf: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    OutlinedButton(
      onClick = onSelectPdf,
      enabled = enabled,
      modifier =
        Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("select_pdf_button"),
    ) {
      Icon(
        imageVector = Icons.Filled.PictureAsPdf,
        contentDescription = null,
        modifier = Modifier.size(18.dp),
      )
      Spacer(modifier = Modifier.width(8.dp))
      Text(
        text =
          if (selectedFileName == null) {
            stringResource(R.string.select_pdf_button)
          } else {
            stringResource(R.string.change_pdf_button)
          },
      )
    }

    Text(
      text =
        if (selectedFileName == null) {
          stringResource(R.string.no_file_selected)
        } else {
          stringResource(R.string.selected_file_prefix, selectedFileName)
        },
      style = MaterialTheme.typography.bodyMedium,
      color =
        if (selectedFileName == null) {
          MaterialTheme.colorScheme.onSurfaceVariant
        } else {
          MaterialTheme.colorScheme.onSurface
        },
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.testTag("selected_file_text"),
    )
  }
}

@Composable
private fun PasswordInputField(
  value: String,
  onValueChange: (String) -> Unit,
  label: String,
  enabled: Boolean,
  imeAction: ImeAction,
  testTag: String,
  onDone: (() -> Unit)? = null,
) {
  var passwordVisible by rememberSaveable { mutableStateOf(false) }

  OutlinedTextField(
    value = value,
    onValueChange = onValueChange,
    label = { Text(label) },
    enabled = enabled,
    singleLine = true,
    visualTransformation =
      if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
    keyboardOptions =
      KeyboardOptions(
        keyboardType = KeyboardType.Password,
        imeAction = imeAction,
        autoCorrectEnabled = false,
      ),
    keyboardActions =
      KeyboardActions(
        onDone = { onDone?.invoke() },
      ),
    trailingIcon = {
      IconButton(
        onClick = { passwordVisible = !passwordVisible },
        enabled = enabled,
      ) {
        Icon(
          imageVector =
            if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
          contentDescription =
            if (passwordVisible) {
              stringResource(R.string.hide_password_cd)
            } else {
              stringResource(R.string.show_password_cd)
            },
        )
      }
    },
    modifier =
      Modifier
        .fillMaxWidth()
        .testTag(testTag),
  )
}

@Composable
private fun StatusFeedbackRow(
  status: StatusMessage,
  showReset: Boolean,
  onReset: () -> Unit,
) {
  val text =
    when (status) {
      is StatusMessage.Success -> stringResource(status.messageRes, status.fileName)
      is StatusMessage.Error -> stringResource(status.messageRes)
      is StatusMessage.Info -> stringResource(status.messageRes)
    }

  val textColor =
    when (status) {
      is StatusMessage.Success -> MaterialTheme.colorScheme.primary
      is StatusMessage.Error -> MaterialTheme.colorScheme.error
      is StatusMessage.Info -> MaterialTheme.colorScheme.onSurfaceVariant
    }

  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.bodyMedium,
      color = textColor,
      modifier =
        Modifier
          .weight(1f)
          .testTag("status_text"),
    )
    if (showReset) {
      TextButton(
        onClick = onReset,
        modifier = Modifier.testTag("reset_button"),
      ) {
        Text(text = stringResource(R.string.action_reset))
      }
    }
  }
}
