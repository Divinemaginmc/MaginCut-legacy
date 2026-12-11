package com.example.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** Where the open chat's header ends and its input bar starts (px), plus whether the user is typing. */
class ChatLayoutController {
    var typing by mutableStateOf(false)
    /** Y (px) of the top edge of the message input bar. */
    var inputTopPx by mutableFloatStateOf(0f)
    /** Y (px) of the bottom of the header. */
    var headerBottomPx by mutableFloatStateOf(0f)
}

@Composable
fun rememberChatLayout(): ChatLayoutController = remember { ChatLayoutController() }
