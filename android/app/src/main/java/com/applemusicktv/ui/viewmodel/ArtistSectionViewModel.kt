package com.applemusicktv.ui.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.applemusicktv.data.model.Album
import com.applemusicktv.data.model.Artist
import com.applemusicktv.data.model.ArtistSection
import com.applemusicktv.data.model.Song
import com.applemusicktv.data.repository.MusicRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ArtistSectionUiState(
    val section:    ArtistSection,
    val artistName: String,
    val songs:      List<Song>   = emptyList(),
    val albums:     List<Album>  = emptyList(),
    val artists:    List<Artist> = emptyList(),
    val isLoading:  Boolean = true,
    val nextOffset: Int?    = 0,
    val error:      String? = null,
) {
    val count: Int get() = songs.size + albums.size + artists.size
}

/** "See all" for one artist-page section: pages through Apple's full list as the grid is scrolled. */
@HiltViewModel
class ArtistSectionViewModel @Inject constructor(
    private val repo: MusicRepository,
    savedState: SavedStateHandle,
) : ViewModel() {

    private val artistId = savedState.get<String>("artistId") ?: ""
    private val _state = MutableStateFlow(
        ArtistSectionUiState(
            section    = ArtistSection.fromView(savedState["view"]) ?: ArtistSection.ALBUMS,
            artistName = savedState.get<String>("artistName")?.trim() ?: "",
            isLoading  = false,
        ),
    )
    val state: StateFlow<ArtistSectionUiState> = _state

    init { loadMore() }

    /** Fetch the next page. No-op while one is in flight or when everything is already loaded. */
    fun loadMore() {
        val s = _state.value
        val offset = s.nextOffset ?: return
        if (s.isLoading) return
        _state.update { it.copy(isLoading = true, error = null) }
        viewModelScope.launch {
            repo.getArtistSection(artistId, s.section, offset)
                .onSuccess { page ->
                    _state.update {
                        // distinctBy: ids key the grid, and Apple can repeat an item across pages.
                        it.copy(
                            songs      = (it.songs + page.songs).distinctBy(Song::id),
                            albums     = (it.albums + page.albums).distinctBy(Album::id),
                            artists    = (it.artists + page.artists).distinctBy(Artist::id),
                            nextOffset = page.nextOffset,
                            isLoading  = false,
                        )
                    }
                }
                .onFailure { e -> _state.update { it.copy(isLoading = false, error = e.message ?: "Network error") } }
        }
    }
}
