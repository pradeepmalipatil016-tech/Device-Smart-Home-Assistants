package com.scrollless.app.presentation.personalization

import androidx.lifecycle.ViewModel
import com.scrollless.app.domain.personalization.AdaptivePersonalizationEngine
import com.scrollless.app.domain.personalization.LearnedPreference
import com.scrollless.app.domain.personalization.PersonalizationEngine
import com.scrollless.app.domain.personalization.PersonalizationKey
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PersonalizationUiState(val enabled: Boolean = true, val preferences: List<LearnedPreference> = emptyList())

@HiltViewModel
class PersonalizationViewModel @Inject constructor(private val engine: PersonalizationEngine) : ViewModel() {
    private val _state = MutableStateFlow(currentState())
    val state: StateFlow<PersonalizationUiState> = _state.asStateFlow()

    fun setEnabled(enabled: Boolean) { engine.setEnabled(enabled); refresh() }
    fun save(key: PersonalizationKey, value: String) { engine.saveExplicitPreference(key, value); refresh() }
    fun delete(key: PersonalizationKey) { engine.deletePreference(key); refresh() }
    fun clearAll() { engine.clearAllLearnedData(); refresh() }
    fun refresh() { _state.value = currentState() }
    private fun currentState() = PersonalizationUiState(engine.settings().enabled, engine.preferences())
}
