package com.teti.iptv.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.teti.iptv.data.local.entity.SeriesEntity
import com.teti.iptv.data.local.entity.VodEntity
import com.teti.iptv.data.local.entity.PlaylistProfileEntity
import com.teti.iptv.data.local.entity.PlaylistType
import com.teti.iptv.domain.model.XtreamEpisode
import com.teti.iptv.domain.model.XtreamSeason
import com.teti.iptv.domain.model.XtreamSeriesInfoResponse
import com.teti.iptv.repository.IptvRepository
import com.teti.iptv.repository.RatingRepository
import com.teti.iptv.repository.ProfileRepository
import com.teti.iptv.repository.PlaybackKind
import com.teti.iptv.repository.PlaybackTarget
import com.teti.iptv.billing.EntitlementRepository
import com.teti.iptv.billing.FeatureGate
import com.teti.iptv.billing.ProFeature
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class DetailViewModel @Inject constructor(
    private val repository: IptvRepository,
    private val ratingRepository: RatingRepository,
    private val profileRepository: ProfileRepository,
    private val entitlementRepository: EntitlementRepository,
) : ViewModel() {

    /** TMDB zenginleştirme Pro özelliğidir. */
    private fun tmdbAllowed(): Boolean =
        FeatureGate.isAllowed(ProFeature.TMDB_ENRICHMENT, entitlementRepository.current().isActive())

    enum class DetailStatus { Loading, Ready, Missing }

    private val _vod = MutableStateFlow<VodEntity?>(null)
    val vod: StateFlow<VodEntity?> = _vod.asStateFlow()

    private val _vodStatus = MutableStateFlow(DetailStatus.Loading)
    val vodStatus: StateFlow<DetailStatus> = _vodStatus.asStateFlow()

    private val _series = MutableStateFlow<SeriesEntity?>(null)
    val series: StateFlow<SeriesEntity?> = _series.asStateFlow()

    private val _seriesStatus = MutableStateFlow(DetailStatus.Loading)
    val seriesStatus: StateFlow<DetailStatus> = _seriesStatus.asStateFlow()

    private val _seriesInfo = MutableStateFlow<XtreamSeriesInfoResponse?>(null)
    val seriesInfo: StateFlow<XtreamSeriesInfoResponse?> = _seriesInfo.asStateFlow()

    private val _selectedSeasonNumber = MutableStateFlow<Int>(1)
    val selectedSeasonNumber: StateFlow<Int> = _selectedSeasonNumber.asStateFlow()

    fun loadVod(streamId: String) {
        viewModelScope.launch {
            _vodStatus.value = DetailStatus.Loading
            val item = repository.getVodById(streamId)
            _vod.value = item
            _vodStatus.value = if (item == null) DetailStatus.Missing else DetailStatus.Ready
            if (item != null && item.imdbRating == null && tmdbAllowed()) {
                ratingRepository.enrichVodRating(item.streamId, item.title)
                _vod.value = repository.getVodById(streamId)
            }
        }
    }

    fun loadSeries(seriesId: String) {
        viewModelScope.launch {
            _seriesStatus.value = DetailStatus.Loading
            val item = repository.getSeriesById(seriesId)
            _series.value = item
            _seriesStatus.value = if (item == null) DetailStatus.Missing else DetailStatus.Ready
            if (item != null) {
                if (item.imdbRating == null && tmdbAllowed()) {
                    ratingRepository.enrichSeriesRating(item.seriesId, item.title)
                    _series.value = repository.getSeriesById(seriesId)
                }
                val activeProfile = profileRepository.getProfile(item.profileId)
                if (activeProfile != null) {
                    val info = repository.getSeriesInfo(activeProfile, seriesId)
                    _seriesInfo.value = info
                    val firstSeason = info?.seasons?.firstOrNull()?.seasonNumber ?: 1
                    _selectedSeasonNumber.value = firstSeason
                }
            }
        }
    }

    fun selectSeason(seasonNumber: Int) {
        _selectedSeasonNumber.value = seasonNumber
    }

    fun getEpisodesForSeason(seasonNumber: Int): List<XtreamEpisode> {
        val info = _seriesInfo.value ?: return emptyList()
        return info.episodes?.get(seasonNumber.toString()) ?: emptyList()
    }

    /**
     * Bölüm oynatma hedefi (adres değil). M3U bölümlerinin kimliği zaten tekildir; Xtream
     * bölümü "{diziId}_{bölümId}" ve dosya uzantısıyla çözülür.
     */
    fun episodeTarget(
        seriesId: String,
        seriesTitle: String,
        season: Int,
        episode: XtreamEpisode,
    ): PlaybackTarget {
        val title = "$seriesTitle S${season}B${episode.episodeNum}"
        return if (episode.id.contains("_m3ue_")) {
            PlaybackTarget(PlaybackKind.EPISODE, episode.id, title)
        } else {
            PlaybackTarget(PlaybackKind.EPISODE, "${seriesId}_${episode.id}", title, episode.containerExtension)
        }
    }
}
