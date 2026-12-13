package com.teti.iptv.worker

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.teti.iptv.core.crash.CrashReporter
import com.teti.iptv.repository.ProfileRepository
import com.teti.iptv.repository.SyncRepository
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class PlaylistSyncWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted workerParams: WorkerParameters,
        private val profileRepository: ProfileRepository,
        private val syncRepository: SyncRepository,
        private val crashReporter: CrashReporter,
    ) : CoroutineWorker(appContext, workerParams) {
        companion object {
            const val KEY_PROFILE_ID = "profile_id"
        }

        override suspend fun doWork(): Result {
            val targetProfileId = inputData.getLong(KEY_PROFILE_ID, -1L)
            val profileId =
                if (targetProfileId != -1L) {
                    targetProfileId
                } else {
                    profileRepository.getActiveProfileOnce()?.id ?: return Result.success()
                }

            return try {
                syncRepository.syncProfile(profileId)
                Result.success()
            } catch (e: Exception) {
                crashReporter.recordException(e, mapOf("sync_stage" to "worker"))
                if (runAttemptCount < 3) Result.retry() else Result.failure()
            }
        }
    }
