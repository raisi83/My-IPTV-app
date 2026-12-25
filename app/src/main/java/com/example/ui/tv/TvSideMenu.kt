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
import com.example.ui.theme.LocalAppearanceSettings

enum class TvNavItem {
    SEARCH,
    TV,
    MOVIES,
    SERIES,
    SETTINGS,
}

/**
 * Clean narrow left (RTL-aware start) navigation rail matching the high-contrast TV guide layout.
 * Collapses to a crisp icon strip when unfocused and smoothly expands with labels on D-pad focus.
 * Icon sizes honor LocalAppearanceSettings.current.iconSize.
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
    val appearance = LocalAppearanceSettings.current
    var hasRailFocus by remember { mutableStateOf(false) }
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val railWidth by animateDpAsState(
        targetValue = if (hasRailFocus) 204.dp else 62.dp,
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

    val navIconSize = appearance.scaledIconDp(24).dp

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
            .padding(vertical = 18.dp, horizontal = 7.dp)
            .testTag("tv_side_menu"),
        verticalArrangement = Arrangement.Center,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (hasRailFocus) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Spacer(modifier = Modifier.height(2.dp))
            }

            topItems.forEach { (navItem, icon, labelRes) ->
                val isVodDisabled = !vodAvailable && (navItem == TvNavItem.MOVIES || navItem == TvNavItem.SERIES)
                TvSideMenuItem(
                    icon = icon,
                    iconSize = navIconSize,
                    label = stringResource(labelRes),
                    expanded = hasRailFocus,
                    isSelected = activeItem == navItem,
                    dimmed = isVodDisabled,
                    focusRequester = if (activeItem == navItem) focusRequesterForActive else null,
                    onClick = { onSelectItem(navItem) },
                    testTag = "tv_nav_${navItem.name.lowercase()}",
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            TvSideMenuItem(
                icon = Icons.Rounded.Settings,
                iconSize = navIconSize,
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
    iconSize: androidx.compose.ui.unit.Dp,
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
        dimmed -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f)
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
            .clip(RoundedCornerShape(8.dp))
            .background(containerColor)
            .onFocusChanged { isFocused = it.isFocused }
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
        if (expanded) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = if (isFocused || isSelected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
