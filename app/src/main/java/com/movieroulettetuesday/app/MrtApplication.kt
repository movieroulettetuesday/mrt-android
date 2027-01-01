package com.movieroulettetuesday.app

import android.app.Application
import android.os.Build
import com.movieroulettetuesday.app.catalog.CatalogRepository
import com.movieroulettetuesday.app.catalog.EnrichmentRepository
import com.movieroulettetuesday.app.community.CommunityConfig
import com.movieroulettetuesday.app.community.CommunityService
import com.movieroulettetuesday.app.community.CommunityStore
import com.movieroulettetuesday.app.community.CloudflareCommunityStore
import com.movieroulettetuesday.app.community.InstallSecretStore
import com.movieroulettetuesday.app.community.PollOverrides
import com.movieroulettetuesday.app.data.KeyValueStore
import com.movieroulettetuesday.app.data.PrefsKeyValueStore
import com.movieroulettetuesday.app.episodes.AppleEpisodeLinks
import com.movieroulettetuesday.app.episodes.EpisodeFeed
import com.movieroulettetuesday.app.episodes.EpisodeRepository
import com.movieroulettetuesday.app.ui.ArtworkLoader
import com.movieroulettetuesday.app.roulette.SpinHistoryStore
import com.movieroulettetuesday.app.movies.MyServices
import com.movieroulettetuesday.app.movies.PersonalRatingsStore
import com.movieroulettetuesday.app.settings.AppPreferences
import com.movieroulettetuesday.app.episodes.RssFeedParser
import com.movieroulettetuesday.app.notifications.NewEpisodeChecker
import com.movieroulettetuesday.app.notifications.NewEpisodeNotifier
import com.movieroulettetuesday.app.notifications.NewEpisodeSchedule
import com.movieroulettetuesday.app.notifications.NewEpisodeWatermarkStore
import com.movieroulettetuesday.app.notifications.WhereToWatchChecker
import com.movieroulettetuesday.app.notifications.WhereToWatchNotifierImpl
import com.movieroulettetuesday.app.notifications.WhereToWatchSchedule
import com.movieroulettetuesday.app.notifications.WhereToWatchStore
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import com.movieroulettetuesday.app.actions.ActionCoordinator
import com.movieroulettetuesday.app.actions.DeepLink
import com.movieroulettetuesday.app.actions.PlatformActionSpeaker
import com.movieroulettetuesday.app.search.CatalogIndexer
import com.movieroulettetuesday.app.suggestions.MlKitSuggestionModel
import com.movieroulettetuesday.app.suggestions.SuggestionModel
import com.movieroulettetuesday.app.suggestions.UnavailableSuggestionModel

/** Process-wide singletons (no DI framework yet). */
class MrtApplication : Application() {
    /** App-lifetime work (catalog refresh after a feed fetch). */
    val appScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.Main.immediate)

    /** Unit tests (Robolectric) stay on the bundled list: deterministic and offline (iOS: bundledOnly). */
    val isUnderTest: Boolean get() = Build.FINGERPRINT == "robolectric"

    /** Cache written by another versionCode is ignored, like iOS's CFBundleVersion check. */
    val catalogRepository: CatalogRepository by lazy {
        CatalogRepository.create(this, build = BuildConfig.VERSION_CODE.toString(), networkEnabled = !isUnderTest).also { repo ->
            // 1.3: every applied refresh (launch, pull-to-refresh, background) updates widgets + runs Where to Watch compare.
            repo.onRefreshed = { catalog ->
                widgetBridge.catalogUpdated()
                whereToWatchChecker.onCatalogRefreshed(catalog)
            }
        }
    }

    /** 1.3 movie synopses + tags (live GitHub enrichment.json with disk cache + bundled fallback). */
    val enrichmentRepository: EnrichmentRepository by lazy {
        EnrichmentRepository.create(this, build = BuildConfig.VERSION_CODE.toString(), networkEnabled = !isUnderTest)
    }

    /** 1.3 "What We Had for Dinner" on Episode Detail (live GitHub dinners.json with disk cache + bundled fallback). */
    val dinnersRepository: com.movieroulettetuesday.app.episodes.DinnersRepository by lazy {
        com.movieroulettetuesday.app.episodes.DinnersRepository.create(this, build = BuildConfig.VERSION_CODE.toString(), networkEnabled = !isUnderTest)
    }

    /** Per-episode poll overrides (live GitHub polls.json with disk cache + bundled fallback). */
    val pollOverridesRepository: com.movieroulettetuesday.app.community.PollOverridesRepository by lazy {
        com.movieroulettetuesday.app.community.PollOverridesRepository.create(this, build = BuildConfig.VERSION_CODE.toString(), networkEnabled = !isUnderTest)
    }

    /** Best-effort parallel refresh of all live GitHub JSON datasets (movies, enrichment, dinners). */
    suspend fun refreshLiveData(): Boolean = coroutineScope {
        val movies = async { catalogRepository.refresh() }
        val enrichment = async { enrichmentRepository.refresh() }
        val dinners = async { dinnersRepository.refresh() }
        val polls = async { pollOverridesRepository.refresh() }
        val moviesUpdated = movies.await()
        val enrichmentUpdated = enrichment.await()
        val dinnersUpdated = dinners.await()
        val pollsUpdated = polls.await()
        moviesUpdated || enrichmentUpdated || dinnersUpdated || pollsUpdated
    }

    override fun onCreate() {
        super.onCreate()
        ArtworkLoader.enabled = !isUnderTest
        ArtworkLoader.diskDir = File(cacheDir, "artwork")
        if (!isUnderTest) suggestionModel = MlKitSuggestionModel()
        if (!isUnderTest) nlSearchModel = com.movieroulettetuesday.app.search.nl.MlKitNLSearchModel()
        // 1.2: fix existingUser now, before anything this session writes ratings, spins or services.
        personalization.value
        if (!isUnderTest && preferences.newEpisodeAlerts.value) NewEpisodeSchedule.schedule(this) // KEEP: no reset
        if (!isUnderTest && preferences.whereToWatchAlerts.value) WhereToWatchSchedule.schedule(this) // KEEP: no reset
        val config = if (isUnderTest) CommunityConfig.disabled
        else CommunityConfig.fromBuild(BuildConfig.MRT_COMMUNITY_URL)
        if (config.canRead) {
            community = createCommunity(CloudflareCommunityStore(config, InstallSecretStore.create(this)))
            // Jackpot averages: one bulk read once the catalog has loaded (iOS 56606a6).
            appScope.launch {
                val loaded = catalogRepository.state.first { it is CatalogRepository.State.Loaded } as CatalogRepository.State.Loaded
                refreshListenerAverages(loaded.catalog)
            }
        }
    }

    private suspend fun refreshListenerAverages(catalog: com.movieroulettetuesday.app.catalog.MovieCatalog?) {
        val c = community ?: return
        catalog ?: return
        c.refreshListenerAverages(catalog.movies.map { it.id })
    }

    /** Listener averages (movie id -> stars) for the Infamous Jackpot's `RatingWeightedSelector` (iOS 1.0.1). */
    val listenerAverages: () -> Map<String, Double> = { community?.knownAverages().orEmpty() }

    /**
     * Listener polls, ratings, and suggestions backed by the Cloudflare Phase A community API.
     * null under tests or when MRT_COMMUNITY_URL is empty. Tests can set it.
     */
    var community: CommunityService? = null

    fun createCommunity(store: CommunityStore): CommunityService {
        val initial = pollOverridesRepository.loadSync()
        return CommunityService(store, settings, initial, pollOverridesProvider = { pollOverridesRepository.overrides.value ?: initial })
    }

    val appVersion: String get() = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"

    /** Local app settings (iOS UserDefaults / @AppStorage). */
    val settings: KeyValueStore by lazy { PrefsKeyValueStore.of(this) }

    /**
     * 1.4 in-app episode playback: one player for the process, so it keeps playing across tabs,
     * screens and rotation. Tests swap in a fake engine through [episodePlayerFactory].
     */
    var episodePlayerFactory: ((android.content.Context) -> com.movieroulettetuesday.app.episodes.playback.EpisodePlayerController)? = null

    val episodePlayer: com.movieroulettetuesday.app.episodes.playback.EpisodePlayerController by lazy {
        episodePlayerFactory?.invoke(this) ?: run {
            lateinit var controller: com.movieroulettetuesday.app.episodes.playback.EpisodePlayerController
            val focus = com.movieroulettetuesday.app.episodes.playback.AndroidEpisodeAudioFocus(this) { controller.onFocusChange(it) }
            controller = com.movieroulettetuesday.app.episodes.playback.EpisodePlayerController(
                engine = com.movieroulettetuesday.app.episodes.playback.MediaPlayerEpisodeAudioEngine(),
                focus = focus,
                noisy = com.movieroulettetuesday.app.episodes.playback.AndroidNoisyOutputMonitor(this),
                scope = appScope,
                pollPosition = !isUnderTest,
                memory = com.movieroulettetuesday.app.episodes.playback.PlaybackMemory(settings),
            )
            controller
        }
    }

    /** Buzzsprout feed; offline (no fetch, no cache) under tests. */
    val episodeRepository: EpisodeRepository by lazy {
        EpisodeRepository(
            cacheFile = if (isUnderTest) null else File(filesDir, EpisodeFeed.CACHE_FILE),
            settings = settings,
            fetch = if (isUnderTest) null else EpisodeFeed::httpGet,
        ).also { repo ->
            // iOS ContentView: episodes already visible in the app never alert later.
            repo.onEpisodesApplied = {
                if (preferences.newEpisodeAlerts.value) episodeWatermarks.markSeen(it)
                widgetBridge.publishLatestEpisode(it)
            }
            // iOS ContentView: live JSON datasets refresh at launch and after each feed fetch.
            repo.onNetworkFetched = {
                appScope.launch {
                    refreshLiveData()
                    refreshListenerAverages((catalogRepository.state.value as? CatalogRepository.State.Loaded)?.catalog)
                }
            }
        }
    }

    val episodeWatermarks: NewEpisodeWatermarkStore by lazy { NewEpisodeWatermarkStore(settings) }
    val episodeNotifier: NewEpisodeNotifier by lazy { NewEpisodeNotifier(this) }

    /** Background new-episode check; replaceable in tests. */
    var newEpisodeChecker: NewEpisodeChecker
        get() = checkerOverride ?: NewEpisodeChecker(
            preferences, episodeWatermarks,
            fetch = {
                if (isUnderTest) error("offline under tests")
                withContext(Dispatchers.IO) { RssFeedParser.parse(EpisodeFeed.httpGet(EpisodeFeed.URL)).episodes }
            },
            notifier = episodeNotifier,
        ).also { checkerOverride = it }
        set(value) { checkerOverride = value }
    private var checkerOverride: NewEpisodeChecker? = null

    val whereToWatchStore: WhereToWatchStore by lazy { WhereToWatchStore(settings) }
    val whereToWatchNotifier: WhereToWatchNotifierImpl by lazy { WhereToWatchNotifierImpl(this) }

    /** 1.3 Where to Watch alerts: compare after each catalog refresh; replaceable in tests. */
    var whereToWatchChecker: WhereToWatchChecker
        get() = whereToWatchOverride ?: WhereToWatchChecker(
            preferences, whereToWatchStore,
            watchlist = { personalRatings.ratings.value.watchlist },
            services = { myServices.value },
            notifier = whereToWatchNotifier,
            refreshCatalog = {
                // Applied refreshes call back into the checker through CatalogRepository.onRefreshed.
                if (!isUnderTest) { catalogRepository.load(); catalogRepository.refresh() }
            },
        ).also { whereToWatchOverride = it }
        set(value) { whereToWatchOverride = value }
    private var whereToWatchOverride: WhereToWatchChecker? = null

    /** Home-screen widget data (latest episode, last spin); no widget refresh under tests. */
    val widgetBridge: com.movieroulettetuesday.app.widget.WidgetBridge by lazy {
        if (isUnderTest) {
            com.movieroulettetuesday.app.widget.WidgetBridge(
                com.movieroulettetuesday.app.widget.WidgetSnapshotStore(File(cacheDir, "test-" + com.movieroulettetuesday.app.widget.WidgetSnapshotStore.FILE_NAME)),
                refresh = {},
            )
        } else {
            com.movieroulettetuesday.app.widget.WidgetBridge.create(this)
        }
    }

    /** A widget tap asks the UI to open this movie (iOS `mrt://movie/<id>`). */
    val pendingMovie = MutableStateFlow<String?>(null)

    /** A tapped notification asks the UI to open this episode (iOS AppRouter). */
    val pendingEpisode = MutableStateFlow<String?>(null)

    val appleEpisodeLinks: AppleEpisodeLinks by lazy {
        if (isUnderTest) AppleEpisodeLinks(null, fetch = null) else AppleEpisodeLinks(File(cacheDir, AppleEpisodeLinks.CACHE_FILE))
    }

    val personalRatings: PersonalRatingsStore by lazy {
        PersonalRatingsStore(
            if (isUnderTest) null else File(filesDir, PersonalRatingsStore.FILE_NAME),
        )
    }

    /** Settings › My Services (provider ids), mirrored into a flow for the Movies tab. */
    val myServices: MutableStateFlow<MyServices> by lazy {
        MutableStateFlow(
            MyServices.parse(settings.getString(MyServices.STORAGE_KEY)),
        )
    }

    fun setMyServices(services: MyServices) {
        settings.putString(MyServices.STORAGE_KEY, services.serialized)
        myServices.value = services
    }

    val preferences: AppPreferences by lazy { AppPreferences(settings) }

    /**
     * 1.2 taste state (Personalize switch, loved movies, Not for me, kept spins, onboarding flags).
     * On device only. `existingUser` is fixed on the first 1.2 launch (MRT App rule, never recomputed).
     */
    val personalization: com.movieroulettetuesday.app.taste.PersonalizationStore by lazy {
        com.movieroulettetuesday.app.taste.PersonalizationStore(
            if (isUnderTest) null else File(filesDir, com.movieroulettetuesday.app.taste.PersonalizationStore.FILE_NAME),
        ).also { store ->
            store.markExistingUserOnce {
                com.movieroulettetuesday.app.taste.TasteAdapter.hasExistingData(personalRatings.ratings.value, spinHistory.totalSpins, myServices.value)
            }
        }
    }

    /** wheel-spin.m4a player; silent under tests. */
    val spinSound: com.movieroulettetuesday.app.roulette.SpinFeedback by lazy {
        if (isUnderTest) com.movieroulettetuesday.app.roulette.SpinFeedback.None else com.movieroulettetuesday.app.roulette.SpinSoundPlayer(this)
    }

    /** 1.3 Wheel A ball-drop clip (res/raw/ball_drop.m4a); silent under tests. */
    val ballDropClip: com.movieroulettetuesday.app.roulette.BallDropClip by lazy {
        if (isUnderTest) com.movieroulettetuesday.app.roulette.BallDropClip.None else com.movieroulettetuesday.app.roulette.BallDropClipPlayer(this)
    }

    val spinHistory: SpinHistoryStore by lazy {
        SpinHistoryStore(if (isUnderTest) null else File(filesDir, SpinHistoryStore.FILE_NAME))
    }

    /** 1.2 onboarding over the app (off under unit tests unless a test turns it on). */
    var onboardingEnabled: Boolean = !isUnderTest
    /** The Movies-tab "Personalize for me" card asked for onboarding steps 1–2. */
    val onboardingFromCard = MutableStateFlow(false)
    /** Onboarding finished: show the Movies tab (For You). */
    val pendingMoviesTab = MutableStateFlow(false)

    /** A launcher shortcut or `mrt://` intent waiting for the UI. */
    val pendingLink = MutableStateFlow<DeepLink?>(null)
    val pendingSpin = MutableStateFlow(false)
    val pendingSuggest = MutableStateFlow(false)
    val pendingWatchlist = MutableStateFlow(false)
    /** `mrt://search` text for the Movies / Episodes field; consumed by the list screen. */
    val pendingMovieSearch = MutableStateFlow<String?>(null)
    /** 1.3 enrichment tag chip tap: open Movies filtered to this tag; consumed by MoviesScreen. */
    val pendingMovieTag = MutableStateFlow<String?>(null)
    val pendingEpisodeSearch = MutableStateFlow<String?>(null)
    /** NL chips that travel with [pendingMovieSearch] / [pendingEpisodeSearch] on a list switch (null for deep links). */
    val pendingMovieNLFilter = MutableStateFlow<com.movieroulettetuesday.app.search.nl.NLSearchFilter?>(null)
    val pendingEpisodeNLFilter = MutableStateFlow<com.movieroulettetuesday.app.search.nl.NLSearchFilter?>(null)

    /** On-device NL search model (Gemini Nano via ML Kit Prompt API). Tests replace this with a fake. */
    var nlSearchModel: com.movieroulettetuesday.app.search.nl.NLSearchModel = com.movieroulettetuesday.app.search.nl.UnavailableNLSearchModel
    private var nlDownloadRequested = false

    /** checkStatus() said DOWNLOADABLE: ask AICore for the model once per process (never a cloud fallback). */
    fun requestNLModelDownload() {
        if (nlDownloadRequested) return
        nlDownloadRequested = true
        val model = nlSearchModel
        appScope.launch { model.download() }
    }
    /** Open this movie’s Where to Watch section after [pendingMovie] navigation. */
    val pendingWhereToWatch = MutableStateFlow<String?>(null)

    /** On-device Pick for Me model. Tests replace this with a fake. */
    var suggestionModel: SuggestionModel = UnavailableSuggestionModel
        get() = field
        set(value) { field = value }

    val catalogIndexer: CatalogIndexer by lazy {
        CatalogIndexer(this, enabled = !isUnderTest)
    }

    private val platformSpeaker: PlatformActionSpeaker? by lazy {
        if (isUnderTest) null else PlatformActionSpeaker(this)
    }

    /** Spoken lines captured under tests (no TTS). */
    val spoken = mutableListOf<String>()

    fun coordinator(): ActionCoordinator = ActionCoordinator(
        catalog = { catalogRepository.catalog },
        ratings = personalRatings,
        episodes = { episodeRepository.state.value.episodes },
        snapshot = { widgetBridge.snapshot() },
        services = { myServices.value },
        appleMap = { appleEpisodeLinks.trackIds.value },
    )

    /**
     * Dismisses a leftover Roulette reveal (or suggestion card). [RouletteRoute] registers
     * the implementation while it is composed, and keeps a ViewModel-only fallback after
     * that so a deep link can still clear leftover overlay state.
     */
    @Volatile var overlayDismiss: (() -> Unit)? = null

    fun dismissOverlays() { overlayDismiss?.invoke() }

    /** Queue a deep link for [com.movieroulettetuesday.app.ui.MrtApp] to execute. */
    fun dispatch(link: DeepLink) {
        pendingLink.value = link
    }

    fun speak(text: String, screenVisible: Boolean = true) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        spoken += trimmed
        platformSpeaker?.deliver(trimmed, screenVisible)
    }
}
