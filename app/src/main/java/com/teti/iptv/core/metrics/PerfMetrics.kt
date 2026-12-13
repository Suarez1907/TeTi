package com.teti.iptv.core.metrics

import android.content.Context
import android.content.SharedPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

enum class Metric(
    val label: String,
) {
    CHANNEL_START("Kanal açılış süresi (ilk görüntü)"),
    SYNC("Liste senkron süresi"),
    EPG_SYNC("EPG senkron süresi"),
    SEARCH("Arama gecikmesi"),
}

data class MetricSummary(
    val metric: Metric,
    val count: Int,
    val lastMs: Long,
    val medianMs: Long,
    val p90Ms: Long,
)

/**
 * Cihaz üstü performans ölçümleri. "Rakipten hızlı" iddiası ölçülmeden yapılamaz: kanal açılışı,
 * senkron ve arama süreleri son [WINDOW] ölçüm üzerinden saklanır, Ayarlar › Performans'ta
 * medyan ve p90 olarak gösterilir. Hiçbir şey cihaz dışına gönderilmez.
 */
@Singleton
class PerfMetrics
    @Inject
    constructor(
        @ApplicationContext context: Context,
    ) {
        private val prefs: SharedPreferences = context.getSharedPreferences("teti_metrics", Context.MODE_PRIVATE)
        private val samples = Metric.entries.associateWith { load(it) }.toMutableMap()
        private val _summaries = MutableStateFlow(summaries())
        val summaries: StateFlow<List<MetricSummary>> = _summaries.asStateFlow()

        /** Ek bilgi (ör. kanal sayısı) yalnızca sayısal ve anonimdir. */
        @Synchronized
        fun record(
            metric: Metric,
            durationMs: Long,
        ) {
            if (durationMs < 0) return
            val list = samples.getValue(metric).toMutableList()
            list += durationMs
            while (list.size > WINDOW) list.removeAt(0)
            samples[metric] = list
            prefs.edit().putString(metric.name, list.joinToString(",")).apply()
            _summaries.value = summaries()
        }

        @Synchronized
        fun clear() {
            Metric.entries.forEach { samples[it] = emptyList() }
            prefs.edit().clear().apply()
            _summaries.value = summaries()
        }

        private fun summaries(): List<MetricSummary> =
            Metric.entries.mapNotNull { m ->
                val list = samples.getValue(m)
                if (list.isEmpty()) return@mapNotNull null
                val sorted = list.sorted()
                MetricSummary(m, list.size, list.last(), percentile(sorted, 0.5), percentile(sorted, 0.9))
            }

        private fun load(metric: Metric): List<Long> =
            prefs.getString(metric.name, null)?.split(',')?.mapNotNull { it.toLongOrNull() } ?: emptyList()

        companion object {
            const val WINDOW = 50

            fun percentile(
                sorted: List<Long>,
                p: Double,
            ): Long {
                if (sorted.isEmpty()) return 0
                val index = ((sorted.size - 1) * p).let { kotlin.math.ceil(it).toInt() }.coerceIn(0, sorted.lastIndex)
                return sorted[index]
            }
        }
    }
