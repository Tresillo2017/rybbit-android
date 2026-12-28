package app.rybbitclient.feature.overview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.rybbitclient.core.ui.components.ExpressiveRefreshBox
import app.rybbitclient.core.ui.glass.LocalChromePadding
import app.rybbitclient.core.ui.theme.Spacing
import app.rybbitclient.di.LocalAppContainer

/**
 * The Overview tab, the main dashboard: six KPI tiles with deltas, a trend chart for the selected KPI, and five breakdown cards with "show more" sheets.
 *
 * Parameters:
 * - [siteId]: Site.analyticsId for API calls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewScreen(siteId: String) {
    val container = LocalAppContainer.current
    val viewModel: OverviewViewModel = viewModel(key = "overview-$siteId") {
        OverviewViewModel(siteId, container.analyticsRepository, container.siteQueryState)
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    OverviewList(state = state, viewModel = viewModel)
    state.fullList?.let { list ->
        FullListSheet(
            list = list,
            title = breakdownTitle(list.parameter),
            onRowSelected = { raw -> viewModel.selectBreakdownValue(list.parameter, raw) },
            onLoadMore = viewModel::loadMoreFullList,
            onDismiss = viewModel::closeFullList,
        )
    }
}

@Composable
private fun OverviewList(
    state: OverviewUiState,
    viewModel: OverviewViewModel,
) {
    ExpressiveRefreshBox(
        isRefreshing = state.isRefreshing,
        onRefresh = viewModel::refresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        LazyColumn(
            contentPadding = PaddingValues(
                top = LocalChromePadding.current.calculateTopPadding() + Spacing.md,
                bottom = LocalChromePadding.current.calculateBottomPadding() + Spacing.xl,
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "kpis") { KpiSection(state, viewModel) }
            item(key = "trend") { TrendSection(state, viewModel) }
            items(BREAKDOWN_CARDS, key = { it.id }) { card ->
                BreakdownSection(card = card, state = state, viewModel = viewModel)
            }
        }
    }
}

private fun breakdownTitle(parameter: String): String {
    val card = BREAKDOWN_CARDS.firstOrNull { card -> card.tabs.any { it.parameter == parameter } }
    val tab = card?.tabs?.firstOrNull { it.parameter == parameter }
    return if (card == null || tab == null) parameterLabel(parameter) else "${card.title}: ${tab.label}"
}
