package com.uoko.feature.search.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.uoko.core.data.AppContainer
import com.uoko.core.data.model.RelaxSuggestion
import com.uoko.core.data.model.SearchChip
import com.uoko.core.data.model.SearchGroup
import com.uoko.core.data.model.SearchQuery
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val raw: String = "",
    val query: SearchQuery = SearchQuery(),
    val groups: List<SearchGroup> = emptyList(),
    val relaxations: List<RelaxSuggestion> = emptyList(),
    val recent: List<String> = emptyList(),
    val searching: Boolean = false,
    val searched: Boolean = false,
    val hasResults: Boolean = false,
    val error: Boolean = false
) {
    val chips: List<SearchChip> get() = query.chips

    val showIdle: Boolean get() = !searched && !searching

    val showEmpty: Boolean get() = searched && !searching && !hasResults && !error

    val showError: Boolean get() = error && !searching
}

class SearchViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state.asStateFlow()

    init {
        loadRecent()
    }

    fun loadRecent() {
        viewModelScope.launch {
            val recent = runCatching { container.search.recentSearches() }.getOrDefault(emptyList())
            _state.update { it.copy(recent = recent) }
        }
    }

    fun submit(raw: String) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return
        val query = container.search.parse(trimmed)
        _state.update {
            it.copy(raw = trimmed, query = query, searching = true, searched = false, error = false)
        }
        execute(query, record = true)
    }

    fun removeChip(chip: SearchChip) {
        val next = _state.value.query.without(chip)
        _state.update { it.copy(query = next, searching = true, error = false) }
        execute(next, record = false)
    }

    fun applyRelaxation(suggestion: RelaxSuggestion) {
        _state.update {
            it.copy(query = suggestion.query, raw = suggestion.query.raw, searching = true, error = false)
        }
        execute(suggestion.query, record = false)
    }

    fun clearResults() {
        _state.update {
            it.copy(
                groups = emptyList(), searched = false, searching = false,
                hasResults = false, raw = "", error = false
            )
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            container.search.clearHistory()
            _state.update { it.copy(recent = emptyList()) }
        }
    }

    fun retry() {
        val query = _state.value.query
        _state.update { it.copy(searching = true, error = false) }
        execute(query, record = false)
    }

    private fun execute(query: SearchQuery, record: Boolean) {
        viewModelScope.launch {
            if (record) runCatching { container.search.recordSearch(query.raw) }
            val outcome = runCatching {
                val groups = container.search.search(query)
                val hasResults = groups.any { group ->
                    group.media.isNotEmpty() || group.apps.isNotEmpty()
                }
                val relaxations = if (hasResults) emptyList() else container.search.relaxations(query)
                Triple(groups, hasResults, relaxations)
            }
            val result = outcome.getOrNull()
            if (result == null) {
                _state.update {
                    it.copy(
                        searching = false, searched = false, error = true,
                        groups = emptyList(), relaxations = emptyList(), hasResults = false
                    )
                }
                return@launch
            }
            val (groups, hasResults, relaxations) = result
            val recent = if (record) {
                runCatching { container.search.recentSearches() }.getOrDefault(_state.value.recent)
            } else _state.value.recent
            _state.update {
                it.copy(
                    groups = groups,
                    relaxations = relaxations,
                    searching = false,
                    searched = true,
                    hasResults = hasResults,
                    recent = recent,
                    error = false
                )
            }
        }
    }
}
