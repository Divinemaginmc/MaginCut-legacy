package com.example.mesh

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** "☁ Mesh sync" status pill for Settings → Account. */
@Composable
fun MeshStatusLine(modifier: Modifier = Modifier) {
    val status by MeshSync.status.collectAsState()
    val peers by MeshSync.peers.collectAsState()
    val (color, label) = when (status) {
        MeshSync.Status.SIGNED_IN -> Color(0xFF7DFF3A) to
            if (peers > 0) "Gun mesh synced · $peers relay${if (peers == 1) "" else "s"} · chats, Aura, XP, Vault follow your account"
            else "Gun mesh account open · offline cache, syncs when a relay is reachable"
        MeshSync.Status.CONNECTING -> Color(0xFF2EF2E2) to "Gun mesh connecting to your account…"
        MeshSync.Status.OFFLINE -> Color(0xFFFFB13A) to "Gun mesh offline · everything is cached on this phone, will retry"
        MeshSync.Status.GUEST -> Color(0xFFFF7AC1) to "Sign in with Google to sync across devices"
        MeshSync.Status.OFF -> Color(0xFF8A8FA8) to "Gun mesh starting…"
    }
    val pulse by rememberInfiniteTransition(label = "mesh").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "meshPulse"
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(color.copy(alpha = 0.10f), RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier
                .size(8.dp)
                .alpha(if (status == MeshSync.Status.CONNECTING) pulse else 1f)
                .background(color, CircleShape)
        )
        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
