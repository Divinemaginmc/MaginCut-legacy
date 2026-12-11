package com.example.ui.maginx

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.engine.studio.absEditable
import java.io.File

/** Default question sent with a Lens photo when the box is empty. */
const val MAGINX_LENS_PROMPT = "What is in this photo? Read any text and tell me what matters."

/**
 * v-2:5 MAGIN-X composer: rounded glass box like Google's AI chat.
 *  ＋  → photo/video from the gallery, or take a photo
 *  🎤  → speech to text (system recogniser), the words land in the box
 *  Lens → camera; MaginVision reads the photo straight away
 *  ↑  → blue send circle that lights up when there is something to send
 */
@Composable
fun MaginXComposer(
    value: String,
    onValueChange: (String) -> Unit,
    attachedUri: String?,
    onAttach: (String?) -> Unit,
    busy: Boolean,
    onSend: () -> Unit,
    /** Lens: called with the captured photo; the host sends it right away. */
    onLens: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var plusOpen by remember { mutableStateOf(false) }
    /** Where the camera writes; kept across rotation. Second value: true = Lens (auto-send). */
    var pendingCamera by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingLens by rememberSaveable { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onAttach(uri.toString())
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val target = pendingCamera
        if (ok && target != null) {
            if (pendingLens) onLens(target) else onAttach(target)
        }
        pendingCamera = null
    }
    fun launchCamera(lens: Boolean) {
        runCatching {
            val dir = File(context.cacheDir, "maginx").apply { mkdirs() }
            val f = File(dir, "cam_${System.currentTimeMillis()}.jpg")
            val uri: Uri = FileProvider.getUriForFile(context, context.packageName + ".fileprovider", f)
            pendingCamera = uri.toString()
            pendingLens = lens
            camera.launch(uri)
        }.onFailure { Toast.makeText(context, "Camera isn't available", Toast.LENGTH_SHORT).show() }
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera(pendingLens)
        else Toast.makeText(context, "Camera permission is needed for Lens", Toast.LENGTH_SHORT).show()
    }
    fun openCamera(lens: Boolean) {
        pendingLens = lens
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) launchCamera(lens)
        else cameraPermission.launch(Manifest.permission.CAMERA)
    }
    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val heard = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!heard.isNullOrBlank()) onValueChange(if (value.isBlank()) heard else "$value $heard")
    }
    fun openMic() {
        runCatching {
            speech.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_PROMPT, "Ask MAGIN-X…")
            )
        }.onFailure { Toast.makeText(context, "Speech input isn't available on this phone", Toast.LENGTH_SHORT).show() }
    }

    val canSend = (value.isNotBlank() || !attachedUri.isNullOrBlank()) && !busy
    val shape = RoundedCornerShape(28.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaginXInk.Glass)
            .border(1.dp, MaginXInk.Hairline, shape)
            .padding(start = 8.dp, end = 8.dp, top = 6.dp, bottom = 8.dp)
            .absEditable("maginx.composer", "MAGIN-X composer")
            .testTag("assistant_bottom_input_bar")
    ) {
        if (!attachedUri.isNullOrBlank()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(start = 6.dp, top = 4.dp)
            ) {
                AsyncImage(
                    model = ImageRequest.Builder(context).data(attachedUri).build(),
                    imageLoader = com.example.ui.chat.ChatImages.loader(context),
                    contentDescription = "Attached image preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                )
                val isVideo = runCatching { context.contentResolver.getType(Uri.parse(attachedUri))?.startsWith("video/") == true }.getOrDefault(false)
                Text(
                    if (isVideo) "Video ready: MAGIN-X will watch the key frames" else "Photo ready for MAGIN-X vision 👁",
                    color = MaginXInk.TextLow,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(30.dp).clip(CircleShape).clickable { onAttach(null) }
                ) { Icon(Icons.Rounded.Close, contentDescription = "Remove attachment", tint = MaginXInk.TextLow, modifier = Modifier.size(16.dp)) }
            }
        }

        TextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text("Ask anything", color = MaginXInk.TextLow, maxLines = 1) },
            maxLines = 6,
            enabled = !busy,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaginXInk.Text),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
                cursorColor = MaginXInk.Blue,
                focusedTextColor = MaginXInk.Text,
                unfocusedTextColor = MaginXInk.Text,
                disabledTextColor = MaginXInk.TextLow
            ),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { if (canSend) onSend() }),
            modifier = Modifier.fillMaxWidth().testTag("assistant_prompt_input")
        )

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box {
                ComposerIcon(Icons.Rounded.Add, "Attach", enabled = !busy, tag = "assistant_attach_image_btn") { plusOpen = true }
                DropdownMenu(expanded = plusOpen, onDismissRequest = { plusOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Photo or video") },
                        leadingIcon = { Icon(Icons.Rounded.PhotoLibrary, contentDescription = null) },
                        onClick = {
                            plusOpen = false
                            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Take a photo") },
                        leadingIcon = { Icon(Icons.Rounded.CameraAlt, contentDescription = null) },
                        onClick = { plusOpen = false; openCamera(lens = false) }
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            ComposerIcon(Icons.Rounded.Mic, "Speak", enabled = !busy, tag = "maginx_mic_btn") { openMic() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(enabled = !busy) { openCamera(lens = true) }
                    .testTag("maginx_lens_btn")
            ) {
                // Lens mark: a rounded square "viewfinder" with a dot, in the MAGIN-X colours.
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(22.dp)
                        .border(2.dp, androidx.compose.ui.graphics.Brush.sweepGradient(MaginXInk.Orb), RoundedCornerShape(7.dp))
                ) { Box(Modifier.size(7.dp).clip(CircleShape).background(MaginXInk.Blue)) }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(if (canSend) MaginXInk.SendBlue else MaginXInk.GlassHigh)
                    .clickable(enabled = canSend, onClick = onSend)
                    .testTag("assistant_send_button")
            ) {
                if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = MaginXInk.Blue)
                else Icon(
                    Icons.AutoMirrored.Rounded.Send,
                    contentDescription = "Send",
                    tint = if (canSend) Color.White else MaginXInk.TextLow,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

@Composable
private fun ComposerIcon(icon: ImageVector, label: String, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag)
    ) {
        Icon(icon, contentDescription = label, tint = if (enabled) MaginXInk.Text else MaginXInk.TextLow, modifier = Modifier.size(22.dp))
    }
}
