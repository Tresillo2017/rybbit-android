package app.rybbitclient.core.ui.components

import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.rybbitclient.core.ui.haptics.rememberHaptics
import app.rybbitclient.core.ui.theme.Spacing

/** Scroll behaviour shared by every collapsing bar: large title that folds away as content scrolls. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberCollapsingBarBehavior(): TopAppBarScrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

/**
 * Collapsing Expressive top bar for pushed screens: a large title and a back arrow with a light haptic.
 * Pair [scrollBehavior] with `Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)` on the Scaffold.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveBackTopBar(
    title: String,
    onBack: () -> Unit,
    scrollBehavior: TopAppBarScrollBehavior,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val haptics = rememberHaptics()
    // The same rounded tonal slab as the frosted site header. No blur here: content stops at this bar.
    val barColor = MaterialTheme.colorScheme.surfaceContainer
    MediumFlexibleTopAppBar(
        modifier = Modifier.clip(RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)),
        colors = TopAppBarDefaults.topAppBarColors(containerColor = barColor, scrolledContainerColor = barColor),
        title = {
            Text(
                text = title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.headlineMedium,
            )
        },
        navigationIcon = {
            // The bar insets the button 4dp past the gutter; pull the arrow back onto it.
            IconButton(
                onClick = {
                    haptics.click()
                    onBack()
                },
                modifier = Modifier.offset(x = -Spacing.xs),
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
        },
        actions = actions,
        scrollBehavior = scrollBehavior,
    )
}
