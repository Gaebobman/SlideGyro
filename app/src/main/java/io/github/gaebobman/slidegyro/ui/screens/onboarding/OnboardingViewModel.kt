package io.github.gaebobman.slidegyro.ui.screens.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.gaebobman.slidegyro.data.PreferencesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val prefs: PreferencesRepository
) : ViewModel() {
    fun complete() {
        viewModelScope.launch { prefs.setOnboardingComplete(true) }
    }
}
