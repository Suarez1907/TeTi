package com.teti.iptv.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.size.Size
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.EpgProgramEntity
import com.teti.iptv.ui.theme.TeTiBorder
import com.teti.iptv.ui.theme.TeTiFaint
import com.teti.iptv.ui.theme.TeTiGlass
import com.teti.iptv.ui.theme.TeTiInk
import com.teti.iptv.ui.theme.TeTiMuted
import com.teti.iptv.ui.theme.TeTiRed
import com.teti.iptv.ui.theme.TeTiText
import com.teti.iptv.ui.theme.TeTiWhite
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saat biçimlendirici bir kez kurulur (her yeniden çizimde değil). */
@Composable
fun rememberClockFormat(): SimpleDateFormat = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }

fun SimpleDateFormat.clock(ms: Long): String = format(Date(ms))

fun programProgress(
    program: EpgProgramEntity,
    nowMs: Long,
): Float {
    val total = (program.endTimeMs - program.startTimeMs).coerceAtLeast(1L)
    return ((nowMs - program.startTimeMs).toFloat() / total).coerceIn(0f, 1f)
}

@Composable
fun LiveDot(
    modifier: Modifier = Modifier,
    size: Dp = 7.dp,
) {
    Box(modifier.size(size).clip(CircleShape).background(TeTiRed))
}

@Composable
fun ThinProgress(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 3.dp,
) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(TeTiBorder)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height).background(TeTiRed))
    }
}

@Composable
fun PillChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier =
            modifier
                .heightIn(min = 36.dp)
                .tetiClickable(shape = shape, onClick = onClick)
                .background(if (selected) TeTiWhite else Color.Transparent, shape)
                .border(1.dp, if (selected) TeTiWhite else TeTiBorder, shape)
                .padding(horizontal = 14.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (selected) TeTiInk else TeTiText, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

/**
 * Logo görünüm boyutunda istenir (Coil kaynağı bu boyuta küçültür); hafif modda daha da küçük.
 */
@Composable
fun ChannelLogo(
    name: String,
    logoUrl: String?,
    size: Dp,
    lite: Boolean = false,
) {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { (if (lite) size / 2 else size).roundToPx() }
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(TeTiInk).border(1.dp, TeTiBorder, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (!logoUrl.isNullOrBlank()) {
            AsyncImage(
                model = remember(logoUrl, px) { ImageRequest.Builder(context).data(logoUrl).size(Size(px, px)).build() },
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(size - 10.dp),
            )
        } else {
            Text(name.take(2).uppercase(Locale.getDefault()), color = TeTiText, style = MaterialTheme.typography.labelLarge)
        }
    }
}

/** Kanal satırı: logo, ad, o anki program, saat aralığı ve ilerleme. */
@Composable
fun ChannelRow(
    channel: ChannelEntity,
    program: EpgProgramEntity?,
    nowMs: Long,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    lite: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val format = rememberClockFormat()
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .tetiClickable(shape = shape, onClick = onClick)
                .background(TeTiGlass, shape)
                .then(if (highlighted) Modifier.border(1.dp, TeTiWhite, shape) else Modifier)
                .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogo(channel.name, channel.logoUrl, 48.dp, lite)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (program != null) {
                    LiveDot(size = 6.dp)
                    Spacer(Modifier.width(6.dp))
                }
                Text(channel.name, color = TeTiText, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (program != null) {
                Text(program.title, color = TeTiText.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${format.clock(program.startTimeMs)} - ${format.clock(program.endTimeMs)}", color = TeTiMuted, style = MaterialTheme.typography.labelMedium)
                    Spacer(Modifier.width(8.dp))
                    ThinProgress(programProgress(program, nowMs), Modifier.weight(1f))
                }
            } else {
                Text(channel.categoryName, color = TeTiFaint, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
    }
}
