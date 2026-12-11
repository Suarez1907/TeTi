package com.teti.iptv.ui.screen

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.teti.iptv.R

/** Legal disclaimer shown on first launch and reachable from Settings. */
@Composable
fun DisclaimerDialog(
    onAccept: () -> Unit,
    onDismiss: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val privacyUrl = stringResource(R.string.privacy_policy_url)
    AlertDialog(
        // Dismissal must never imply acceptance: only the explicit accept
        // button may call onAccept. On first launch (onDismiss == null) the
        // dialog is mandatory, so back press / outside tap are disabled.
        onDismissRequest = { onDismiss?.invoke() },
        properties =
            if (onDismiss == null) {
                DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
            } else {
                DialogProperties()
            },
        title = { Text(stringResource(R.string.disclaimer_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.disclaimer_body))
                TextButton(onClick = {
                    runCatching {
                        context.startActivity(
                            Intent(Intent.ACTION_VIEW, Uri.parse(privacyUrl)),
                        )
                    }
                }) {
                    Text(stringResource(R.string.privacy_policy_title))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onAccept) {
                Text(stringResource(R.string.disclaimer_accept))
            }
        },
        dismissButton =
            onDismiss?.let {
                {
                    TextButton(onClick = it) { Text(stringResource(R.string.player_back)) }
                }
            },
    )
}
