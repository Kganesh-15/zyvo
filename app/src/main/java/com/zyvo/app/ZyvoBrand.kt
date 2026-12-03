package com.zyvo.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ZyvoBrandMark(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(Brush.linearGradient(listOf(ZyvoPurple, ZyvoBlue, ZyvoPink))),
        contentAlignment = Alignment.Center
    ) {
        Text(
            "Z",
            color = Color.White,
            fontSize = (size.value * 0.58f).sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-2).sp
        )
        Box(
            Modifier
                .align(Alignment.TopEnd)
                .padding(size * 0.18f)
                .size(size * 0.1f)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

@Composable
internal fun ZyvoBrandLockup(size: Dp = 40.dp, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ZyvoBrandMark(size)
        Text(
            "Zyvo",
            color = ZyvoTextPrimary,
            fontSize = (size.value * 0.48f).sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(start = 10.dp)
        )
    }
}
