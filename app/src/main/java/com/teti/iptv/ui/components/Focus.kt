package com.teti.iptv.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.teti.iptv.ui.device.tvFocusable

/**
 * Backwards-compatible clickable with TV focus feedback.
 * Delegates to ui/device tvFocusable (border + slight scale on focus).
 */
fun Modifier.tetiClickable(
    shape: Shape = RoundedCornerShape(12.dp),
    onClick: () -> Unit,
): Modifier =
    composed {
        this.tvFocusable(shape = shape, onClick = onClick)
    }
