package com.movieroulettetuesday.app.taste

import kotlinx.serialization.Serializable

/**
 * The 1.3 Spin options sheet (mockup `rewatch.png`, frame 2). All three default to off, so the classic
 * spin stays the default and stays fair. Stored on the device only, in `personalization.json`.
 */
@Serializable
data class SpinOptions(
    /** Taste-weighted wheel: lands on a category you like (shared `spin_for_me`). Needs Personalize on. */
    val spinForMe: Boolean = false,
    /** Spin for me may also pick watched movies you rated 4 stars or more (shared `rewatch` rule). */
    val includeRewatches: Boolean = false,
    /** Only movies streaming (or free) on My Services, for classic spins and Spin for me alike. */
    val onlyMyServices: Boolean = false,
) {
    companion object {
        const val SPIN_FOR_ME_TITLE = "Spin for me"
        const val SPIN_FOR_ME_DETAIL = "Lands on categories you like"
        const val REWATCH_TITLE = "Include rewatches"
        const val REWATCH_DETAIL = "Adds your 4- and 5-star movies"
        const val SERVICES_TITLE = "Only my services"
        const val SERVICES_DETAIL = "Only movies on the services you picked"
        const val SERVICES_NEEDS_PICK = "Pick your services in Settings › My services first"
        const val FOOTER = "A classic spin stays the default and stays fair. These options are remembered until you turn them off."
    }
}
