package com.example.ui.tv

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.example.R

enum class TvNavItem {
    SEARCH,
    TV,
    MOVIES,
    SERIES,
    SETTINGS,
}

/**
 * Narrow left (RTL-aware start) navigation rail for Android TV.
 * Collapses to an icon strip when unfocused and smoothly expands with labels
 * whenever any destination inside holds D-pad focus.
 */
@Composable
fun TvSideMenu(
    activeItem: TvNavItem,
    vodAvailable: Boolean,
    onSelectItem: (TvNavItem) -> Unit,
    modifier: Modifier = Modifier,
    focusRequesterForActive: FocusRequester? = null,
    onExitToContent: (() -> Unit)? = null,
) {
    var hasRailFocus by remember { mutableStateOf(false) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val railWidth by animateDpAsState(
        targetValue = if (hasRailFocus) 196.dp else 56.dp,
        animationSpec = tween(durationMillis = 160),
        label = "tv_side_menu_width",
    )

    val topItems = remember {
        listOf(
            Triple(TvNavItem.SEARCH, Icons.Rounded.Search, R.string.tv_nav_search),
            Triple(TvNavItem.TV, Icons.Rounded.LiveTv, R.string.tv_nav_tv),
            Triple(TvNavItem.MOVIES, Icons.Rounded.Movie, R.string.tv_nav_movies),
            Triple(TvNavItem.SERIES, Icons.Rounded.Tv, R.string.tv_nav_series),
        )
    }

    Column(
        modifier = modifier
            .width(railWidth)
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .onFocusChanged { focusState ->
                hasRailFocus = focusState.hasFocus
            }
            .onPreviewKeyEvent { keyEvent ->
                if (keyEvent.type != KeyEventType.KeyDown || onExitToContent == null) {
                    return@onPreviewKeyEvent false
                }
                val isForwardKey = if (isRtl) {
                    keyEvent.key == Key.DirectionLeft
                } else {
                    keyEvent.key == Key.DirectionRight
                }
                if (isForwardKey) {
                    onExitToContent()
                    true
                } else {
                    false
                }
            }
            .padding(vertical = 12.dp, horizontal = 6.dp)
            .testTag("tv_side_menu"),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // Compact original brand mark header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(42.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LiveTv,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (hasRailFocus) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            topItems.forEach { (navItem, icon, labelRes) ->
                val isVodDisabled = !vodAvailable && (navItem == TvNavItem.MOVIES || navItem == TvNavItem.SERIES)
                TvSideMenuItem(
                    icon = icon,
                    label = stringResource(labelRes),
                    expanded = hasRailFocus,
                    isSelected = activeItem == navItem,
                    dimmed = isVodDisabled,
                    focusRequester = if (activeItem == navItem) focusRequesterForActive else null,
                    onClick = { onSelectItem(navItem) },
                    testTag = "tv_nav_${navItem.name.lowercase()}",
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            TvSideMenuItem(
                icon = Icons.Rounded.Settings,
                label = stringResource(R.string.tv_nav_settings),
                expanded = hasRailFocus,
                isSelected = activeItem == TvNavItem.SETTINGS,
                dimmed = false,
                focusRequester = if (activeItem == TvNavItem.SETTINGS) focusRequesterForActive else null,
                onClick = { onSelectItem(TvNavItem.SETTINGS) },
                testTag = "tv_nav_settings",
            )
        }
    }
}

@Composable
private fun TvSideMenuItem(
    icon: ImageVector,
    label: String,
    expanded: Boolean,
    isSelected: Boolean,
    dimmed: Boolean,
    focusRequester: FocusRequester?,
    onClick: () -> Unit,
    testTag: String,
) {
    var isFocused by remember { mutableStateOf(false) }

    val containerColor by animateColorAsState(
        targetValue = when {
            isFocused -> MaterialTheme.colorScheme.primary
            isSelected -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 120),
        label = "tv_nav_item_bg",
    )

    val contentColor = when {
        isFocused -> MaterialTheme.colorScheme.onPrimary
        isSelected -> MaterialTheme.colorScheme.onSurface
        dimmed -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val focusMod = if (focusRequester != null) {
        Modifier.focusRequester(focusRequester)
    } else {
        Modifier
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .then(focusMod)
            .clip(RoundedCornerShape(6.dp))
            .background(containerColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(20.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(
                    when {
                        isFocused -> MaterialTheme.colorScheme.onPrimary
                        isSelected -> MaterialTheme.colorScheme.primary
                        else -> Color.Transparent
                    }
                ),
        )
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(20.dp),
        )
        if (expanded) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (isFocused || isSelected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
