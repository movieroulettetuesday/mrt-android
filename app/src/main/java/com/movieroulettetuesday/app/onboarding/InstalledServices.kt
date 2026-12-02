package com.movieroulettetuesday.app.onboarding

import android.content.Context
import com.movieroulettetuesday.app.catalog.Movie
import com.movieroulettetuesday.app.catalog.StreamingInfo
import com.movieroulettetuesday.app.movies.ProviderLaunch

/**
 * Android only (plan decision #8): which catalog services have their app on this phone, so onboarding
 * can pre-pick them. Uses the package names already declared in the manifest `<queries>`; it only asks
 * "is this app installed", runs on the device, and nothing is stored or sent. The user can untick any.
 */
object InstalledServices {
    fun detect(context: Context, providers: List<StreamingInfo.Provider>, sample: Movie): Set<Int> =
        providers.filter { p ->
            val plan = ProviderLaunch.plan(p, sample)
            plan.packages.isNotEmpty() && runCatching { ProviderLaunch.installedPackage(context, plan) }.getOrNull() != null
        }.map { it.id }.toSet()
}
