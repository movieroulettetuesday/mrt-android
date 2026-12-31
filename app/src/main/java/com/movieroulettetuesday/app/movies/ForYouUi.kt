package com.movieroulettetuesday.app.movies

import com.movieroulettetuesday.app.ui.theme.titleMaxLines
import com.movieroulettetuesday.app.ui.MrtModalBottomSheet
import com.movieroulettetuesday.app.ui.MrtSheetHeader
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.MovieCatalog
import com.movieroulettetuesday.app.catalog.OffCatalogMovie
import com.movieroulettetuesday.app.episodes.PodcastEpisode
import com.movieroulettetuesday.app.suggest.SuggestMovieSheet
import com.movieroulettetuesday.app.taste.ForYouShelves
import com.movieroulettetuesday.app.taste.MoviesRow
import com.movieroulettetuesday.app.taste.Reason
import com.movieroulettetuesday.app.taste.ReasonText
import com.movieroulettetuesday.app.taste.RelatedItem
import com.movieroulettetuesday.app.ui.PosterArt
import com.movieroulettetuesday.app.ui.PosterTile
import com.movieroulettetuesday.app.ui.theme.BrandColors
import com.movieroulettetuesday.app.ui.theme.ratingTextColor
import com.movieroulettetuesday.app.ui.theme.MrtRadius
import com.movieroulettetuesday.app.ui.theme.MrtSpacing

/** The Movies tab's personal part (1.2): shelves from the shared taste model plus the user's lists. */
data class PersonalShelf(
    val shelves: ForYouShelves,
    val lovedMovies: List<String> = emptyList(),
    val personalize: Boolean = true,
)

class PersonalActions(
    val notForMe: (String) -> Unit,
    val undoNotForMe: (String) -> Unit,
    val setStatus: (String, WatchStatus?) -> Unit,
    val openCard: () -> Unit,
    val dismissCard: () -> Unit,
    val openEpisode: (String) -> Unit = {},
    /** Full For You page (with Rewatch Favorites); null hides "See All". */
    val seeAll: (() -> Unit)? = null,
)

/** What a long-press / Why this? acts on. */
data class ShelfPick(val movie: Movie, val reasons: List<Reason>)

@Composable
fun PersonalizeCard(onStart: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier.fillMaxWidth().padding(MrtSpacing.lg, MrtSpacing.sm).testTag("personalize-card"),
        shape = RoundedCornerShape(MrtRadius.large),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Row(Modifier.padding(start = MrtSpacing.lg, top = MrtSpacing.md, end = MrtSpacing.xs), verticalAlignment = Alignment.Top) {
            Icon(Icons.Filled.AutoAwesome, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.padding(top = MrtSpacing.xs))
            Column(Modifier.weight(1f).padding(start = MrtSpacing.md)) {
                Text("Personalize for me", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("Pick 3 movies you love and your services, and For You fills in with shows you'll want to hear.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            IconButton(onDismiss, Modifier.testTag("personalize-card-dismiss")) { Icon(Icons.Filled.Close, "Not now") }
        }
        Button(onStart, Modifier.padding(MrtSpacing.lg, MrtSpacing.sm, MrtSpacing.lg, MrtSpacing.lg).testTag("personalize-card-start")) { Text("Personalize in 30 Seconds") }
    }
}

@Composable
fun ShelfHeader(title: String, subtitle: String?, actionLabel: String? = null, onAction: (() -> Unit)? = null, tag: String) {
    Row(Modifier.fillMaxWidth().padding(start = MrtSpacing.lg, end = MrtSpacing.xs, top = MrtSpacing.lg).testTag(tag), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        if (actionLabel != null && onAction != null) TextButton(onAction, Modifier.testTag("$tag-action")) { Text(actionLabel) }
    }
}

@Composable
fun PosterShelf(
    items: List<ShelfPick>,
    catalog: MovieCatalog,
    shelf: PersonalShelf,
    ratings: PersonalRatings,
    tag: String,
    onOpen: (String) -> Unit,
    onMenu: (ShelfPick, ShelfMenuAction) -> Unit,
    state: LazyListState = rememberLazyListState(),
) {
    val ids = items.map { it.movie.id }
    var seen by remember { mutableStateOf(ids) }
    LaunchedEffect(ids) {
        val previous = seen
        val added = ids.indexOfFirst { it !in previous }
        val removed = previous.indexOfFirst { it !in ids }
        // A replacement card entering at the tail after a dismissal is a backfill, not an Undo restore.
        val restored = added >= 0 && (removed < 0 || added < removed)
        val firstRemoved = previous.isNotEmpty() && previous.first() !in ids
        val atStart = state.firstVisibleItemIndex == 0
        seen = ids
        when {
            // Undo puts a poster back: bring it into view instead of leaving it off-screen behind the anchor.
            restored -> state.animateScrollToItem(added)
            // Not for me on a leading card left the new first poster clipped; snap back to the padded start.
            firstRemoved && atStart -> state.scrollToItem(0)
            atStart && state.firstVisibleItemScrollOffset != 0 -> state.scrollToItem(0)
        }
    }
    LazyRow(
        Modifier.fillMaxWidth().testTag(tag),
        state = state,
        contentPadding = PaddingValues(horizontal = MrtSpacing.lg, vertical = MrtSpacing.sm),
        horizontalArrangement = Arrangement.spacedBy(MrtSpacing.md),
    ) {
        items(items, key = { it.movie.id }) { pick ->
            ShelfTile(pick, catalog, ratings, shelf.lovedMovies, ratings.status(pick.movie.id), onOpen, onMenu, "$tag-${pick.movie.id}", Modifier.animateItem())
        }
    }
}

enum class ShelfMenuAction { Watchlist, Watched, Why, NotForMe }

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ShelfTile(
    pick: ShelfPick,
    catalog: MovieCatalog,
    ratings: PersonalRatings,
    loved: List<String>,
    status: WatchStatus?,
    onOpen: (String) -> Unit,
    onMenu: (ShelfPick, ShelfMenuAction) -> Unit,
    tileTag: String,
    modifier: Modifier = Modifier,
) {
    var menu by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val m = pick.movie
    Box(modifier) {
        PosterTile(
            m, catalog,
            badge = if (m.episodeIds.isNotEmpty()) "On the show" else null,
            subtitle = ReasonText.short(pick.reasons.firstOrNull(), catalog, ratings, loved),
            modifier = Modifier.width(132.dp)
                .combinedClickable(
                    onClick = { onOpen(m.id) },
                    onLongClick = { haptics.performHapticFeedback(HapticFeedbackType.LongPress); menu = true },
                    onLongClickLabel = "More for ${m.title}",
                )
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction("Why this?") { onMenu(pick, ShelfMenuAction.Why); true },
                        CustomAccessibilityAction("Not for me") { onMenu(pick, ShelfMenuAction.NotForMe); true },
                    )
                }
                .testTag(tileTag),
        )
        DropdownMenu(menu, { menu = false }, Modifier.testTag("tile-menu")) {
            val onList = status == WatchStatus.WantToWatch
            MenuItem(if (onList) "Remove from Watchlist" else "Add to Watchlist", if (onList) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder, "menu-watchlist") {
                menu = false; onMenu(pick, ShelfMenuAction.Watchlist)
            }
            MenuItem("Mark Watched", Icons.Filled.Visibility, "menu-watched") { menu = false; onMenu(pick, ShelfMenuAction.Watched) }
            MenuItem("Why This?", Icons.Filled.Info, "menu-why") { menu = false; onMenu(pick, ShelfMenuAction.Why) }
            HorizontalDivider()
            DropdownMenuItem(
                { Text("Not for Me", color = MaterialTheme.colorScheme.error) },
                { menu = false; onMenu(pick, ShelfMenuAction.NotForMe) },
                trailingIcon = { Icon(Icons.Filled.ThumbDown, null, tint = MaterialTheme.colorScheme.error) },
                modifier = Modifier.testTag("menu-not-for-me"),
            )
        }
    }
}

@Composable
private fun MenuItem(label: String, icon: ImageVector, tag: String, onClick: () -> Unit) =
    DropdownMenuItem({ Text(label) }, onClick, trailingIcon = { Icon(icon, null) }, modifier = Modifier.testTag(tag))

private fun reasonIcon(r: Reason): ImageVector = when (r) {
    is Reason.BecauseYouLiked -> Icons.Filled.Star
    is Reason.OnYourServices, is Reason.FreeOn -> Icons.Filled.Tv
    is Reason.FromEpisode, is Reason.WeCovered -> Icons.Filled.Mic
    Reason.OnWatchlist -> Icons.Filled.Bookmark
    else -> Icons.Filled.Category
}

/** "Why this?" (mockup `for-you-v2.png`): the app-written reasons, then Hear the Episode, Watchlist, Not for Me. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhyThisSheet(
    pick: ShelfPick,
    catalog: MovieCatalog,
    ratings: PersonalRatings,
    loved: List<String>,
    episodes: Map<String, PodcastEpisode>,
    onDismiss: () -> Unit,
    onHear: ((String) -> Unit)?,
    onWatchlist: () -> Unit,
    onNotForMe: () -> Unit,
) {
    val m = pick.movie
    MrtModalBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.testTag("why-sheet")) {
        Column(Modifier.padding(horizontal = MrtSpacing.xl).navigationBarsPadding().padding(bottom = MrtSpacing.lg)) {
            MrtSheetHeader("Why this?", onDismiss, titleTag = "why-sheet-title")
            Row(verticalAlignment = Alignment.CenterVertically) {
                PosterArt(m, catalog, Modifier.width(64.dp))
                Column(Modifier.padding(start = MrtSpacing.lg)) {
                    Text(m.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(catalog.subtitle(m), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text("Why this?", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = MrtSpacing.lg, bottom = MrtSpacing.xs))
            pick.reasons.forEachIndexed { i, r ->
                if (i > 0) HorizontalDivider()
                Row(Modifier.fillMaxWidth().padding(vertical = MrtSpacing.md).testTag("why-reason-$i"), verticalAlignment = Alignment.CenterVertically) {
                    Icon(reasonIcon(r), null, tint = if (r is Reason.BecauseYouLiked) BrandColors.JackpotGold else MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(ReasonText.full(r, catalog, ratings, loved, episodes), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = MrtSpacing.md))
                }
            }
            val guid = m.episodeIds.firstOrNull()
            if (guid != null && onHear != null) {
                Button({ onHear(guid) }, Modifier.fillMaxWidth().padding(top = MrtSpacing.md).height(50.dp).testTag("why-hear")) {
                    Icon(Icons.Filled.Headphones, null); Spacer(Modifier.width(MrtSpacing.sm)); Text("Hear the Episode")
                }
            }
            Row(Modifier.padding(top = MrtSpacing.md), horizontalArrangement = Arrangement.spacedBy(MrtSpacing.md)) {
                val onList = ratings.status(m.id) == WatchStatus.WantToWatch
                OutlinedButton(onWatchlist, Modifier.weight(1f).height(48.dp).testTag("why-watchlist")) { Text(if (onList) "On Watchlist" else "Watchlist") }
                OutlinedButton(onNotForMe, Modifier.weight(1f).height(48.dp).testTag("why-not-for-me"),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Not for Me") }
            }
            Text("Worked out on your phone from your ratings, watchlist and spins. Nothing is sent.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = MrtSpacing.lg))
        }
    }
}

/** The personal rows, in [ForYouShelves.rows] order, above Suggest a movie and the full list. */
fun LazyListScope.personalSection(
    personal: PersonalShelf,
    actions: PersonalActions,
    catalog: MovieCatalog,
    ratings: PersonalRatings,
    onOpen: (String) -> Unit,
    onMenu: (ShelfPick, ShelfMenuAction) -> Unit,
    onWatchlistOnServices: () -> Unit,
) {
    val s = personal.shelves
    for (row in s.rows) when (row) {
        MoviesRow.OnboardingCard -> item(key = "personalize-card") { PersonalizeCard(actions.openCard, actions.dismissCard) }
        MoviesRow.ForYou -> {
            val picks = s.forYou.mapNotNull { r -> catalog.movie(r.movieId)?.let { ShelfPick(it, r.reasons) } }
            if (picks.isNotEmpty()) item(key = "for-you") {
                ShelfHeader(
                    if (personal.personalize) "For You" else "Start Here",
                    if (personal.personalize) "From your ratings, watchlist and spins" else "Personalize is off: favorites from the show",
                    "See All".takeIf { actions.seeAll != null }, actions.seeAll, "shelf-for-you",
                )
                PosterShelf(picks, catalog, personal, ratings, "for-you-row", onOpen, onMenu)
            }
        }
        is MoviesRow.BecauseYouLiked -> {
            val anchor = catalog.movie(row.movieId) ?: continue
            val picks = s.because.mapNotNull { r -> r.movieId?.let(catalog::movie)?.let { ShelfPick(it, r.reasons) } }
            if (picks.isNotEmpty()) item(key = "because") {
                ShelfHeader("Because you liked ${anchor.title}", "Shared cast, crew, genre and era", tag = "shelf-because")
                PosterShelf(picks, catalog, personal, ratings, "because-row", onOpen, onMenu)
            }
        }
        is MoviesRow.WatchlistOnServices -> item(key = "watchlist-on-services") {
            Card(
                Modifier.fillMaxWidth().padding(MrtSpacing.lg, MrtSpacing.sm).clickable(onClick = onWatchlistOnServices).testTag("watchlist-on-services"),
                shape = RoundedCornerShape(MrtRadius.medium),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
            ) {
                Row(Modifier.padding(MrtSpacing.lg, MrtSpacing.lg), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Tv, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                    Text(
                        if (row.count == 1) "1 watchlist movie is on your services" else "${row.count} watchlist movies are on your services",
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f).padding(start = MrtSpacing.md),
                    )
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                }
            }
        }
        MoviesRow.OnboardingSheet, MoviesRow.AllMovies -> Unit
    }
}

/** One tile in the If You Like This row: a catalog film (opens its page) or one not on the show yet. */
sealed interface RelatedTile {
    val key: String
    data class Catalog(val pick: ShelfPick) : RelatedTile { override val key get() = pick.movie.id }
    data class OffCatalog(val film: OffCatalogMovie) : RelatedTile { override val key get() = film.id }

    companion object {
        /** Model items to tiles: catalog items need the movie in the catalog, off-catalog items their `offCatalog` entry; first 6. */
        fun resolve(items: List<RelatedItem>, catalog: MovieCatalog): List<RelatedTile> = items.mapNotNull { r ->
            val m = r.movieId?.let(catalog::movie)
            val o = r.tmdbId?.let { catalog.offCatalog[OffCatalogMovie.key(it)] }
            when {
                m != null -> Catalog(ShelfPick(m, r.reasons))
                o != null -> OffCatalog(o)
                else -> null
            }
        }.take(Movie.MAX_RELATED)
    }
}

/**
 * "If You Like This" on Movie and Episode pages: up to six films from the shared related rule, catalog and
 * off-catalog mixed by relatedness. Off-catalog tiles ("Not on the show yet") open a small card; both the tile
 * and the card offer "Suggest it" through [suggestSheet].
 */
@Composable
fun IfYouLikeThis(
    tiles: List<RelatedTile>,
    catalog: MovieCatalog,
    onOpen: ((String) -> Unit)?,
    modifier: Modifier = Modifier,
    /** The page's own movie: off-catalog fallback tiles borrow its first category colour (spec section 5). */
    anchor: Movie? = null,
    suggestSheet: @Composable (initialTitle: String, onDismiss: () -> Unit, onSent: () -> Unit) -> Unit =
        { title, dismiss, sent -> SuggestMovieSheet(catalog.categories, dismiss, initialTitle = title, onSent = sent) },
) {
    if (tiles.isEmpty()) return
    var card by remember { mutableStateOf<OffCatalogMovie?>(null) }
    var suggesting by remember { mutableStateOf<OffCatalogMovie?>(null) }
    val anchorColor = offCatalogFallbackColor(anchor, catalog)
    Column(modifier.fillMaxWidth().testTag("if-you-like-this")) {
        Text("If You Like This", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("Similar genre, era and themes", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyRow(
            Modifier.fillMaxWidth().padding(top = MrtSpacing.md),
            horizontalArrangement = Arrangement.spacedBy(MrtSpacing.md),
        ) {
            items(tiles, key = { it.key }) { t ->
                when (t) {
                    is RelatedTile.Catalog -> {
                        val p = t.pick
                        val tile = Modifier.width(112.dp).testTag("related-${p.movie.id}")
                        PosterTile(
                            p.movie, catalog,
                            subtitle = catalog.subtitle(p.movie).substringBefore(" · "),
                            modifier = if (onOpen != null) tile.clickable(onClickLabel = "Open ${p.movie.title}") { onOpen(p.movie.id) } else tile,
                        )
                    }
                    is RelatedTile.OffCatalog -> OffCatalogTile(t.film, anchorColor, { card = t.film }, { suggesting = t.film })
                }
            }
        }
    }
    // Never stack sheets: while Suggest is open the card is hidden; Cancel brings it back, Send closes both.
    card?.takeIf { suggesting == null }?.let { film ->
        OffCatalogCard(film, anchorColor, onClose = { card = null }, onSuggest = { suggesting = film })
    }
    suggesting?.let { film ->
        suggestSheet(film.suggestionTitle, { suggesting = null }, { suggesting = null; card = null })
    }
}

enum class ForYouTab(val label: String) { NewToMe("New to Me"), Rewatch("Rewatch Favorites") }

/** The full For You page (mockup `rewatch.png`): New to Me / Rewatch Favorites over a two-column poster grid. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForYouPageScreen(
    page: com.movieroulettetuesday.app.taste.ForYouPage,
    catalog: MovieCatalog,
    ratings: PersonalRatings,
    services: List<String>,
    onOpen: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var tab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(ForYouTab.NewToMe) }
    val list = if (tab == ForYouTab.NewToMe) page.newToMe else page.rewatch
    Column(modifier.fillMaxSize().testTag("for-you-page")) {
        androidx.compose.material3.TopAppBar(
            title = { Text("For You") },
            navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            colors = com.movieroulettetuesday.app.holiday.seasonalTopAppBarColors(),
        )
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = MrtSpacing.lg)) {
            ForYouTab.entries.forEachIndexed { i, t ->
                SegmentedButton(
                    tab == t, { tab = t }, SegmentedButtonDefaults.itemShape(i, ForYouTab.entries.size),
                    Modifier.testTag("for-you-tab-${t.name}"),
                ) { Text(t.label) }
            }
        }
        Text(
            if (tab == ForYouTab.NewToMe) "Movies you haven't seen, picked from your taste" else "Movies you've watched and rated 4 stars or more",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(MrtSpacing.lg, MrtSpacing.md, MrtSpacing.lg, MrtSpacing.xs),
        )
        if (list.isEmpty()) {
            Column(Modifier.fillMaxWidth().padding(MrtSpacing.xxxl).testTag("for-you-empty"), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(if (tab == ForYouTab.Rewatch) Icons.Filled.Star else Icons.Filled.AutoAwesome, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
                Text(
                    if (tab == ForYouTab.Rewatch) "Rate a movie 4 stars or more and it'll wait for you here." else "Rate a few movies and For You fills in.",
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, modifier = Modifier.padding(top = MrtSpacing.md),
                )
            }
            return@Column
        }
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            androidx.compose.foundation.lazy.grid.GridCells.Adaptive(150.dp),
            Modifier.fillMaxWidth().testTag("for-you-grid"),
            contentPadding = PaddingValues(MrtSpacing.lg),
            horizontalArrangement = Arrangement.spacedBy(MrtSpacing.lg),
            verticalArrangement = Arrangement.spacedBy(MrtSpacing.lg),
        ) {
            items(list.size, key = { list[it].movieId }) { i ->
                val r = list[i]
                val m = catalog.movie(r.movieId) ?: return@items
                val rewatch = tab == ForYouTab.Rewatch
                Column(Modifier.clickable { onOpen(m.id) }.testTag("page-tile-${m.id}")) {
                    PosterArt(m, catalog, Modifier.fillMaxWidth(), badge = if (rewatch) "Rewatch" else if (m.episodeIds.isNotEmpty()) "On the show" else null,
                        badgeIcon = if (rewatch) Icons.Filled.Replay else Icons.Filled.Mic)
                    Text(m.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = titleMaxLines(),
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = MrtSpacing.sm))
                    val h = ratings.halfStars(m.id)
                    if (rewatch && h != null) Text("You rated ${ReasonText.stars(h)}★", style = MaterialTheme.typography.bodySmall, color = ratingTextColor())
                    val line = if (rewatch) whereLine(m, services) else ReasonText.short(r.reasons.firstOrNull(), catalog, ratings, emptyList())
                    line?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** "Streaming on Hulu" / "Free on Kanopy" for a rewatch tile: your services first, no prices. */
private fun whereLine(m: Movie, services: List<String>): String? {
    val s = m.streaming ?: return null
    val owned = services.map(com.movieroulettetuesday.app.taste.TasteModel::brandKey).toSet()
    fun mine(p: com.movieroulettetuesday.app.catalog.StreamingInfo.Provider) = com.movieroulettetuesday.app.taste.TasteModel.brandKey(p.name) in owned
    s.stream.firstOrNull(::mine)?.let { return "Streaming on ${it.name}" }
    s.free.firstOrNull(::mine)?.let { return "Free on ${it.name}" }
    s.free.firstOrNull()?.let { return "Free on ${it.name}" }
    return s.stream.firstOrNull()?.let { "Streaming on ${it.name}" }
}
