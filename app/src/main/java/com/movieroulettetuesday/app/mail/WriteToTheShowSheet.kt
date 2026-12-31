package com.movieroulettetuesday.app.mail

import com.movieroulettetuesday.app.ui.MrtModalBottomSheet
import com.movieroulettetuesday.app.ui.MrtSheetHeader
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.movieroulettetuesday.app.suggest.MovieSuggestion
import com.movieroulettetuesday.app.suggest.SuggestionMail
import com.movieroulettetuesday.app.ui.theme.MrtSpacing
import kotlinx.coroutines.launch

object ListenerMailSender {
    fun open(context: Context, mail: ListenerMail): Boolean {
        val intent = Intent(Intent.ACTION_SENDTO, mail.mailtoUri.toUri())
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(MovieSuggestion.ADDRESS))
            .putExtra(Intent.EXTRA_SUBJECT, mail.trimmedSubject.ifEmpty { "Write to the Show" })
            .putExtra(Intent.EXTRA_TEXT, mail.trimmedMessage)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}

/**
 * "Write to the Show" listener mail. When the community server can write ([sendInApp] != null),
 * Send posts to `POST /v1/mail` and email is the fallback. Otherwise email is the only action.
 * No voice notes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WriteToTheShowSheet(
    onDismiss: () -> Unit,
    sendInApp: (suspend (ListenerMail) -> String?)? = null,
    onSent: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(ListenerMail()) }
    var error by remember { mutableStateOf<String?>(null) }
    var sending by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    MrtModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("mail-sheet"),
    ) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = MrtSpacing.xxl, vertical = MrtSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(MrtSpacing.md),
        ) {
            MrtSheetHeader("Write to the Show", onDismiss, titleTag = "mail-sheet-title")
            Text("Send the hosts a note.", style = MaterialTheme.typography.labelLarge)
            OutlinedTextField(
                draft.message,
                { draft = draft.copy(message = ListenerMail.capped(it, ListenerMail.MESSAGE_LIMIT)) },
                label = { Text("Message") },
                placeholder = { Text("What would you like the hosts to hear?") },
                minLines = 5,
                maxLines = 10,
                supportingText = {
                    Text(
                        "${draft.message.length} / ${ListenerMail.MESSAGE_LIMIT}",
                        modifier = Modifier.testTag("mail-counter"),
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("mail-message"),
            )
            OutlinedTextField(
                draft.subject,
                { draft = draft.copy(subject = ListenerMail.capped(it, ListenerMail.SUBJECT_LIMIT)) },
                label = { Text("Subject (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("mail-subject"),
            )
            OutlinedTextField(
                draft.creditName,
                { draft = draft.copy(creditName = ListenerMail.capped(it, ListenerMail.NAME_LIMIT)) },
                label = { Text("Credit me as (optional)") },
                placeholder = { Text("e.g. “Laura from Ohio”") },
                singleLine = true,
                supportingText = { Text("Only what you type here is sent.") },
                modifier = Modifier.fillMaxWidth().testTag("mail-credit"),
            )
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("mail-error")) }

            fun sendEmail() {
                if (ListenerMailSender.open(context, draft)) { onSent(); onDismiss() }
                else { SuggestionMail.copyAddress(context); copied = true }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(MrtSpacing.md)) {
                TextButton(onDismiss, modifier = Modifier.testTag("mail-cancel")) { Text("Cancel") }
                if (sendInApp != null) {
                    OutlinedButton(::sendEmail, enabled = draft.isValid && !sending, modifier = Modifier.testTag("mail-email")) {
                        Text("Send by email instead")
                    }
                    Button(
                        onClick = {
                            if (!draft.isValid || sending) return@Button
                            sending = true
                            error = null
                            scope.launch {
                                val problem = sendInApp(draft)
                                sending = false
                                if (problem == null) sent = true else error = problem
                            }
                        },
                        enabled = draft.isValid && !sending,
                        modifier = Modifier.testTag("mail-send"),
                    ) { if (sending) CircularProgressIndicator(Modifier.padding(MrtSpacing.xs)) else Text("Send") }
                } else {
                    Button(::sendEmail, enabled = draft.isValid, modifier = Modifier.testTag("mail-email")) { Text("Send by email") }
                }
            }
            Text(
                if (sendInApp != null) {
                    "Sent anonymously to the show’s server. Only what you type is included. Email goes to ${MovieSuggestion.ADDRESS} from your own mail app."
                } else {
                    "Email goes to ${MovieSuggestion.ADDRESS} from your own mail app."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("mail-privacy"),
            )
        }
    }
    if (sent) {
        val done = { onSent(); onDismiss() }
        AlertDialog(
            onDismissRequest = done,
            confirmButton = { TextButton(done, modifier = Modifier.testTag("mail-sent-ok")) { Text("OK") } },
            title = { Text("Thanks! Your note was sent.") },
            text = { Text("The hosts will see it on the show’s server.") },
            modifier = Modifier.testTag("mail-sent"),
        )
    }
    if (copied) {
        AlertDialog(
            onDismissRequest = onDismiss,
            confirmButton = { TextButton(onDismiss) { Text("OK") } },
            title = { Text("Email address copied") },
            text = { Text("No mail app is set up, so we copied ${MovieSuggestion.ADDRESS}. Paste it into any email app to send your note.") },
        )
    }
}
