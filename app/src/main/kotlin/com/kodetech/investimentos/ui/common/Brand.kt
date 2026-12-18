package com.kodetech.investimentos.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kodetech.investimentos.R

/** One size for every main action button: full width, 52dp tall. */
val ButtonHeight = 52.dp
fun Modifier.actionButton(): Modifier = fillMaxWidth().heightIn(min = ButtonHeight)

/** Centered content stops growing past this width on tablets and landscape. */
val ContentMaxWidth = 480.dp
fun Modifier.contentWidth(): Modifier = widthIn(max = ContentMaxWidth).fillMaxWidth()

/** The launcher icon in the app: the piggy bank on the brand color, decorative. */
@Composable
fun AppMark(size: Dp = 88.dp) = Box(
    Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(colorResource(R.color.ic_launcher_background)),
    contentAlignment = Alignment.Center,
) {
    // the 108dp adaptive canvas; its glyph sits in the middle 2/3
    Icon(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, Modifier.requiredSize(size * 1.5f), tint = Color.Unspecified) // the drawable's own white
}
