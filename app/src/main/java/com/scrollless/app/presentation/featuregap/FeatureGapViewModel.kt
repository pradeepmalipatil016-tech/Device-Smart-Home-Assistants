package com.scrollless.app.presentation.featuregap

import androidx.lifecycle.ViewModel
import com.scrollless.app.domain.featuregap.FeatureGap
import com.scrollless.app.domain.featuregap.FeatureGapManager
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class FeatureGapUiState(val featureGaps: List<FeatureGap> = emptyList())

@HiltViewModel
class FeatureGapViewModel @Inject constructor(private val manager: FeatureGapManager) : ViewModel() {
    private val _state = MutableStateFlow(FeatureGapUiState(manager.list()))
    val state: StateFlow<FeatureGapUiState> = _state.asStateFlow()
    fun delete(id: String) { manager.delete(id); refresh() }
    fun clear() { manager.clear(); refresh() }
    fun markUnwanted(id: String) { manager.markUnwanted(id); refresh() }
    fun refresh() { _state.value = FeatureGapUiState(manager.list()) }
}
