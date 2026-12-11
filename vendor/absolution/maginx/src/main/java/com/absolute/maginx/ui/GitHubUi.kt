package com.absolute.maginx.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.absolute.maginx.MxViewModel

/** Prefilled "new token" page: classic token, repo + read:user, named MAGIN X. */
const val GITHUB_NEW_TOKEN_URL = "https://github.com/settings/tokens/new?description=MAGIN%20X&scopes=repo,read:user"

/** Shown everywhere a GitHub sign-in is offered (Settings → GitHub, the chat's "Sign in to GitHub" chip). */
@Composable
fun GitHubDialog(vm: MxViewModel) {
    if (!vm.githubDialog) return
    val uri = LocalUriHandler.current
    val clip = LocalClipboardManager.current
    var token by remember { mutableStateOf("") }
    LaunchedEffect(vm.githubLogin) { vm.refreshGithubQuota() }
    AlertDialog(
        onDismissRequest = { vm.githubDialog = false },
        containerColor = Pro.Card,
        title = { Text(if (vm.githubLogin.isNotBlank()) "GitHub" else "Sign in to GitHub", color = Mx.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (vm.githubLogin.isNotBlank() && vm.githubDevice == null) {
                    Text("Signed in as @${vm.githubLogin}", color = Pro.Green, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("MAGIN X reads repos, searches code and can open issues for you, with 5,000 GitHub requests an hour.", color = Mx.Sub, fontSize = 13.sp)
                } else {
                    if (vm.githubLogin.isNotBlank()) Text(
                        "Approve the extra permission on GitHub (for example Codespaces for the AI's Linux). You stay signed in as @${vm.githubLogin}.",
                        color = Mx.Sub, fontSize = 13.sp
                    ) else Text(
                        "Without signing in, GitHub allows only 60 requests an hour, shared with everyone on your network, so repo tools " +
                            "stop working quickly. Signed in: 5,000 an hour, your private repos, code search and creating issues.",
                        color = Mx.Sub, fontSize = 13.sp
                    )
                    val dev = vm.githubDevice
                    if (dev != null) {
                        Text("Enter this code on GitHub:", color = Mx.Text, fontSize = 13.sp)
                        Text(
                            dev.userCode, color = Color.Black, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color.White)
                                .clickable { clip.setText(AnnotatedString(dev.userCode)); vm.toast = "Code copied" }.padding(vertical = 10.dp)
                        )
                        Text("Tap the code to copy it. Waiting for you to approve on GitHub…", color = Mx.Faint, fontSize = 12.sp)
                        TextButton(onClick = { clip.setText(AnnotatedString(dev.userCode)); uri.openUri(dev.verifyUrl) }) { Text("Open GitHub again") }
                    } else if (vm.githubClientId.isNotBlank()) {
                        Text(
                            "Sign in with GitHub", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(if (vm.githubBusy) Mx.Pill else Color.White)
                                .clickable(enabled = !vm.githubBusy) { vm.startGithubDevice { u -> runCatching { uri.openUri(u) } } }
                                .padding(vertical = 12.dp)
                        )
                        Text("Or use a token instead:", color = Mx.Faint, fontSize = 12.sp)
                    }
                    if (dev == null) {
                        Text("1. Create a token (the page is filled in for you: scroll down and tap Generate token).", color = Mx.Sub, fontSize = 13.sp)
                        TextButton(onClick = { runCatching { uri.openUri(GITHUB_NEW_TOKEN_URL) } }) { Text("Create a token on GitHub") }
                        Text("2. Copy it and paste it here:", color = Mx.Sub, fontSize = 13.sp)
                        MxField(token, { token = it }, "ghp_… or github_pat_…", password = true)
                    }
                }
                if (vm.githubMsg.isNotBlank()) Text(vm.githubMsg, color = if (vm.githubBusy) Mx.Sub else Mx.Danger, fontSize = 12.sp)
                if (vm.githubQuota.isNotBlank()) Text(vm.githubQuota + if (vm.githubLogin.isBlank()) " (this network, not signed in)" else "", color = Mx.Faint, fontSize = 12.sp)
            }
        },
        confirmButton = {
            when {
                vm.githubDevice != null -> Unit
                vm.githubLogin.isNotBlank() -> TextButton(onClick = { vm.githubDialog = false }) { Text("Done") }
                else -> TextButton(enabled = token.isNotBlank() && !vm.githubBusy, onClick = { vm.saveGithubToken(token) }) { Text("Save") }
            }
        },
        dismissButton = {
            when {
                vm.githubDevice != null -> TextButton(onClick = { vm.cancelGithubDevice() }) { Text("Cancel") }
                vm.githubLogin.isNotBlank() -> TextButton(onClick = { vm.signOutGithub() }) { Text("Sign out", color = Mx.Danger) }
                else -> TextButton(onClick = { vm.githubDialog = false }) { Text("Close") }
            }
        }
    )
}

/** "Allow MAGIN X to …?" before a plugin sends, posts, deletes, pays or pushes anything. */
@Composable
fun ToolConfirmDialog(vm: MxViewModel) {
    val c = vm.toolConfirm ?: return
    AlertDialog(
        onDismissRequest = { vm.answerToolConfirm(false) },
        containerColor = Pro.Card,
        title = { Text("Allow this action?", color = Mx.Text) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${c.plugin} wants to run ${c.tool.replace('_', ' ')}.", color = Mx.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                if (c.details.isNotBlank()) {
                    Text(
                        c.details, color = Mx.Sub, fontSize = 13.sp, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Mx.Pill).padding(10.dp)
                    )
                }
                Text("This changes something outside MAGIN X (it can send, post, delete or buy). Nothing happens unless you allow it.", color = Mx.Faint, fontSize = 12.sp)
            }
        },
        confirmButton = { TextButton(onClick = { vm.answerToolConfirm(true) }) { Text("Allow", color = Pro.Green) } },
        dismissButton = { TextButton(onClick = { vm.answerToolConfirm(false) }) { Text("Don't allow", color = Mx.Sub) } }
    )
}
