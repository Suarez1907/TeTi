package com.teti.iptv.ui.viewmodel

import androidx.lifecycle.ViewModel
import com.teti.iptv.data.local.AppPreferences
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Thin holder so MainShell can read AppPreferences via Hilt without a new nav graph entry. */
@HiltViewModel
class MainShellPreferencesViewModel
    @Inject
    constructor(
        val preferences: AppPreferences,
    ) : ViewModel()
