package app.rybbitclient.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.rybbitclient.core.data.liveCounts
import app.rybbitclient.core.ui.haptics.rememberHaptics
import app.rybbitclient.di.LocalAppContainer

/**
 * One site: wires the shared query state, the live visitor count and an inner NavHost of tab screens
 * into [SiteChrome]. Switching tabs gives a selection haptic.
 * Entering a site notifies [app.rybbitclient.core.query.SiteQueryState] so filters reset on a site change.
 */
@Composable
fun SiteScaffold(siteId: String, siteName: String, navigator: AppNavigator) {
    val container = LocalAppContainer.current
    val siteQueryState = container.siteQueryState
    LaunchedEffect(siteId) { siteQueryState.onSiteOpened(siteId) }
    val query by siteQueryState.query.collectAsStateWithLifecycle()
    val liveCounts = remember(siteId) { container.analyticsRepository.liveCounts(siteId) }
    val liveCount by liveCounts.collectAsStateWithLifecycle(initialValue = null)
    val tabController = rememberNavController()
    val currentDestination = tabController.currentBackStackEntryAsState().value?.destination
    val haptics = rememberHaptics()
    val selected = SiteTab.entries.firstOrNull { tab ->
        currentDestination?.hierarchy?.any { it.hasRoute(tab.routeClass) } == true
    } ?: SiteTab.Overview

    SiteChrome(
        siteName = siteName,
        selected = selected,
        liveCount = liveCount,
        query = query,
        onTabClick = { tab ->
            if (tab != selected) haptics.selection()
            tabController.selectSiteTab(tab)
        },
        onRangeSelected = siteQueryState::setRange,
        onRemoveFilter = siteQueryState::removeFilter,
        onClearFilters = siteQueryState::clearFilters,
        onSwitchSite = navigator::switchSite,
        onOpenSettings = navigator::openSettings,
        onOpenRealtime = { navigator.openRealtime(siteId) },
    ) {
        SiteTabHost(tabController = tabController, siteId = siteId, navigator = navigator)
    }
}

/** Switches the inner tab NavHost. Keeps one copy of each tab, so tab state survives switching. */
internal fun NavHostController.selectSiteTab(tab: SiteTab) {
    navigate(tab.route) {
        popUpTo<OverviewTabRoute> { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
