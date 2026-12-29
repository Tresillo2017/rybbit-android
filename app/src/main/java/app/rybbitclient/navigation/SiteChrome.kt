package app.rybbitclient.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rybbitclient.core.query.AnalyticsQuery
import app.rybbitclient.core.query.DateRange
import app.rybbitclient.core.query.Filter
import app.rybbitclient.core.ui.components.DateRangePickerDialog
import app.rybbitclient.core.ui.components.FilterChipsRow
import app.rybbitclient.core.ui.components.LiveBadge
import app.rybbitclient.core.ui.glass.LocalChromePadding
import app.rybbitclient.core.ui.glass.glass
import app.rybbitclient.core.ui.haptics.rememberHaptics
import app.rybbitclient.core.ui.theme.Spacing
import app.rybbitclient.feature.overview.RANGE_PRESETS
import app.rybbitclient.feature.sessions.activeFilterChips
import app.rybbitclient.feature.sessions.customRangeFromMillis
import app.rybbitclient.feature.sessions.customRangeLabel
import app.rybbitclient.feature.sessions.filterKey
import app.rybbitclient.feature.sessions.utcMidnightMillis

/** Windows at least this wide (dp) swap the floating dock for a side rail (Material "medium" window class). */
private const val RAIL_MIN_WIDTH_DP = 600

/** Presets with their own segment; the rest sit behind the overflow segment. */
private val SEGMENT_KEYS = setOf("today", "24h", "7d", "30d", "90d")

/** The overflow segment grows to fit its label when one of its presets is active. */
private const val ACTIVE_OVERFLOW_WEIGHT = 2.4f

private val HEADER_SHAPE = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
private val DOCK_SHAPE = RoundedCornerShape(32.dp)

/**
 * Chrome for one site: a frosted header (site, live visitors, date range, filters) and, on phones, a
 * frosted floating dock. Both sit over the content, which pads itself by [LocalChromePadding] so it can
 * scroll underneath. Windows 600dp and wider get a rail instead of the dock.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SiteChrome(
    siteName: String,
    selected: SiteTab,
    liveCount: Int?,
    query: AnalyticsQuery,
    onTabClick: (SiteTab) -> Unit,
    onRangeSelected: (DateRange) -> Unit,
    onRemoveFilter: (Filter) -> Unit,
    onClearFilters: () -> Unit,
    onSwitchSite: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRealtime: () -> Unit,
    content: @Composable () -> Unit,
) {
    val useRail = LocalConfiguration.current.screenWidthDp >= RAIL_MIN_WIDTH_DP
    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .glass(HEADER_SHAPE, outlined = false)
                    .statusBarsPadding()
                    .padding(bottom = Spacing.sm),
            ) {
                TitleRow(siteName, liveCount, onSwitchSite, onOpenSettings, onOpenRealtime)
                // The More tab is a menu of reports, each with its own range control.
                if (selected != SiteTab.More) {
                    RangeSegments(range = query.range, onRangeSelected = onRangeSelected)
                    FilterChipsRow(
                        filters = activeFilterChips(query.filters),
                        onRemove = { key -> query.filters.firstOrNull { filterKey(it) == key }?.let(onRemoveFilter) },
                        onClearAll = onClearFilters,
                    )
                }
            }
        },
        bottomBar = {
            if (!useRail) {
                Box(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(start = Spacing.screenGutter, end = Spacing.screenGutter, bottom = Spacing.md)
                        .glass(DOCK_SHAPE)
                        // Keeps the selected pill and labels off the edges, and the end items off the round corners.
                        // Narrow horizontally: every dp here comes out of the five labels' width.
                        .padding(horizontal = Spacing.xs, vertical = Spacing.sm),
                ) {
                    ShortNavigationBar(containerColor = Color.Transparent, windowInsets = WindowInsets(0, 0, 0, 0)) {
                        SiteTab.entries.forEach { tab ->
                            ShortNavigationBarItem(
                                selected = tab == selected,
                                onClick = { onTabClick(tab) },
                                icon = { Icon(tab.icon, contentDescription = null) },
                                label = { Text(tab.label, maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                }
            }
        },
    ) { padding ->
        val direction = LocalLayoutDirection.current
        val chrome = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = padding.calculateLeftPadding(direction),
                    end = padding.calculateRightPadding(direction),
                ),
        ) {
            if (useRail) {
                NavigationRail(modifier = Modifier.padding(chrome), windowInsets = WindowInsets(0, 0, 0, 0)) {
                    SiteTab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = tab == selected,
                            onClick = { onTabClick(tab) },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
            Box(Modifier.weight(1f)) {
                CompositionLocalProvider(LocalChromePadding provides chrome, content = content)
            }
        }
    }
}

@Composable
private fun TitleRow(
    siteName: String,
    liveCount: Int?,
    onSwitchSite: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenRealtime: () -> Unit,
) {
    val haptics = rememberHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        // No start inset: the back button's own 12dp puts the arrow on the screen gutter.
        modifier = Modifier.fillMaxWidth().padding(end = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = {
            haptics.click()
            onSwitchSite()
        }) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Switch site")
        }
        Text(
            text = siteName,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        LiveBadge(
            count = liveCount,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(role = Role.Button, onClickLabel = "Open realtime") {
                    haptics.click()
                    onOpenRealtime()
                }
                .padding(vertical = Spacing.sm),
        )
        Box {
            IconButton(onClick = {
                haptics.click()
                menuOpen = true
            }) {
                Icon(Icons.Filled.MoreVert, contentDescription = "More options")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text("Settings") },
                    onClick = {
                        menuOpen = false
                        onOpenSettings()
                    },
                )
            }
        }
    }
}

/** The date range as one segmented pill that always fits the width, unlike a scrolling chip row. */
@Composable
private fun RangeSegments(range: DateRange, onRangeSelected: (DateRange) -> Unit) {
    val haptics = rememberHaptics()
    var menuOpen by remember { mutableStateOf(false) }
    var pickerOpen by remember { mutableStateOf(false) }
    val custom = range as? DateRange.Custom
    val (segments, overflow) = RANGE_PRESETS.partition { it.key in SEGMENT_KEYS }
    val overflowLabel = custom?.let(::customRangeLabel) ?: overflow.firstOrNull { it.range == range }?.label
    val select = { next: DateRange ->
        if (next != range) haptics.selection()
        onRangeSelected(next)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.screenGutter)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f), CircleShape)
            .padding(horizontal = 4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        segments.forEach { preset ->
            Segment(selected = preset.range == range, onClick = { select(preset.range) }) {
                SegmentText(preset.label)
            }
        }
        Segment(
            selected = overflowLabel != null,
            onClick = {
                haptics.click()
                menuOpen = true
            },
            weight = if (overflowLabel != null) ACTIVE_OVERFLOW_WEIGHT else 1f,
        ) {
            if (overflowLabel != null) {
                SegmentText(overflowLabel)
            } else {
                Icon(Icons.Outlined.MoreHoriz, contentDescription = "More date ranges")
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                overflow.forEach { preset ->
                    DropdownMenuItem(
                        text = { Text(preset.label) },
                        onClick = {
                            menuOpen = false
                            select(preset.range)
                        },
                    )
                }
                DropdownMenuItem(
                    text = { Text("Custom…") },
                    onClick = {
                        menuOpen = false
                        pickerOpen = true
                    },
                )
            }
        }
    }
    if (pickerOpen) {
        DateRangePickerDialog(
            initialStartMillis = custom?.let { utcMidnightMillis(it.start) },
            initialEndMillis = custom?.let { utcMidnightMillis(it.end) },
            onDismiss = { pickerOpen = false },
            onApply = { start, end ->
                haptics.confirm()
                pickerOpen = false
                onRangeSelected(customRangeFromMillis(start, end))
            },
        )
    }
}

@Composable
private fun RowScope.Segment(
    selected: Boolean,
    onClick: () -> Unit,
    weight: Float = 1f,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .weight(weight)
            .padding(vertical = 4.dp)
            .clip(CircleShape)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .selectable(selected = selected, onClick = onClick, role = Role.Tab)
            .heightIn(min = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun SegmentText(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 2.dp).semantics { contentDescription = label },
    )
}
