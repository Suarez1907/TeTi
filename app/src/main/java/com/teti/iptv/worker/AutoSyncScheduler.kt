package com.teti.iptv.worker

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.teti.iptv.billing.EntitlementRepository
import com.teti.iptv.billing.FeatureGate
import com.teti.iptv.billing.ProFeature
import com.teti.iptv.data.local.AppPreferences
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Otomatik senkron (Pro): etkin profilin listesi ve EPG'si seçilen aralıkla, ağ ve pil uygunken
 * arka planda yenilenir. Pro değilse veya aralık 0 ise iş kaldırılır.
 */
@Singleton
class AutoSyncScheduler
    @Inject
    constructor(
        @ApplicationContext private val context: Context,
        private val preferences: AppPreferences,
        private val entitlementRepository: EntitlementRepository,
    ) {
        fun apply() {
            val hours = preferences.autoSyncHours.value
            val allowed = FeatureGate.isAllowed(ProFeature.AUTO_SYNC, entitlementRepository.current().isActive())
            val wm = WorkManager.getInstance(context)
            if (!allowed || hours <= 0) {
                wm.cancelUniqueWork(WORK_NAME)
                return
            }
            val constraints =
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build()
            val request =
                PeriodicWorkRequestBuilder<PlaylistSyncWorker>(hours.toLong(), TimeUnit.HOURS)
                    .setConstraints(constraints)
                    .setInitialDelay(hours.toLong(), TimeUnit.HOURS)
                    .build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        companion object {
            const val WORK_NAME = "auto-sync"
        }
    }
