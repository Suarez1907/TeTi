package com.teti.iptv

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.teti.iptv.billing.BillingManager
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.launch
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okhttp3.OkHttpClient

@HiltAndroidApp
class TeTiApplication :
    Application(),
    Configuration.Provider,
    SingletonImageLoader.Factory {
    @Inject
    lateinit var okHttpClient: OkHttpClient

    @Inject
    lateinit var preferences: com.teti.iptv.data.local.AppPreferences

    @Inject
    lateinit var workerFactory: HiltWorkerFactory

    @Inject
    lateinit var billingManager: BillingManager

    @Inject
    lateinit var autoSyncScheduler: com.teti.iptv.worker.AutoSyncScheduler

    @Inject
    lateinit var entitlementRepository: com.teti.iptv.billing.EntitlementRepository

    private val appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        // Validate the cached Pro entitlement against Play on every launch
        // (queryPurchasesAsync for SUBS + INAPP); revokes is_pro if the
        // subscription was cancelled/refunded.
        billingManager.startConnection()
        // Otomatik senkronu Pro durumuna göre kur/kaldır (Pro düşerse iş iptal edilir).
        appScope.launch { entitlementRepository.isPro.collect { autoSyncScheduler.apply() } }
    }

    /**
     * Logolar ve afişler uygulamanın tek OkHttp istemcisini (bağlantı havuzu, User-Agent) kullanır.
     * Hafif modda bellek önbelleği küçülür; zayıf TV kutularında OOM riskini azaltır.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader
            .Builder(context)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { okHttpClient })) }
            .memoryCache {
                MemoryCache
                    .Builder()
                    .maxSizePercent(context, if (preferences.liteMode.value) 0.10 else 0.20)
                    .build()
            }.crossfade(!preferences.liteMode.value)
            .build()

    override val workManagerConfiguration: Configuration
        get() =
            Configuration
                .Builder()
                .setWorkerFactory(workerFactory)
                .build()
}
