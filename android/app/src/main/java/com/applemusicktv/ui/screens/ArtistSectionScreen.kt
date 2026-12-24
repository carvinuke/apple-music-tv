package com.applemusicktv.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.tv.material3.Text
import com.applemusicktv.data.model.Album
import com.applemusicktv.data.model.ArtistSection
import com.applemusicktv.data.model.Song
import com.applemusicktv.ui.components.AmCard
import com.applemusicktv.ui.components.AmClickBox
import com.applemusicktv.ui.components.ArtistCircle
import com.applemusicktv.ui.components.CardContextMenu
import com.applemusicktv.ui.components.SongCell
import com.applemusicktv.ui.components.rememberInitialFocus
import com.applemusicktv.ui.theme.AmTokens
import com.applemusicktv.ui.viewmodel.ArtistSectionUiState
import com.applemusicktv.ui.viewmodel.ArtistSectionViewModel
import com.applemusicktv.ui.viewmodel.PlayerViewModel

/** The full contents of one artist-page section (every album, every single…), opened from its title. */
@Composable
fun ArtistSectionScreen(
    playerVm: PlayerViewModel,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (id: String, name: String, artworkUrl: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val vm: ArtistSectionViewModel = hiltViewModel()
    val state by vm.state.collectAsState()
    var menuItem by remember { mutableStateOf<Album?>(null) }

    ArtistSectionContent(
        state           = state,
        onLoadMore      = vm::loadMore,
        onSongClick     = { playerVm.playAlbum(state.songs, it) },
        onAlbumClick    = onAlbumClick,
        onArtistClick   = onArtistClick,
        onPlaylistClick = onPlaylistClick,
        onLongClick     = { menuItem = it },
        modifier        = modifier,
    )
    menuItem?.let { item ->
        CardContextMenu(
            item = item, playerVm = playerVm, onArtist = onArtistClick,
            onAlbum = { id ->
                if (item.type == "playlists") onPlaylistClick(item.id, item.title, item.artworkUrl(500) ?: "")
                else onAlbumClick(id)
            },
            onDismiss = { menuItem = null },
            showGoToArtist = false,   // we came from the artist
        )
    }
}

/** Stateless body, so it can be rendered without a player or a network. */
@Composable
internal fun ArtistSectionContent(
    state: ArtistSectionUiState,
    onLoadMore: () -> Unit = {},
    onSongClick: (Int) -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    onArtistClick: (String) -> Unit = {},
    onPlaylistClick: (id: String, name: String, artworkUrl: String) -> Unit = { _, _, _ -> },
    onLongClick: (Album) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val gridState = rememberLazyGridState()
    // Focus lands on the first item when the page opens, and on the item you left from when you come
    // back. The page itself holds it while loading: with nothing focusable here it would escape to the
    // nav bar, where the next OK press jumps to Home.
    val pageFocus = rememberInitialFocus()
    val entryFocus = rememberInitialFocus()
    var itemHadFocus by remember { mutableStateOf(false) }
    var lastFocused by rememberSaveable { mutableIntStateOf(0) }
    val entryIndex = remember { lastFocused }
    val hasItems = state.count > 0
    fun cell(index: Int): Modifier =
        (if (index == entryIndex) entryFocus.modifier else Modifier)
            .onFocusChanged { if (it.hasFocus) { lastFocused = index; itemHadFocus = true } }

    // Page in the rest a couple of screens before the end is reached.
    val nearEnd by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= info.totalItemsCount - 2 * info.visibleItemsInfo.size.coerceAtLeast(1)
        }
    }
    LaunchedEffect(nearEnd, state.nextOffset) {
        if (nearEnd && hasItems && state.error == null) onLoadMore()
    }

    val minCell = when (state.section) {
        ArtistSection.TOP_SONGS       -> 260.dp
        ArtistSection.MUSIC_VIDEOS    -> 200.dp
        ArtistSection.SIMILAR_ARTISTS -> 120.dp
        else                          -> 132.dp
    }
    Box(modifier.fillMaxSize().background(AmTokens.Color.Background)
        .then(pageFocus.modifier).focusable(enabled = !itemHadFocus)) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minCell),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 80.dp),
            horizontalArrangement = Arrangement.spacedBy(AmTokens.Space.md),
            verticalArrangement = Arrangement.spacedBy(
                if (state.section == ArtistSection.TOP_SONGS) AmTokens.Space.xs else 20.dp),
        ) {
            fullWidth("title") {
                Column(Modifier.padding(bottom = 4.dp)) {
                    if (state.artistName.isNotBlank()) Text(state.artistName, fontSize = 13.sp,
                        color = AmTokens.Color.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(state.section.title, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
                }
            }
            when (state.section) {
                ArtistSection.TOP_SONGS -> itemsIndexed(state.songs, key = { _, s -> s.id }) { i, song ->
                    Box(cell(i)) {
                        SongCell(song.title, song.albumName.ifBlank { song.artistName }, song.artworkUrl(96),
                            onClick = { onSongClick(i) }, onLongClick = { onLongClick(song.asCard()) })
                    }
                }
                ArtistSection.MUSIC_VIDEOS -> itemsIndexed(state.songs, key = { _, s -> s.id }) { i, video ->
                    AmCard(
                        title = video.title, subtitle = video.artistName.ifBlank { null },
                        artworkUrl = video.artworkUrl?.replace("{w}", "480")?.replace("{h}", "270")?.replace("{f}", "jpg"),
                        aspectRatio = 16f / 9f, modifier = cell(i).fillMaxWidth(),
                        onClick = { onSongClick(i) }, onLongClick = { onLongClick(video.asCard()) },
                    )
                }
                ArtistSection.SIMILAR_ARTISTS -> itemsIndexed(state.artists, key = { _, a -> a.id }) { i, artist ->
                    ArtistCircle(artist.name, artist.artworkUrl(220), onClick = { onArtistClick(artist.id) },
                        modifier = cell(i).fillMaxWidth())
                }
                else -> itemsIndexed(state.albums, key = { _, a -> a.id }) { i, album ->
                    val isPlaylist = state.section == ArtistSection.PLAYLISTS
                    AmCard(
                        title = album.title,
                        // Everything here is by the same artist, so the year says more than the name.
                        subtitle = if (isPlaylist) album.artistName.ifBlank { null } else album.releaseDate?.take(4),
                        artworkUrl = album.artworkUrl(312), modifier = cell(i).fillMaxWidth(),
                        onClick = {
                            if (isPlaylist) onPlaylistClick(album.id, album.title, album.artworkUrl(500) ?: "")
                            else onAlbumClick(album.id)
                        },
                        onLongClick = { onLongClick(album) },
                    )
                }
            }
            if (state.isLoading && hasItems) fullWidth("loading") {
                Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                    CircularProgressIndicator(color = AmTokens.Color.Accent, modifier = Modifier.size(28.dp))
                }
            }
            if (state.error != null && hasItems) fullWidth("retry") {
                Box(Modifier.fillMaxWidth(), Alignment.Center) { RetryButton(onLoadMore) }
            }
        }
        if (!hasItems) Box(Modifier.fillMaxSize(), Alignment.Center) {
            when {
                state.isLoading     -> CircularProgressIndicator(color = AmTokens.Color.Accent)
                state.error != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Couldn't load ${state.section.title}.", color = AmTokens.Color.TextSecondary, fontSize = 15.sp)
                    Spacer(Modifier.height(14.dp))
                    RetryButton(onLoadMore, rememberInitialFocus().modifier)
                }
                else -> Text("Nothing here yet.", color = AmTokens.Color.TextSecondary, fontSize = 15.sp)
            }
        }
    }
}

private fun LazyGridScope.fullWidth(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun RetryButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    AmClickBox(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(50),
        containerColor = AmTokens.Color.SurfaceGlassHi, focusedColor = AmTokens.Color.Accent,
    ) {
        Text("Try Again", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color.White,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp))
    }
}

/** The shared long-press menu works on [Album]-shaped cards; its options follow `type`. */
private fun Song.asCard() = Album(
    id = id, title = title, artistName = artistName, artistId = artistId,
    artworkUrl = artworkUrl, artworkBgColor = artworkBgColor, type = type,
)
