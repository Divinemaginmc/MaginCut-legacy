package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Teaser for the next big Absolution feature (owner's idea, 5 Dec 2026): an AI that remembers your plans, your
 * emotions and your days, even the terrible ones, and brings them back when they matter. Not built yet.
 */
@Composable
fun ComingSoonLifeMemoryCard(modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brush.linearGradient(listOf(Color(0xFF1B1030), Color(0xFF0E1B2E))))
            .border(1.dp, Color(0x557C5CFF), shape)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("🧠", fontSize = 22.sp)
            Spacer(Modifier.width(10.dp))
            Text("MAGIN X Life Memory", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(
                "COMING SOON", color = Color(0xFF0B0B0F), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFB9A6FF)).padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Text(
            "An AI that remembers your plans, your emotions and your days, even the terrible ones. It notices patterns, " +
                "reminds you what you promised yourself and brings the right memory back when you need it.",
            color = Color(0xFFC9C3DA), fontSize = 13.sp, lineHeight = 18.sp
        )
    }
}
