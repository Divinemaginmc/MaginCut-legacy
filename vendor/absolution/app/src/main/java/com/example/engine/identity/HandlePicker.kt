package com.example.engine.identity

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/**
 * ⚑ LANDMARK Identity engine · @handle gate (v-2:4).
 * Shown once at launch (after the welcome intro) when this phone has no real, unique handle:
 * blank, the old default `Shadow_01`, against the rules, or owned by someone else. Existing users
 * whose handle is free keep it silently ([Handles.ensure]). It can't be dismissed while the server
 * is reachable; offline there's a "Later" (it asks again next launch).
 *
 * @param currentHandle the saved handle, or null while settings are still loading.
 * @param submit claims + saves through the view model; calls back null on success or the reason.
 * @return true while the picker is on screen (callers hold other launch dialogs back).
 */
@Composable
fun HandlePickerGate(
    currentHandle: String?,
    nameHint: String,
    chatId: () -> String,
    submit: (String, (String?) -> Unit) -> Unit
): Boolean {
    val context = LocalContext.current
    var show by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf<String?>(null) }
    var seed by remember { mutableStateOf<String?>(null) }
    var later by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(currentHandle) {
        val h = currentHandle ?: return@LaunchedEffect
        delay(2_500)   // let a restored name (backup / new phone) land first
        if (Handles.needsPick(h)) {
            reason = null; show = true; return@LaunchedEffect
        }
        when (val r = runCatching { Handles.ensure(context, h, chatId()) }.getOrNull()) {
            is Handles.Check.Taken -> {
                reason = "@${Handles.clean(h)} belongs to someone else now. Pick your own — it only takes a second."
                seed = r.suggest; show = true
            }
            is Handles.Check.Invalid -> { reason = null; show = true }
            else -> show = false   // yours, or offline/busy → try again next launch
        }
    }

    if (!show || later) return false
    HandlePickerDialog(
        reason = reason,
        seed = seed ?: Handles.clean(nameHint).takeIf { Handles.problem(it) == null },
        submit = submit,
        onDone = { show = false },
        onLater = { later = true }
    )
    return true
}

@Composable
private fun HandlePickerDialog(
    reason: String?,
    seed: String?,
    submit: (String, (String?) -> Unit) -> Unit,
    onDone: () -> Unit,
    onLater: () -> Unit
) {
    val context = LocalContext.current
    var input by rememberSaveable { mutableStateOf(seed.orEmpty()) }
    var status by remember { mutableStateOf<Handles.Check?>(null) }
    var checking by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableStateOf(0) }

    // Live check, debounced: rules instantly, the server after a short pause.
    LaunchedEffect(input, retry) {
        error = null
        val local = Handles.problem(input)
        if (input.isBlank()) { status = null; checking = false; return@LaunchedEffect }
        if (local != null) { status = Handles.Check.Invalid(local); checking = false; return@LaunchedEffect }
        checking = true
        delay(450)
        status = Handles.check(context, input)
        checking = false
    }

    val ok = status is Handles.Check.Free || status is Handles.Check.Yours
    val offline = status is Handles.Check.Offline
    val cs = MaterialTheme.colorScheme
    val good = Color(0xFF22C55E)

    Dialog(
        onDismissRequest = { /* a handle is required */ },
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false, usePlatformDefaultWidth = false)
    ) {
        Box(Modifier.fillMaxSize().imePadding().padding(20.dp), contentAlignment = Alignment.Center) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = cs.surface,
                tonalElevation = 6.dp,
                border = BorderStroke(1.dp, cs.outline.copy(alpha = 0.25f)),
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth().testTag("handle_picker")
            ) {
                Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Pick your @handle", fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = cs.onSurface)
                    Text(
                        reason ?: "It's how people find, message and mention you. Only you can have it — choose something that feels like you.",
                        fontSize = 14.sp, color = cs.onSurfaceVariant, lineHeight = 20.sp
                    )
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = Handles.clean(it) },
                        singleLine = true,
                        prefix = { Text("@", fontWeight = FontWeight.Bold, color = cs.primary) },
                        placeholder = { Text("yourname") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { if (ok && !saving) { saving = true; submit(input) { e -> saving = false; if (e == null) onDone() else error = e } } }),
                        supportingText = { Text("${input.length}/${Handles.MAX} · letters, numbers, _ and .") },
                        modifier = Modifier.fillMaxWidth().testTag("handle_input")
                    )

                    // Status line
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        when {
                            checking -> {
                                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                Text("Checking…", fontSize = 13.sp, color = cs.onSurfaceVariant)
                            }
                            error != null -> Text(error!!, fontSize = 13.sp, color = cs.error)
                            else -> when (val s = status) {
                                Handles.Check.Free -> Text("✓ @$input is free", fontSize = 13.sp, color = good, fontWeight = FontWeight.SemiBold)
                                Handles.Check.Yours -> Text("✓ @$input is already yours", fontSize = 13.sp, color = good, fontWeight = FontWeight.SemiBold)
                                is Handles.Check.Taken -> Text("@$input is taken", fontSize = 13.sp, color = cs.error)
                                is Handles.Check.Invalid -> Text(s.reason, fontSize = 13.sp, color = cs.error)
                                Handles.Check.Busy -> Text("Busy right now — try again in a minute", fontSize = 13.sp, color = cs.error)
                                Handles.Check.Offline -> Text("No connection. Names are checked online so nobody gets the same one.", fontSize = 13.sp, color = cs.error)
                                null -> Text(" ", fontSize = 13.sp)
                            }
                        }
                    }
                    (status as? Handles.Check.Taken)?.suggest?.let { sug ->
                        AssistChip(onClick = { input = sug }, label = { Text("Try @$sug") })
                    }

                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = {
                            saving = true
                            submit(input) { e -> saving = false; if (e == null) onDone() else error = e }
                        },
                        enabled = ok && !saving && !checking,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("handle_claim")
                    ) {
                        if (saving) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = cs.onPrimary)
                        else Text(if (input.isBlank()) "Claim your handle" else "Claim @$input", fontWeight = FontWeight.Bold)
                    }
                    if (offline) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { retry++ }) { Text("Try again") }
                            TextButton(onClick = onLater) { Text("Later") }
                        }
                    }
                }
            }
        }
    }
}
