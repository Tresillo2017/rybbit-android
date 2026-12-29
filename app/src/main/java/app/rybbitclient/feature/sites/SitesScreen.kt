package app.rybbitclient.feature.sites

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Clear
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.rybbitclient.core.network.Unauthorized
import app.rybbitclient.core.ui.components.EmptyView
import app.rybbitclient.core.ui.components.ErrorView
import app.rybbitclient.core.ui.components.ExpressiveRefreshBox
import app.rybbitclient.core.ui.components.LiveBadge
import app.rybbitclient.core.ui.components.LoadingView
import app.rybbitclient.core.ui.components.Sparkline
import app.rybbitclient.core.ui.format.formatFullNumber
import app.rybbitclient.core.ui.glass.LocalChromePadding
import app.rybbitclient.core.ui.glass.glass
import app.rybbitclient.core.ui.haptics.rememberHaptics
import app.rybbitclient.core.ui.theme.Spacing
import app.rybbitclient.core.ui.theme.metricValue
import app.rybbitclient.di.LocalAppContainer
import app.rybbitclient.feature.common.toErrorCopy

/**
 * The first screen of the main flow: every organization and its sites, with live visitor counts.
 * Tapping a site remembers it and opens its dashboard. The top bar switches servers and opens Settings.
 *
 * Parameters:
 * - [onSiteSelected]: siteId is Site.analyticsId; siteName is the display name.
 * - [onOpenSettings]: Open Settings (instance management).
 * - [onAddInstance]: Open the add-instance flow.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SitesScreen(
    onSiteSelected: (siteId: String, siteName: String) -> Unit,
    onOpenSettings: () -> Unit,
    onAddInstance: () -> Unit,
) {
    val container = LocalAppContainer.current
    val viewModel: SitesViewModel = viewModel(key = "sites") {
        SitesViewModel(container.analyticsRepository, container.instanceRepository)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val switcher by viewModel.switcher.collectAsStateWithLifecycle()
    val currentOnSiteSelected by rememberUpdatedState(onSiteSelected)
    LaunchedEffect(viewModel) {
        viewModel.autoOpenSite.collect { site -> currentOnSiteSelected(site.analyticsId, site.name) }
    }

    Scaffold(
        topBar = {
            SitesHeader(
                switcher = switcher,
                onSelectInstance = viewModel::selectInstance,
                onAddInstance = onAddInstance,
                onOpenSettings = onOpenSettings,
            )
        },
    ) { padding ->
        CompositionLocalProvider(LocalChromePadding provides padding) {
            SitesBody(
                state = state,
                modifier = Modifier.fillMaxSize(),
                onQueryChanged = viewModel::onQueryChanged,
                onRefresh = viewModel::refresh,
                onSiteTapped = { site ->
                    viewModel.onSiteTapped(site)
                    onSiteSelected(site.analyticsId, site.name)
                },
                onOpenSettings = onOpenSettings,
            )
        }
    }
}

@Composable
private fun SitesBody(
    state: SitesUiState,
    modifier: Modifier,
    onQueryChanged: (String) -> Unit,
    onRefresh: () -> Unit,
    onSiteTapped: (SiteItem) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val statusModifier = modifier.padding(LocalChromePadding.current)
    when (state) {
        SitesUiState.Loading -> LoadingView(modifier = statusModifier)
        is SitesUiState.Error -> SitesError(state, statusModifier, onRetry = onRefresh, onOpenSettings = onOpenSettings)
        is SitesUiState.Content -> SitesContent(state, modifier, onQueryChanged, onRefresh, onSiteTapped)
    }
}

@Composable
private fun SitesError(
    state: SitesUiState.Error,
    modifier: Modifier,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val copy = state.error.toErrorCopy()
    val needsSignIn = state.error is Unauthorized
    ErrorView(
        title = copy.title,
        message = copy.message,
        modifier = modifier,
        onRetry = if (needsSignIn) onOpenSettings else onRetry,
        retryLabel = if (needsSignIn) "Open Settings" else "Try again",
    )
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun SitesContent(
    state: SitesUiState.Content,
    modifier: Modifier,
    onQueryChanged: (String) -> Unit,
    onRefresh: () -> Unit,
    onSiteTapped: (SiteItem) -> Unit,
) {
    ExpressiveRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier,
    ) {
        LazyColumn(
            contentPadding = PaddingValues(
                top = LocalChromePadding.current.calculateTopPadding() + Spacing.sm,
                bottom = LocalChromePadding.current.calculateBottomPadding() + Spacing.lg,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            if (state.showSearch) {
                item(key = "search") {
                    SiteSearchField(query = state.query, onQueryChanged = onQueryChanged)
                }
            }
            sitesSections(state, onSiteTapped)
        }
    }
}

/** Renders the sections, or an empty state when there are no sites or nothing matches the search. */
@OptIn(ExperimentalFoundationApi::class)
private fun LazyListScope.sitesSections(state: SitesUiState.Content, onSiteTapped: (SiteItem) -> Unit) {
    when {
        state.organizations.isEmpty() -> item(key = "empty") {
            EmptyView(
                title = "No sites yet",
                message = "Add a site in Rybbit to see it here. Pull down to refresh once it's set up.",
            )
        }
        state.visibleOrganizations.isEmpty() -> item(key = "no-match") {
            EmptyView(title = "No matching sites", message = "Try a different name or domain.")
        }
        else -> state.visibleOrganizations.forEach { group ->
            item(key = "org-${group.id}") { OrganizationHeader(group.name) }
            items(group.sites, key = { site -> "site-${site.analyticsId}" }) { site ->
                SiteCard(
                    site = site,
                    liveCount = state.liveCounts[site.analyticsId],
                    traffic = state.traffic[site.analyticsId],
                    onClick = { onSiteTapped(site) },
                )
            }
        }
    }
}

@Composable
private fun OrganizationHeader(name: String) {
    Text(
        text = name,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.screenGutter, vertical = Spacing.sm)
            .semantics { heading() },
    )
}

@Composable
private fun SiteCard(site: SiteItem, liveCount: Int?, traffic: SiteTraffic?, onClick: () -> Unit) {
    val domain = site.domain
    val haptics = rememberHaptics()
    Card(
        onClick = {
            haptics.click()
            onClick()
        },
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.screenGutter),
    ) {
        Column(modifier = Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SiteAvatar(site.name)
                Column(modifier = Modifier.weight(1f).padding(horizontal = Spacing.md)) {
                    Text(
                        site.name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (domain != null) {
                        Text(
                            domain,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (liveCount != null) LiveBadge(count = liveCount)
            }
            if (traffic != null) SiteTrafficRow(traffic)
        }
    }
}

@Composable
private fun SiteTrafficRow(traffic: SiteTraffic) {
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
        if (traffic.visitors != null) {
            Column {
                Text(formatFullNumber(traffic.visitors.toDouble()), style = MaterialTheme.typography.metricValue)
                Text(
                    "visitors, 7d",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        // A line needs two days; with fewer there is no shape to show.
        if (traffic.trend.size > 1) Sparkline(values = traffic.trend, modifier = Modifier.weight(1f), height = 40.dp)
    }
}

@Composable
private fun SiteSearchField(query: String, onQueryChanged: (String) -> Unit) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChanged,
        label = { Text("Search sites") },
        singleLine = true,
        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQueryChanged("") }) {
                    Icon(Icons.Outlined.Clear, contentDescription = "Clear search")
                }
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.screenGutter, vertical = Spacing.sm),
    )
}

@Composable
private fun SitesHeader(
    switcher: InstanceSwitcherState,
    onSelectInstance: (String) -> Unit,
    onAddInstance: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp), outlined = false)
            .statusBarsPadding()
            .padding(start = Spacing.screenGutter, end = Spacing.xs, top = Spacing.xs, bottom = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            ProvideTextStyle(MaterialTheme.typography.titleLarge) {
                InstanceSwitcher(switcher = switcher, onSelectInstance = onSelectInstance, onAddInstance = onAddInstance)
            }
        }
        IconButton(onClick = onOpenSettings) {
            Icon(Icons.Outlined.Settings, contentDescription = "Settings")
        }
    }
}
