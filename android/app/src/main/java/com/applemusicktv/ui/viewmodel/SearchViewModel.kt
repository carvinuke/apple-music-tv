package com.applemusicktv.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.applemusicktv.data.network.GenreDto
import com.applemusicktv.data.repository.MusicRepository
import com.applemusicktv.data.repository.SearchResults
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import javax.inject.Inject

data class SearchUiState(
    val query:          String         = "",
    val isLoading:      Boolean        = false,
    val results:        SearchResults? = null,
    val error:          String?        = null,
    val genres:         List<GenreDto> = emptyList(),
    val selectedGenreId: String?       = null,
    val genreContent:   com.applemusicktv.data.network.HomeResponse? = null,
    val genreLoading:   Boolean        = false,
    val categories:     List<com.applemusicktv.data.repository.CategoryGroup> = emptyList(),
)

@OptIn(FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repo: MusicRepository,
    private val history: com.applemusicktv.data.SearchHistoryPreferences,
) : ViewModel() {

    val recentSearches: StateFlow<List<String>> = history.recent

    private val _state    = MutableStateFlow(SearchUiState())
    val state: StateFlow<SearchUiState> = _state

    // Not a StateFlow: that drops a value equal to the last one, and "search X, clear, search X again"
    // has to run again.
    private val queryFlow = MutableSharedFlow<String>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    init {
        viewModelScope.launch {
            repo.getCategories().onSuccess { cats -> _state.update { it.copy(categories = cats) } }
        }
        viewModelScope.launch {
            queryFlow
                .debounce(400)
                .map { it.trim() }
                .collectLatest { term -> if (term.length >= 2) search(term) }
        }
    }

    private suspend fun search(term: String) {
        _state.update { it.copy(isLoading = true, error = null) }
        val result = repo.search(term)
        // History is NOT written here — live keystroke searches would fill it with "d", "da", "dai".
        // Only commitSearch() (the Go/Search key) records a term.
        _state.update {
            when {
                // The box changed while this was in flight: these results answer a question nobody asked.
                it.query.trim() != term -> it
                result.isSuccess -> it.copy(isLoading = false, results = result.getOrNull())
                // Drop the old results too; leaving them up reads as the answer to the new query.
                else -> it.copy(isLoading = false, results = null,
                    error = result.exceptionOrNull()?.message ?: "Network error")
            }
        }
    }

    fun retry() { viewModelScope.launch { _state.value.query.trim().takeIf { it.length >= 2 }?.let { search(it) } } }

    fun onQueryChange(q: String) {
        // Below the 2-char search threshold, drop the old results too — otherwise
        // clearing the box left the previous song list on screen.
        val tooShort = q.trim().length < 2
        _state.update {
            it.copy(
                query = q, selectedGenreId = null, genreContent = null,
                results = if (tooShort) null else it.results,
                // Spinner from the first keystroke, not after the debounce: until then the screen would
                // show nothing, or the previous query's results.
                isLoading = !tooShort,
                error = if (tooShort) null else it.error,
            )
        }
        queryFlow.tryEmit(q)
    }
    /** Called when the user presses Go/Search on the IME — the only place a term is saved. */
    fun commitSearch() {
        val q = _state.value.query.trim()
        if (q.length >= 2) history.add(q)
    }
    fun runRecent(term: String) { onQueryChange(term); history.add(term) }
    fun removeRecent(term: String) = history.remove(term)
    fun clearRecents() = history.clear()

    fun clearSearch() { _state.value = SearchUiState(categories = _state.value.categories); queryFlow.tryEmit("") }
    fun selectGenre(id: String) {
        _state.update { it.copy(selectedGenreId = id, genreLoading = true, genreContent = null) }
        viewModelScope.launch {
            repo.getGenreContent(id).onSuccess { r -> _state.update { it.copy(genreContent = r, genreLoading = false) } }
                .onFailure { _state.update { it.copy(genreLoading = false) } }
        }
    }
}
