package com.example.ui.components

import androidx.compose.foundation.border
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.ui.theme.IchigoCyan
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.ObsidianMemoryAmber
import com.example.ui.theme.ObsidianMutedText
import com.example.ui.theme.ObsidianPrimaryText
import com.example.ui.theme.YtEmerald
import com.example.ui.theme.YtRed
import com.example.util.triggerHapticPulse
import kotlinx.coroutines.delay

private val ProfileChromeBorder = Brush.linearGradient(
    listOf(
        Color.White.copy(alpha = 0.58f),
        Color(0xFF94A3B8).copy(alpha = 0.25f),
        IchigoCyan.copy(alpha = 0.52f)
    )
)

@Composable
fun ProfileIdentitySheet(
    absUid: String,
    shinobiHandle: String,
    avatarUri: String?,
    chatId: String,
    conversationCount: Int,
    totalSavedPins: Int,
    totalBoards: Int,
    onUpdateShinobiHandle: (String) -> Unit,
    onUpdateAvatarUri: (String) -> Unit,
    onOpenMessages: () -> Unit,
    onShowToast: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var handleInput by remember(shinobiHandle) { mutableStateOf(shinobiHandle) }
    var localToast by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(localToast) {
        if (!localToast.isNullOrBlank()) {
            delay(2300)
            localToast = null
        }
    }

    fun emitToast(msg: String) {
        localToast = msg
        onShowToast(msg)
    }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            onUpdateAvatarUri(uri.toString())
            emitToast("Profile avatar updated")
        }
    }

    EdgeToEdgeDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler(onBack = onDismiss)

      NeonAnimeTheme {
      NeonAnimeBackdrop(bannerRes = com.example.R.drawable.bg_nexus_pink, bannerHeight = 300.dp, bannerAlpha = 0.6f) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 4.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(NeonInk.PanelGlass)
                            .border(1.dp, NeonInk.Hairline, CircleShape)
                            .clickable(onClick = onDismiss)
                            .testTag("profile_sheet_close_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = NeonInk.TextHigh
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        NeonAccentTitle(lead = "Shinobi ", accent = "Identity", fontSize = 26.sp)
                        Text(
                            text = "Your profile & chat identity",
                            color = NeonInk.TextLow,
                            fontSize = 12.sp
                        )
                    }
                }

                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    // Hero Avatar & Handle Card
                    Surface(
                        shape = nexusCutShape(16.dp),
                        color = NeonInk.PanelGlass,
                        border = BorderStroke(
                            1.dp,
                            Brush.linearGradient(listOf(NeonInk.Magenta.copy(alpha = 0.6f), Color.White.copy(alpha = 0.05f), NeonInk.Cyan.copy(alpha = 0.6f)))
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(20.dp)
                        ) {
                            Box(
                                contentAlignment = Alignment.BottomEnd,
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(CircleShape)
                                    .clickable {
                                        triggerHapticPulse(context, 14L)
                                        avatarPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                        )
                                    }
                                    .testTag("profile_sheet_avatar_picker")
                            ) {
                                ProfileAvatar(
                                    avatarUri = avatarUri,
                                    displayName = shinobiHandle,
                                    size = 96.dp,
                                    borderWidth = 2.dp,
                                    borderColor = IchigoCyan,
                                    showBrandLogoFallback = true,
                                    contentDescription = "Profile Avatar",
                                    modifier = Modifier.fillMaxSize()
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = IchigoCyan,
                                    border = BorderStroke(1.5.dp, Color.Black),
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.AddPhotoAlternate,
                                            contentDescription = "Pick Avatar",
                                            tint = Color.Black,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = "@$shinobiHandle",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = ObsidianPrimaryText
                            )
                            Text(
                                text = "UID: ${absUid.ifBlank { "local" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = ObsidianMutedText
                            )

                            // Chat ID pill (tap to copy) — this is the ID friends use to message you.
                            Surface(
                                onClick = {
                                    clipboard.setText(AnnotatedString(chatId))
                                    emitToast("Copied chat ID @$chatId")
                                },
                                shape = RoundedCornerShape(50),
                                color = YtEmerald.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, YtEmerald.copy(alpha = 0.55f)),
                                modifier = Modifier.testTag("profile_chat_id_pill")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        tint = YtEmerald,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = "Chat ID: @$chatId",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = YtEmerald,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Stats Row: Pins, Boards & Humans
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                ProfileStatBox(
                                    icon = Icons.Rounded.Bookmarks,
                                    label = "Saved Pins",
                                    value = "$totalSavedPins",
                                    accent = IchigoCyan,
                                    modifier = Modifier.weight(1f)
                                )
                                ProfileStatBox(
                                    icon = Icons.Rounded.Dashboard,
                                    label = "Boards",
                                    value = "$totalBoards",
                                    accent = ObsidianMemoryAmber,
                                    modifier = Modifier.weight(1f)
                                )
                                ProfileStatBox(
                                    icon = Icons.Rounded.Group,
                                    label = "Chats",
                                    value = "$conversationCount",
                                    accent = YtEmerald,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    // Edit Shinobi Handle
                    Surface(
                        shape = nexusCutShape(12.dp),
                        color = Color(0xFF121826),
                        border = BorderStroke(1.dp, ProfileChromeBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(16.dp)
                        ) {
                            Text(
                                text = "UPDATE SHINOBI HANDLE",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = IchigoCyan
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedTextField(
                                    value = handleInput,
                                    onValueChange = { handleInput = it },
                                    singleLine = true,
                                    label = { Text("@handle (unique)") },
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedTextColor = ObsidianPrimaryText,
                                        unfocusedTextColor = ObsidianPrimaryText,
                                        focusedBorderColor = IchigoCyan,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.22f)
                                    ),
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        triggerHapticPulse(context, 12L)
                                        // The view model checks the name is free first and toasts the result.
                                        onUpdateShinobiHandle(handleInput)
                                    },
                                    shape = nexusCutShape(7.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = IchigoCyan,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier.height(50.dp)
                                ) {
                                    Icon(Icons.Rounded.Check, contentDescription = "Save handle", modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    // Direct Invite Link & Active Humans Shortcut
                    Button(
                        onClick = {
                            triggerHapticPulse(context, 14L)
                            val directInvite = "absolution://chat?user=$chatId"
                            clipboard.setText(AnnotatedString(directInvite))
                            emitToast("Copied chat invite link!")
                        },
                        shape = nexusCutShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = IchigoCyan,
                            contentColor = Color.Black
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("profile_copy_invite_btn")
                    ) {
                        Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Copy My Chat Invite Link", fontWeight = FontWeight.ExtraBold)
                    }

                    OutlinedButton(
                        onClick = {
                            triggerHapticPulse(context, 12L)
                            onDismiss()
                            onOpenMessages()
                        },
                        shape = nexusCutShape(10.dp),
                        border = BorderStroke(1.dp, ProfileChromeBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("profile_open_messages_btn")
                    ) {
                        Icon(Icons.Rounded.Group, contentDescription = null, tint = YtEmerald, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open Messages", color = ObsidianPrimaryText, fontWeight = FontWeight.Bold)
                    }
                }
            }

            ChromeToastOverlay(
                message = localToast,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 24.dp, vertical = 22.dp)
            )
        }
      }
      }
    }
}

@Composable
private fun ProfileStatBox(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = nexusCutShape(8.dp),
        color = Color(0xFF110B1E),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp)
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = ObsidianPrimaryText
            )
            Text(
                text = label,
                fontSize = 11.sp,
                color = ObsidianMutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
