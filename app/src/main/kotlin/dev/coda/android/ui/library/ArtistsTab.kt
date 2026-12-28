package dev.coda.android.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.coda.android.R
import dev.coda.android.artwork.CoverArtFetcher
import dev.coda.android.artwork.CoverImage
import dev.coda.android.ui.common.*
import dev.coda.android.ui.theme.AccentState
import dev.coda.core.accent.DisplayedAccent
import dev.coda.core.library.*
import dev.coda.core.subsonic.Album
import dev.coda.core.subsonic.Artist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import kotlin.math.roundToInt

/** Long-press actions on an artist row. */

/** Artist initials: first letters of the first two words (spec v1 §8). */
internal fun initials(name: String) = name.split(" ").map { word -> word.dropWhile { !it.isLetterOrDigit() } }
    .filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }.uppercase()

/** Photo (crop) or Tokyo Storm initials monogram (#292e42 fill, #414868 ring). */
@Composable
internal fun ArtistAvatar(artist: Artist, fetcher: CoverArtFetcher, size: androidx.compose.ui.unit.Dp, accent: AccentState, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(CircleShape)
        .background(dev.coda.android.ui.theme.StormSurface)
        .border(1.dp, dev.coda.android.ui.theme.StormOutline, CircleShape),
        contentAlignment = Alignment.Center) {
        // Initials are artwork, not text: sized to the circle, not to the font scale. They also stand in for a photo that failed to load.
        val initialsText: @Composable BoxScope.() -> Unit = {
            // Never read before the name.
            Text(initials(artist.name), Modifier.align(Alignment.Center).decorative(),
                fontSize = with(LocalDensity.current) { (size * .34f).toSp() }, fontWeight = FontWeight(800),
                color = dev.coda.android.ui.theme.StormText1, maxLines = 1)
        }
        if (artist.coverArt != null) CoverImage(fetcher, artist.coverArt, Modifier.fillMaxSize(), missing = initialsText) else initialsText()
    }
}

/**
 * Artists tab: enter-always title, filter, Recently played, responsive circular-tile grid ([artistColumns])
 * with full-width section letter headers, pinned header band, and A–Z fast-scroll thumb. The index features switch on at 30 artists.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArtistsScreen(state: LibraryState, fetcher: CoverArtFetcher, retry: () -> Unit, open: (Artist) -> Unit,
    recent: List<Album> = emptyList(), accent: AccentState = remember { AccentState.of(DisplayedAccent.brandSelection) },
    backdrop: TabBackdrop? = null) {
    val index = state.index?.takeIf { it.artists.size == state.artists.size } ?: remember(state.artists) { ArtistIndex.of(state.artists) }
    val all = index.artists
    val sections = index.sections
    val density = LocalDensity.current
    val indexed = all.size >= ArtistIndexThreshold
    val columns = artistColumns(windowShape(), density.fontScale)
    var query by rememberSaveable { mutableStateOf("") }
    var debounced by remember { mutableStateOf(query) }
    LaunchedEffect(query) { if (query.isNotBlank()) delay(120); debounced = query }
    val filtering = indexed && debounced.isNotBlank()
    // Names are folded once per list (off the main thread), not again on every keystroke.
    val folded by produceState<ArtistFilter.Index?>(null, all, indexed) {
        value = if (!indexed) null else withContext(Dispatchers.Default) { ArtistFilter.Index(all) }
    }
    val matches by produceState<List<ArtistFilter.Match>?>(null, folded, debounced, filtering) {
        val names = folded
        value = if (!filtering || names == null) null else withContext(Dispatchers.Default) { names.matches(debounced) }
    }
    dev.coda.android.ui.shell.PageBackHandler(query.isNotEmpty()) { query = "" }
    val faces = remember(recent, all) { if (indexed) recentArtists(recent, all) else emptyList() }
    val showRecent = indexed && faces.isNotEmpty() && !filtering
    val showIndex = indexed && !filtering
    val lead = (if (indexed) 1 else 0) + (if (showRecent) 1 else 0)
    // One grid at every size, so a rotation keeps the first artist in view.
    // The way back's cross-fade keeps the same artist in view (by its key: the phone's list is shorter).
    val list = dev.coda.android.ui.offline.rememberAnchoredGridState { key ->
        when (key) {
            "filter" -> 0.takeIf { indexed }
            "recent" -> (if (indexed) 1 else 0).takeIf { showRecent }
            else -> all.indexOfFirst { it.id == key }.takeIf { it >= 0 }
                ?.let { dev.coda.android.ui.offline.sectionedIndex(it, lead, if (indexed) sections else emptyList()) }
        }
    }
    val header = remember { EnterAlwaysHeader() }
    // At the very top the title always shows (also after a programmatic scroll or jump to the start).
    LaunchedEffect(list, header) { snapshotFlow { list.canScrollBackward }.collect { if (!it) header.show() } }
    val scope = rememberCoroutineScope()
    val statusBar = statusBarTop()
    val statusPx = with(density) { statusBar.toPx() }
    val dock = dev.coda.android.ui.shell.LocalDockPadding.current
    // Lazy index of each section's full-width header item.
    val starts = remember(sections, lead) {
        IntArray(sections.size) { lead + sections[it].start + it }
    }
    val dividerLine = { statusPx + header.bottomPx.coerceAtLeast(0f) - with(density) { 4.dp.toPx() } }
    val pinned = remember(starts, showIndex, statusPx) { derivedStateOf {
        if (!showIndex) -1 else pinnedSection(starts, list.visibleItems(), dividerLine())
    } }
    val scrollTarget = remember(list) { list.scrollTarget() }
    // The A–Z letter sheet, only while an accessibility service is on; hidden while filtering.
    val letters = rememberAccessibilityOn() && indexed
    var lettersOpen by remember { mutableStateOf(false) }
    val view = androidx.compose.ui.platform.LocalView.current
    val jumpFocus = remember(view) { JumpFocus(view) }
    BoxWithConstraints(Modifier.fillMaxSize().pageSemantics("Artists").testTag("artistsTab")) {
        // Read during layout (the filter scrolls away, the title bar moves): no recomposition per frame.
        val thumbTop: androidx.compose.ui.unit.Density.() -> Float = {
            val filter = list.visibleItems().firstOrNull { it.key == "filter" }?.let { it.top + it.size }?.toFloat() ?: 0f
            maxOf(statusPx + 16.dp.toPx(), filter + 16.dp.toPx(), statusPx + header.bottomPx + 16.dp.toPx())
        }
        val headerHeight = with(density) { header.heightPx.toDp() }
        val content = pageContentSides()
        val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
        LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize().nestedScroll(header.connection).testTag("artists")
            .semantics {
                val artists = if (filtering) matches?.size ?: 0 else all.size
                collectionInfo = CollectionInfo(rowCount = (artists + columns - 1) / columns + if (showIndex) sections.size else 0, columnCount = columns)
                if (letters && showIndex) customActions = listOf(CustomAccessibilityAction("Jump to letter") { lettersOpen = true; true })
            }, state = list,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(start = content.start, end = content.end, top = statusBar + headerHeight, bottom = dock + 16.dp)) {
            if (indexed) item(key = "filter", span = full, contentType = "filter") {
                ArtistFilterField(query, { query = it }, accent, Modifier.padding(top = 4.dp))
            }
            if (showRecent) item(key = "recent", span = full, contentType = "recent") { RecentlyPlayed(faces, fetcher, accent, open) }
            if (state.loading && all.isEmpty()) {
                item(key = "progress", span = full) { DelayedProgress(true) }
                items(columns * 3, key = { "skeleton-$it" }) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Skeleton(Modifier.fillMaxWidth().padding(horizontal = 4.dp).aspectRatio(1f).clip(CircleShape), 50)
                        SkeletonText(Modifier.fillMaxWidth(0.75f).padding(top = 8.dp))
                    }
                }
            }
            if (state.failed && all.isEmpty()) item(key = "failed", span = full) {
                dev.coda.android.ui.offline.CantLoadBlock("Couldn't load artists", "Check your connection and try again.", retry)
            }
            if (!state.loading && !state.failed && all.isEmpty()) item(key = "empty", span = full) {
                if (dev.coda.android.ui.offline.LocalOnPhone.current != null)
                    StateBlock(Icons.Default.Person, "No music on this phone yet", "Artists of the music you play or prefer offline show here.")
                else StateBlock(Icons.Default.Person, "No artists in your library", "Navidrome hasn't indexed any artists yet.")
            }
            val found = matches
            if (filtering && found != null) {
                if (found.isEmpty()) item(key = "noMatch", span = full) {
                    StateBlock(Icons.Default.Search, "No artists match “${debounced.trim()}”", compact = true)
                }
                items(found, key = { it.artist.id }, contentType = { "artist" }) { match ->
                    ArtistTile(match.artist, fetcher, accent, highlight = match.range, open = open)
                }
            } else if (showIndex) sections.forEachIndexed { s, section ->
                item(key = letterKey(s), span = full, contentType = "letter") {
                    SectionHeader(section.label, section.count, accent, jumpFocus.target(starts[s]))
                }
                items(all.subList(section.start, section.start + section.count), key = { it.id }, contentType = { "artist" }) { artist ->
                    ArtistTile(artist, fetcher, accent, highlight = null, open = open)
                }
            } else if (!filtering) items(all, key = { it.id }, contentType = { "artist" }) { artist ->
                ArtistTile(artist, fetcher, accent, highlight = null, open = open)
            }
        }
        if (showIndex) {
            val s = pinned.value
            if (s >= 0) PinnedHeaderBand(backdrop, list, header.connection, dividerLine, { pinnedPush(starts, list.visibleItems(), s, dividerLine(), it) },
                Modifier.padding(start = content.start, end = content.end)) {
                SectionHeader(sections[s].label, sections[s].count, accent)
            }
        }
        // The title bar returns over scrolled tiles on the backdrop's own pixels.
        if (backdrop != null) Box(Modifier.fillMaxSize().backdropBand(backdrop) {
            if (header.offsetPx <= -header.heightPx || !list.canScrollBackward) 0f else statusPx + header.bottomPx
        })
        Box(Modifier.offset { IntOffset(0, header.drawOffset(statusPx).roundToInt()) }.statusBarsPadding().fillMaxWidth()
            .onSizeChanged { header.heightPx = it.height.toFloat() }.pageHeader()) {
            val count = NumberFormat.getIntegerInstance().format(all.size)
            val titleCount = if (all.isEmpty()) null else if (filtering) matches?.let { "${it.size} of $count" } ?: count else count
            if (letters) Row(Modifier.padding(start = content.start, end = content.end).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
                LibraryTitle("Artists", titleCount, Modifier.weight(1f))
                AzChipSlot(showIndex, lettersOpen, { lettersOpen = true })
            } else LibraryTitle("Artists", titleCount,
                Modifier.padding(start = content.start, end = content.end).heightIn(min = 56.dp).wrapContentHeight(Alignment.CenterVertically))
        }
        if (showIndex) FastScroller(sections, scrollTarget, { pinned.value }, header, thumbTop, maxHeight - dock - 10.dp, accent)
        if (letters && showIndex && lettersOpen) LetterSheet(sections, pinned.value, all.size, R.plurals.artists, accent,
            pick = { s -> jumpFocus.choose(starts[s]); scope.launch { header.hide(); scrollTarget.jump(starts[s]) } },
            dismiss = { lettersOpen = false; scope.launch { jumpFocus.focusChosen() } })
    }
}

/**
 * Artists per row: 3 on phone portrait, 4 on phone landscape and tablet portrait, 5 on tablet landscape,
 * and one fewer from 150 % font size.
 */
internal fun artistColumns(shape: WindowShape, fontScale: Float): Int {
    val columns = when (shape) {
        WindowShape.PhonePortrait -> 3
        WindowShape.PhoneLandscape, WindowShape.TabletPortrait -> 4
        WindowShape.TabletLandscape -> 5
    }
    return if (fontScale >= 1.5f) (columns - 1).coerceAtLeast(2) else columns
}

/** The key of section [s]'s divider row. */
private fun letterKey(s: Int) = "letter-$s"

@Composable
private fun ArtistFilterField(query: String, change: (String) -> Unit, accent: AccentState, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    BasicTextField(query, change, modifier.fillMaxWidth().testTag("artistFilter").onFocusChanged { focused = it.isFocused },
        singleLine = true, textStyle = TextStyle(fontSize = 15.sp, color = LibText1), cursorBrush = SolidColor(accent.text),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
        decorationBox = { field ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = .075f))
                .then(if (focused) Modifier.border(1.5.dp, accent.text, RoundedCornerShape(24.dp)) else Modifier),
                verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Search, null, Modifier.padding(start = 14.dp, end = 10.dp).size(22.dp), tint = LibText2)
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Search artists", fontSize = 15.sp,
                        color = LibText2, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    field()
                }
                if (query.isNotEmpty()) IconButton(onClick = { change("") }, Modifier.size(48.dp).testTag("artistFilterClear")) {
                    Icon(Icons.Default.Close, "Clear search", tint = LibText1)
                } else Spacer(Modifier.width(16.dp))
            }
        })
}

@Composable
private fun RecentlyPlayed(faces: List<Artist>, fetcher: CoverArtFetcher, accent: AccentState, open: (Artist) -> Unit) {
    val rowState = rememberLazyListState()
    // Keep horizontal drags on a scrollable carousel from spilling into the outer tab HorizontalPager.
    val isolateHorizontal = remember(rowState) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset =
                if (rowState.canScrollForward || rowState.canScrollBackward) Offset(available.x, 0f) else Offset.Zero
            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity =
                if (rowState.canScrollForward || rowState.canScrollBackward) Velocity(available.x, 0f) else Velocity.Zero
        }
    }
    Column(Modifier.padding(top = 8.dp, bottom = 4.dp).testTag("recentArtists")) {
        Text("RECENTLY PLAYED", Modifier.padding(bottom = 10.dp).semantics { heading() }, fontSize = 12.sp,
            fontWeight = FontWeight(650), letterSpacing = 1.5.sp, color = LibText2)
        LazyRow(state = rowState, modifier = Modifier.nestedScroll(isolateHorizontal), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            items(faces, key = { it.id }) { artist ->
                val menus = dev.coda.android.ui.menu.LocalItemMenus.current
                Column(Modifier.width(64.dp).combinedClickable(onClick = { open(artist) }, onLongClick = { menus?.artist(artist) },
                    onLongClickLabel = "Artist actions").testTag("recent-${artist.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    ArtistAvatar(artist, fetcher, 64.dp, accent)
                    Text(artist.name, Modifier.padding(top = 6.dp), fontSize = 12.sp, fontWeight = FontWeight(600), color = LibText1,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

/** Responsive grid tile: centered circular avatar/monogram, artist name (max 2 lines centered), subtle release count. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ArtistTile(artist: Artist, fetcher: CoverArtFetcher, accent: AccentState, highlight: IntRange?, open: (Artist) -> Unit) {
    val menus = dev.coda.android.ui.menu.LocalItemMenus.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).testTag("artist-${artist.id}")
            .combinedClickable(onClick = { open(artist) }, onLongClick = { menus?.artist(artist) }, onLongClickLabel = "Artist actions")
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
            ArtistAvatar(artist, fetcher, maxWidth, accent)
        }
        Text(buildAnnotatedString {
            val range = highlight?.takeIf { !it.isEmpty() && it.last < artist.name.length }
            if (range == null) append(artist.name) else {
                append(artist.name.substring(0, range.first))
                withStyle(SpanStyle(color = accent.text, fontWeight = FontWeight(700))) { append(artist.name.substring(range.first, range.last + 1)) }
                append(artist.name.substring(range.last + 1))
            }
        }, Modifier.padding(top = 8.dp), fontSize = 13.5.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium,
            color = LibText1, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        artist.albumCount?.let {
            Text(pluralStringResource(R.plurals.releases, it, it), Modifier.padding(top = 2.dp),
                fontSize = 11.5.sp, lineHeight = 15.sp, color = LibText3, maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}
