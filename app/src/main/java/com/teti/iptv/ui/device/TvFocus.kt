package com.teti.iptv.ui.device

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.teti.iptv.ui.theme.TeTiSignal

/**
 * Shared Android TV / D-Pad focus treatment (ui/device layer).
 * Focused items get a visible border + slight scale; unfocused items stay flat.
 * Touch users are unaffected (focus simply never triggers).
 */
fun Modifier.tvFocusable(
    shape: Shape = RoundedCornerShape(12.dp),
    focusedScale: Float = 1.04f,
    onClick: () -> Unit,
): Modifier =
    composed {
        var focused by remember { mutableStateOf(false) }
        val scale by animateFloatAsState(
            targetValue = if (focused) focusedScale else 1f,
            label = "tvFocusScale",
        )
        this
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .onFocusChanged { focused = it.isFocused || it.hasFocus }
            .scale(scale)
            .border(
                width = if (focused) 2.dp else 0.dp,
                color = if (focused) TeTiSignal else Color.Transparent,
                shape = shape,
            ).clip(shape)
            .focusable()
            .clickable(onClick = onClick)
    }

/** Requests focus for [requester] once, ignoring failures (e.g. not yet laid out). */
@Composable
fun rememberTvFocusRequester(): FocusRequester = remember { FocusRequester() }

fun Modifier.tvFocusRequester(requester: FocusRequester): Modifier = this.focusRequester(requester)
