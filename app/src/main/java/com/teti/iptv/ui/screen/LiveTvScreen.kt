package com.teti.iptv.ui.screen

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarViewWeek
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemKey
import com.teti.iptv.data.local.entity.ChannelEntity
import com.teti.iptv.data.local.entity.EpgProgramEntity
import com.teti.iptv.ui.components.CategoryChipsRow
import com.teti.iptv.ui.components.ChannelRow
import com.teti.iptv.ui.components.EmptyHint
import com.teti.iptv.ui.components.ScreenHeading
import com.teti.iptv.ui.components.SyncErrorBanner
import com.teti.iptv.ui.theme.TeTiFaint
import com.teti.iptv.ui.theme.TeTiText
import com.teti.iptv.ui.theme.TeTiWhite
import com.teti.iptv.ui.viewmodel.LiveTvViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * Canlı TV listesi. Her satırda o anki program, saat aralığı ve ilerleme çubuğu; EPG görünen
 * satırlar için tek sorguda alınır. Satırdan kanal gizlenebilir veya favorilere eklenebilir.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiveTvScreen(
    onPlayChannel: (ChannelEntity) -> Unit,
    onOpenGuide: () -> Unit,
    viewModel: LiveTvViewModel = hiltViewModel(),
) {
    val activeProfile by viewModel.activeProfile.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val selectedCategory by viewModel.selectedCategory.collectAsState()
    val isRefreshing by viewModel.isRefreshing.collectAsState()
    val syncError by viewModel.syncError.collectAsState()
    val epgVersion by viewModel.epgVersion.collectAsState()
    val lite by viewModel.liteMode.collectAsState()
    val channels = viewModel.channelsPaging.collectAsLazyPagingItems()
    val listState = rememberLazyListState()

    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            delay(30_000)
            value = System.currentTimeMillis()
        }
    }
    // Görünen satırlar, saat veya EPG değişince programları toplu yenile.
    val programs by produceState(emptyMap<String, EpgProgramEntity>(), channels.itemCount, epgVersion, now / 60_000) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.map { it.index } }
            .distinctUntilChanged()
            .collect { indices ->
                val visible = indices.mapNotNull { i -> if (i < channels.itemCount) channels.peek(i) else null }
                value = value + viewModel.nowPlaying(visible)
            }
    }

    Column(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScreenHeading(title = "Canlı TV", subtitle = activeProfile?.name ?: "Profil bekleniyor", modifier = Modifier.weight(1f))
            if (activeProfile != null) {
                IconButton(onClick = onOpenGuide, modifier = Modifier.padding(end = 8.dp)) {
                    Icon(Icons.Default.CalendarViewWeek, contentDescription = "TV rehberi", tint = TeTiText)
                }
            }
        }
        if (activeProfile == null) {
            EmptyHint("Lütfen Ayarlar sekmesinden bir profil ekleyin.")
            return
        }

        CategoryChipsRow(
            categories = categories,
            selectedCategory = selectedCategory,
            onSelectCategory = { viewModel.selectCategory(it) },
        )
        SyncErrorBanner(message = syncError, onRetry = viewModel::refresh, onDismiss = viewModel::dismissSyncError)

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = viewModel::refresh,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(count = channels.itemCount, key = channels.itemKey { it.streamId }, contentType = { "channel" }) { index ->
                    val channel = channels[index] ?: return@items
                    ChannelRow(
                        channel = channel,
                        program = programs[channel.streamId],
                        nowMs = now,
                        onClick = { onPlayChannel(channel) },
                        lite = lite,
                    ) {
                        IconButton(onClick = { viewModel.hideChannel(channel) }, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.Default.VisibilityOff, contentDescription = "Kanalı gizle", tint = TeTiFaint)
                        }
                        IconButton(onClick = { viewModel.toggleFavorite(channel) }, modifier = Modifier.size(44.dp)) {
                            Icon(
                                if (channel.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = if (channel.isFavorite) "Favorilerden çıkar" else "Favorilere ekle",
                                tint = if (channel.isFavorite) TeTiWhite else TeTiFaint,
                            )
                        }
                    }
                }
                if (channels.loadState.append is LoadState.Loading) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = TeTiWhite, strokeWidth = 2.dp)
                        }
                    }
                }
                if (channels.loadState.refresh is LoadState.NotLoading && channels.itemCount == 0) {
                    item { Text("Bu kategoride kanal yok.", color = TeTiFaint, modifier = Modifier.padding(16.dp)) }
                }
            }
        }
    }
}
