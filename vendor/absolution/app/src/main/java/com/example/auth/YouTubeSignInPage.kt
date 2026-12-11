package com.example.auth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.ui.components.GlassSurface
import com.example.ui.components.GlowingBrandLogo
import com.example.ui.components.ProfileAvatar
import com.example.ui.components.nexusCutShape
import kotlinx.coroutines.delay

private val YtRed = Color(0xFFFF0033)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Modern "Sync YouTube" sign-in page, in the same style as the app's own Google sign-in (Credential
 * Manager account sheet, glass cards, cut corners), replacing the embedded Google web form that Google
 * often refuses inside WebViews.
 *
 * Flow: 1) Google account (the main app's sign-in) → 2) YouTube read-only access (native consent sheet;
 * browser OAuth as fallback) → 3) the in-app player (silent web login, else Google's page pre-filled).
 * Shown in its own window, so nothing here touches the YouTube WebView's layers.
 */
@Composable
fun YouTubeSignInPage(
    playerSignedIn: Boolean,
    onSignInPlayer: () -> Unit,
    onUseWebPage: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val activity = remember(ctx) { ctx.findActivity() }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // Credential Manager and the consent sheet need the Activity, not the dialog's context.
        CompositionLocalProvider(LocalContext provides (activity ?: ctx)) {
            SignInBody(activity, playerSignedIn, onSignInPlayer, onUseWebPage, onOpenPlaylist, onDismiss)
        }
    }
}

@Composable
private fun SignInBody(
    activity: Activity?,
    playerSignedIn: Boolean,
    onSignInPlayer: () -> Unit,
    onUseWebPage: () -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val cs = MaterialTheme.colorScheme
    val status by YouTubeAuth.status.collectAsState()
    val playlists by YouTubeAuth.playlists.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val email = remember(status, refresh) { YouTubeAccountLink.appAccountEmail(ctx) }
    val access = remember(status, refresh) { YouTubeAuth.isConnected(ctx) }
    val step = YouTubeSyncStep.of(email != null, access, playerSignedIn)

    LaunchedEffect(status) { if (status.isNotBlank()) busy = false; refresh++ }
    LaunchedEffect(busy) { if (busy) { delay(20_000); busy = false } }

    // Entrance: the sheet rises with a soft spring.
    val rise = remember { Animatable(1f) }
    LaunchedEffect(Unit) { rise.animateTo(0f, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)) }

    fun grantAccess() {
        error = null
        busy = true
        val a = activity
        if (a != null) YouTubeAuth.connectAfterSignIn(a, allowUi = true) else YouTubeAuth.startSupabaseOAuth(ctx)
    }

    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth()
                .graphicsLayer { translationY = rise.value * size.height; alpha = 1f - rise.value * 0.6f }
                .background(
                    Brush.verticalGradient(listOf(cs.primary.copy(alpha = 0.22f), cs.surface, cs.surface), endY = 900f),
                    RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                )
                .background(cs.surface.copy(alpha = 0.92f), RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                .border(1.dp, cs.primary.copy(alpha = 0.35f), RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .navigationBarsPadding()
                .heightIn(max = 760.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp)
                .testTag("youtube_signin_page"),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(Modifier.width(42.dp).height(4.dp).background(cs.onSurface.copy(alpha = 0.25f), CircleShape))

            SyncHero()

            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    if (step == YouTubeSyncStep.DONE) "YouTube is synced" else "Sync YouTube",
                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = cs.onSurface,
                )
                Text(
                    "One Google account for Absolution and YouTube: your playlists here, signed in while you watch.",
                    style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant, textAlign = TextAlign.Center,
                )
            }

            Stepper(step)

            // ── The account card: the action for the current step ─────────────────────────────────────
            GlassSurface(shape = nexusCutShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (email != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            ProfileAvatar(avatarUri = null, displayName = email, size = 42.dp, borderWidth = 2.dp, borderColor = cs.primary)
                            Column(Modifier.weight(1f)) {
                                Text("Signed in to Absolution", style = MaterialTheme.typography.labelMedium, color = cs.onSurfaceVariant)
                                Text(email, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (access) Text("✓", style = MaterialTheme.typography.titleLarge, color = Color(0xFF3DDC84))
                        }
                    }
                    AnimatedContent(targetState = step, transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(120)) }, label = "yt_step") { s ->
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            when (s) {
                                YouTubeSyncStep.ACCOUNT -> {
                                    // Exactly the main app's sign-in: Credential Manager's Google account sheet.
                                    // It also asks for YouTube access right after (onGoogleSignInClicked).
                                    GoogleSignInButton(
                                        onAuthSuccess = { refresh++; busy = true },
                                        onAuthError = { error = it },
                                        label = "Continue with Google",
                                        modifier = Modifier.testTag("youtube_signin_google"),
                                    )
                                }
                                YouTubeSyncStep.ACCESS -> PrimaryAction(
                                    if (busy) null else "Continue as ${YouTubeSyncStep.shortName(email) ?: "you"}",
                                    "youtube_signin_access",
                                ) { grantAccess() }
                                YouTubeSyncStep.PLAYER -> {
                                    PrimaryAction("Sign in the YouTube player", "youtube_signin_player") { onSignInPlayer(); onDismiss() }
                                    Text(
                                        "Signs the in-app YouTube in with the same account, silently when Google allows it.",
                                        style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant,
                                    )
                                }
                                YouTubeSyncStep.DONE -> PrimaryAction("Done", "youtube_signin_done", onDismiss)
                            }
                        }
                    }
                    if (busy && step != YouTubeSyncStep.ACCOUNT) Text("Waiting for Google…", style = MaterialTheme.typography.labelMedium, color = cs.primary)
                    (error ?: status.takeIf { it.isNotBlank() && !busy })?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium, color = if (error != null) cs.error else cs.onSurfaceVariant)
                    }
                }
            }

            // ── Synced playlists ────────────────────────────────────────────────────────────────────
            if (access && playlists.isNotEmpty()) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("YOUR PLAYLISTS · ${playlists.size}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = cs.primary)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        playlists.take(12).forEach { pl ->
                            Surface(
                                onClick = { YouTubeSyncStep.playlistUrl(pl.id)?.let { onOpenPlaylist(it); onDismiss() } },
                                shape = nexusCutShape(9.dp), color = cs.surfaceContainerHigh,
                                modifier = Modifier.width(150.dp).testTag("youtube_signin_playlist"),
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Icon(Icons.Rounded.VideoLibrary, null, tint = YtRed, modifier = Modifier.size(20.dp))
                                    Text(pl.title, style = MaterialTheme.typography.labelLarge, color = cs.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    Text("${pl.count} videos", style = MaterialTheme.typography.labelSmall, color = cs.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            // ── What you get ───────────────────────────────────────────────────────────────────────
            if (step != YouTubeSyncStep.DONE) {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Feature(Icons.Rounded.VideoLibrary, "Your playlists in Absolution", "Watch Later, Liked and your own lists, ready to Star into Memories.")
                    Feature(Icons.Rounded.PlayCircle, "Signed in while you watch", "The in-app player remembers your account.")
                    Feature(Icons.Rounded.Lock, "Read-only", "Absolution never posts, likes or subscribes for you.")
                }
            }

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                if (access) TextButton(onClick = { YouTubeAuth.signOut(ctx); refresh++ }) { Text("Disconnect", color = cs.onSurfaceVariant) }
                else TextButton(onClick = { onUseWebPage(); onDismiss() }, modifier = Modifier.testTag("youtube_signin_webpage")) { Text("Use Google's web page", color = cs.onSurfaceVariant) }
                TextButton(onClick = onDismiss, modifier = Modifier.testTag("youtube_signin_later")) { Text("Not now", color = cs.onSurfaceVariant) }
            }
        }
    }
}

/** App logo ⇄ YouTube, with a slowly turning sync ring between them. */
@Composable
private fun SyncHero() {
    val spin = rememberInfiniteTransition(label = "sync").animateFloat(0f, 360f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Restart), label = "spin")
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        GlowingBrandLogo(size = 64.dp, cornerRadius = 18.dp)
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Sync, null, tint = cs.primary, modifier = Modifier.size(28.dp).graphicsLayer { rotationZ = -spin.value })
        }
        Canvas(Modifier.size(64.dp)) {
            val w = size.width; val h = size.height * 0.72f; val top = (size.height - h) / 2f
            drawRoundRect(YtRed, Offset(0f, top), Size(w, h), androidx.compose.ui.geometry.CornerRadius(h * 0.28f))
            val tri = Path().apply { moveTo(w * 0.41f, top + h * 0.3f); lineTo(w * 0.66f, top + h * 0.5f); lineTo(w * 0.41f, top + h * 0.7f); close() }
            drawPath(tri, Color.White)
        }
    }
}

@Composable
private fun Stepper(step: YouTubeSyncStep) {
    val cs = MaterialTheme.colorScheme
    val current = YouTubeSyncStep.steps.indexOf(step).let { if (it < 0) YouTubeSyncStep.steps.size else it }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        YouTubeSyncStep.steps.forEachIndexed { i, s ->
            val done = i < current
            val now = i == current
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(
                    Modifier.size(28.dp).background(if (done) Color(0xFF3DDC84) else if (now) cs.primary else cs.surfaceContainerHighest, CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Text(if (done) "✓" else "${i + 1}", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = if (done || now) Color.White else cs.onSurfaceVariant) }
                Text(s.title, style = MaterialTheme.typography.labelMedium, fontWeight = if (now) FontWeight.Bold else FontWeight.Normal, color = if (now) cs.onSurface else cs.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun PrimaryAction(label: String?, tag: String, onClick: () -> Unit) {
    Button(
        onClick = { if (label != null) onClick() },
        shape = nexusCutShape(10.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary, contentColor = Color.White),
        modifier = Modifier.fillMaxWidth().height(54.dp).testTag(tag),
    ) {
        if (label == null) CircularProgressIndicator(modifier = Modifier.size(22.dp), color = Color.White, strokeWidth = 2.5.dp)
        else Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, subtitle: String) {
    val cs = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Surface(color = cs.primaryContainer, shape = nexusCutShape(7.dp), modifier = Modifier.size(36.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = cs.onPrimaryContainer, modifier = Modifier.size(18.dp)) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = cs.onSurface)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
        }
    }
}
