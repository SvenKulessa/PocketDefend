package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.devicecare.ClipboardCopyOutcome
import com.example.devicecare.ClipboardCopyRequest
import com.example.devicecare.DeviceClipboardHelper

/**
 * Wraps read-only diagnostic/security/rethink text inside Compose's standard
 * [SelectionContainer] to enable text selection and long-press copying.
 */
@Composable
fun SelectableDiagnosticContent(
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit,
) {
  SelectionContainer(modifier = modifier) {
    content()
  }
}

/**
 * Established Material3 action button using `Icons.Filled.ContentCopy` and
 * [DeviceClipboardHelper]. Relies on Android 13+'s native clipboard confirmation
 * overlay on API >= 33 and shows an accessible confirmation on older Android versions.
 */
@Composable
fun NativeCopyActionButton(
  buttonText: String,
  clipLabel: String,
  provideCopyText: () -> String,
  testTagName: String,
  modifier: Modifier = Modifier,
  isSensitive: Boolean = false,
  enabled: Boolean = true,
  outlined: Boolean = false,
  sdkInt: Int = Build.VERSION.SDK_INT,
  showSensitiveDisclosure: Boolean = isSensitive,
  onAccessibleConfirmation: ((String) -> Unit)? = null,
  onCopyOutcome: ((ClipboardCopyOutcome) -> Unit)? = null,
) {
  val context = LocalContext.current
  var legacyConfirmation by remember(testTagName, clipLabel) { mutableStateOf<String?>(null) }

  fun triggerCopy() {
    val payload = provideCopyText()
    val outcome =
      DeviceClipboardHelper.copy(
        context = context,
        request =
          ClipboardCopyRequest(
            label = clipLabel,
            text = payload,
            isSensitive = isSensitive,
          ),
        sdkInt = sdkInt,
      )
    if (outcome.copied) {
      legacyConfirmation = outcome.accessibleConfirmationMessage
      outcome.accessibleConfirmationMessage?.let { msg -> onAccessibleConfirmation?.invoke(msg) }
    } else {
      legacyConfirmation = null
    }
    onCopyOutcome?.invoke(outcome)
  }

  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    if (outlined) {
      OutlinedButton(
        onClick = ::triggerCopy,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize().testTag(testTagName),
      ) {
        Icon(
          imageVector = Icons.Filled.ContentCopy,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = buttonText, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    } else {
      FilledTonalButton(
        onClick = ::triggerCopy,
        enabled = enabled,
        modifier = modifier.heightIn(min = 48.dp).minimumInteractiveComponentSize().testTag(testTagName),
      ) {
        Icon(
          imageVector = Icons.Filled.ContentCopy,
          contentDescription = null,
          modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = buttonText, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }

    if (showSensitiveDisclosure) {
      Text(
        text = stringResource(R.string.clipboard_sensitive_disclosure),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }

    val confirmationText = legacyConfirmation
    if (confirmationText != null) {
      Text(
        text = confirmationText,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.primary,
        modifier =
          Modifier.testTag("${testTagName}_confirmation").semantics {
            liveRegion = LiveRegionMode.Polite
          },
      )
    }
  }
}

/**
 * Compact Material3 `IconButton` with `Icons.Filled.ContentCopy` and >= 48dp touch target
 * for individual cards (such as Rethink setting recommendations).
 */
@Composable
fun NativeCopyIconButton(
  contentDescriptionText: String,
  clipLabel: String,
  provideCopyText: () -> String,
  testTagName: String,
  modifier: Modifier = Modifier,
  isSensitive: Boolean = false,
  sdkInt: Int = Build.VERSION.SDK_INT,
  onAccessibleConfirmation: ((String) -> Unit)? = null,
  onCopyOutcome: ((ClipboardCopyOutcome) -> Unit)? = null,
) {
  val context = LocalContext.current
  IconButton(
    onClick = {
      val outcome =
        DeviceClipboardHelper.copy(
          context = context,
          request =
            ClipboardCopyRequest(
              label = clipLabel,
              text = provideCopyText(),
              isSensitive = isSensitive,
            ),
          sdkInt = sdkInt,
        )
      if (outcome.copied) {
        outcome.accessibleConfirmationMessage?.let { msg -> onAccessibleConfirmation?.invoke(msg) }
      }
      onCopyOutcome?.invoke(outcome)
    },
    modifier =
      modifier.minimumInteractiveComponentSize().testTag(testTagName).semantics {
        contentDescription = contentDescriptionText
      },
  ) {
    Icon(
      imageVector = Icons.Filled.ContentCopy,
      contentDescription = contentDescriptionText,
      modifier = Modifier.size(18.dp),
    )
  }
}
