package com.example.ui.playlist

import androidx.compose.material3.CircularProgressIndicator
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.AppLanguage
import com.example.model.Channel
import com.example.model.ChannelMergeMode
import com.example.model.ChannelQualityVariant
import com.example.model.ChannelSortMode
import com.example.model.GroupSortMode
import com.example.model.HomeSection
import com.example.model.LoginSourceMode
import com.example.model.MainUiState
import com.example.model.PlaylistUiState
import com.example.model.matchesFavorite
import com.example.model.resolveGroupDisplayName
import com.example.viewmodel.EpgScreenState
import kotlinx.coroutines.launch

@Composable
fun PlaylistScreen(
    state: MainUiState,
    epgState: EpgScreenState,
    nowEpochMs: Long,
    activeSection: HomeSection = HomeSection.LIVE,
    showHomeSections: Boolean = false,
    onSelectSection: (HomeSection) -> Unit = {},
    onSelectSourceMode: (LoginSourceMode) -> Unit,
    onUrlChange: (String) -> Unit,
    onClearUrl: () -> Unit,
    onLoadPlaylist: () -> Unit,
    onXtreamServerUrlChange: (String) -> Unit,
    onXtreamUsernameChange: (String) -> Unit,
    onXtreamPasswordChange: (String) -> Unit,
    onLoginXtream: () -> Unit,
    onClearSavedXtream: () -> Unit,
    onReload: () -> Unit,
    onDismissError: () -> Unit,
    onOpenEpgDialog: () -> Unit,
    onDismissEpgDialog: () -> Unit,
    onManualEpgUrlInputChange: (String) -> Unit,
    onClearManualEpgUrlInput: () -> Unit,
    onSaveAndLoadManualEpgUrl: () -> Unit,
    onClearSavedManualEpgUrl: () -> Unit,
    onRefreshEpg: () -> Unit,
    onOpenChangeUrlSheet: () -> Unit,
    onDismissChangeUrlSheet: () -> Unit,
    onOpenLanguageDialog: () -> Unit,
    onDismissLanguageDialog: () -> Unit,
    onSelectLanguage: (AppLanguage) -> Unit,
    onGroupSelected: (String?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearFilters: () -> Unit,
    onToggleGroupCollapsed: (String) -> Unit,
    onChannelClick: (Channel) -> Unit,
    onToggleFavorite: (Channel) -> Unit,
    onOpenChannelMenu: (Channel) -> Unit,
    onDismissChannelMenu: () -> Unit,
    onOpenCategoryMenu: (String) -> Unit,
    onDismissCategoryMenu: () -> Unit,
    onOpenMoveToCategoryDialog: (Channel) -> Unit,
    onDismissMoveToCategoryDialog: () -> Unit,
    onMoveChannelToCategory: (Channel, String) -> Unit,
    onStartMoveChannel: (Channel) -> Unit,
    onStartMoveCategory: (String) -> Unit,
    onMoveActiveItem: (Int) -> Unit,
    onMoveActiveItemToEdge: (Boolean) -> Unit = {},
    onOpenMultiView: () -> Unit = {},
    onConfirmMove: () -> Unit,
    onCancelMove: () -> Unit,
    onHideChannel: (Channel) -> Unit,
    onUnhideChannel: (String) -> Unit,
    onHideCategory: (String) -> Unit,
    onUnhideCategory: (String) -> Unit,
    onOpenLayoutSettingsDialog: () -> Unit,
    onDismissLayoutSettingsDialog: () -> Unit,
    onSelectChannelMergeMode: (ChannelMergeMode) -> Unit = {},
    onSelectManualQuality: (Channel, ChannelQualityVariant) -> Unit = { _, _ -> },
    onDismissManualQualityDialog: () -> Unit = {},
    onOpenEpgGrid: () -> Unit = {},
    onOpenPlaybackSettings: (() -> Unit)? = null,
    onOpenBufferSettings: () -> Unit = {},
    onOpenBrightness: (() -> Unit)? = null,
    onOpenAppearance: () -> Unit = {},
    onOpenBackupRestore: (() -> Unit)? = null,
    onOpenAbout: () -> Unit = {},
    onClearEpgCache: (() -> Unit)? = null,
    onOpenCreateCategoryDialog: () -> Unit = {},
    onDismissCreateCategoryDialog: () -> Unit = {},
    onCreateCategory: (String) -> Unit = {},
    onCreateCategoryAndMoveChannel: (Channel, String) -> Unit = { _, _ -> },
    onDeleteCustomCategory: (String) -> Unit = {},
    onOpenRenameCategoryDialog: (String) -> Unit = {},
    onDismissRenameCategoryDialog: () -> Unit = {},
    onRenameCategory: (String, String) -> Unit = { _, _ -> },
    onOpenRenameChannelDialog: (Channel) -> Unit = {},
    onDismissRenameChannelDialog: () -> Unit = {},
    onRenameChannel: (Channel, String) -> Unit = { _, _ -> },
    onSelectGroupSortMode: (GroupSortMode) -> Unit = {},
    onSelectChannelSortMode: (ChannelSortMode) -> Unit = {},
    onToggleRemoveNamePrefixes: (Boolean) -> Unit = {},
    onResetPlaylistLayout: () -> Unit,
    onChannelFocusRestored: () -> Unit,
    onToggleChannelSelection: (Channel) -> Unit = {},
    onToggleCategorySelection: (String) -> Unit = {},
    onClearSelection: () -> Unit = {},
    onOpenBatchMoveToCategoryDialog: () -> Unit = {},
    onDismissBatchMoveToCategoryDialog: () -> Unit = {},
    onMoveSelectedToCategory: (String, Boolean) -> Unit = { _, _ -> },
    onCreateCategoryAndMoveSelected: (String, Boolean) -> Unit = { _, _ -> },
    onMoveSelectedItems: (Int) -> Unit = {},
    onMoveSelectedItemsToEdge: (Boolean) -> Unit = {},
    onHideSelectedItems: () -> Unit = {},
) {
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val isTvDevice = rememberIsTvDevice()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    var channelMenuFromFavorites by remember { mutableStateOf(false) }
    val enginePrefs = remember(context) { context.getSharedPreferences("player_engine", Context.MODE_PRIVATE) }
    var livePreviewEnabled by remember {
        mutableStateOf(enginePrefs.getBoolean("live_preview_enabled", true))
    }
    DisposableEffect(enginePrefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == "live_preview_enabled") {
                livePreviewEnabled = prefs.getBoolean("live_preview_enabled", true)
            }
        }
        enginePrefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { enginePrefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    fun setLivePreviewEnabled(enabled: Boolean) {
        livePreviewEnabled = enabled
        enginePrefs.edit().putBoolean("live_preview_enabled", enabled).apply()
    }

    fun showMessage(message: String) {
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = message,
                duration = SnackbarDuration.Short,
            )
        }
    }

    fun formatChannelName(channel: Channel): String = channel.fallbackIndex?.let {
        context.getString(R.string.channel_fallback_name_format, it)
    } ?: channel.name

    fun handleToggleFavorite(channel: Channel) {
        val wasFavorite = channel.matchesFavorite(state.favoriteStreamUrls)
        onToggleFavorite(channel)
        val message = context.getString(
            if (wasFavorite) R.string.favorite_removed else R.string.favorite_added,
            formatChannelName(channel),
        )
        showMessage(message)
    }

    fun handleOpenChannelMenu(channel: Channel, fromFavorites: Boolean) {
        channelMenuFromFavorites = fromFavorites
        onOpenChannelMenu(channel)
    }

    fun readClipboardUrl(): String? {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
        return text?.takeIf { it.isNotEmpty() }
    }

    if (state.isAutoSigningIn && state.playlistState !is PlaylistUiState.Loaded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        return
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            val isLandscapeWide = maxWidth >= 640.dp && maxWidth > maxHeight
            val useTvLayout = isTvDevice || isLandscapeWide
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (useTvLayout) {
                            Modifier.background(MaterialTheme.colorScheme.background)
                        } else {
                            Modifier.background(
                                Brush.verticalGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.34f),
                                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.16f),
                                        MaterialTheme.colorScheme.background,
                                        MaterialTheme.colorScheme.surfaceContainerLowest,
                                    ),
                                )
                            )
                        }
                    ),
                contentAlignment = Alignment.TopCenter,
            ) {

            if (state.showChangeUrlSheet) {
                ChangePlaylistUrlOverlay(
                    isTvLayout = useTvLayout,
                    sourceMode = state.sourceMode,
                    urlInput = state.urlInput,
                    xtreamServerUrl = state.xtreamServerUrl,
                    xtreamUsername = state.xtreamUsername,
                    xtreamPassword = state.xtreamPassword,
                    onSelectSourceMode = onSelectSourceMode,
                    onUrlChange = onUrlChange,
                    onClearUrl = onClearUrl,
                    onPasteUrl = { readClipboardUrl()?.let { onUrlChange(it) } },
                    onLoadPlaylist = onLoadPlaylist,
                    onXtreamServerUrlChange = onXtreamServerUrlChange,
                    onXtreamUsernameChange = onXtreamUsernameChange,
                    onXtreamPasswordChange = onXtreamPasswordChange,
                    onPasteXtreamServer = { readClipboardUrl()?.let { onXtreamServerUrlChange(it) } },
                    onLoginXtream = onLoginXtream,
                    onDismiss = onDismissChangeUrlSheet,
                )
            }

            if (state.showLanguageDialog) {
                LanguagePickerDialog(
                    selectedLanguage = state.appLanguage,
                    onSelectLanguage = onSelectLanguage,
                    onDismiss = onDismissLanguageDialog,
                )
            }

            if (epgState.showEpgDialog) {
                EpgSettingsDialog(
                    isTvLayout = useTvLayout,
                    epgSourceKind = epgState.epgSourceKind,
                    epgState = epgState.epgState,
                    manualEpgUrl = epgState.manualEpgUrl,
                    manualEpgUrlInput = epgState.manualEpgUrlInput,
                    onManualEpgUrlInputChange = onManualEpgUrlInputChange,
                    onClearManualEpgUrlInput = onClearManualEpgUrlInput,
                    onPasteManualEpgUrl = { readClipboardUrl()?.let(onManualEpgUrlInputChange) },
                    onSaveAndLoad = onSaveAndLoadManualEpgUrl,
                    onClearSavedManual = onClearSavedManualEpgUrl,
                    onRefresh = onRefreshEpg,
                    onDismiss = onDismissEpgDialog,
                )
            }

            state.channelMenuTarget?.let { channel ->
                val isFav = channel.matchesFavorite(state.favoriteStreamUrls)
                ChannelActionsDialog(
                    channel = channel,
                    isFavorite = isFav,
                    allowMove = !channelMenuFromFavorites,
                    canMoveToCategory = true,
                    categoryRenames = state.categoryRenames,
                    onToggleFavorite = {
                        onDismissChannelMenu()
                        handleToggleFavorite(channel)
                    },
                    onMove = { onStartMoveChannel(channel) },
                    onRename = { onOpenRenameChannelDialog(channel) },
                    onHide = {
                        onHideChannel(channel)
                        showMessage(context.getString(R.string.item_hidden_snackbar, formatChannelName(channel)))
                    },
                    onMoveToCategory = { onOpenMoveToCategoryDialog(channel) },
                    selectionPriority = if (channelMenuFromFavorites) null else state.selectedChannelPriorities[channel.id],
                    onToggleSelect = if (!channelMenuFromFavorites) {
                        { onToggleChannelSelection(channel) }
                    } else null,
                    onDismiss = onDismissChannelMenu,
                )
            }

            state.categoryMenuTarget?.let { groupTitle ->
                val shownTitle = resolveGroupDisplayName(groupTitle, state.categoryRenames)
                val isCustom = groupTitle in state.customCategories
                CategoryActionsDialog(
                    groupTitle = groupTitle,
                    displayTitle = shownTitle,
                    isCustomCategory = isCustom,
                    onMove = { onStartMoveCategory(groupTitle) },
                    onRename = { onOpenRenameCategoryDialog(groupTitle) },
                    onCreateNew = {
                        onDismissCategoryMenu()
                        onOpenCreateCategoryDialog()
                    },
                    onDeleteCustom = if (isCustom) {
                        {
                            onDeleteCustomCategory(groupTitle)
                            showMessage(context.getString(R.string.category_deleted_snackbar, shownTitle))
                        }
                    } else null,
                    onHide = {
                        onHideCategory(groupTitle)
                        showMessage(context.getString(R.string.item_hidden_snackbar, shownTitle))
                    },
                    selectionPriority = state.selectedCategoryPriorities[groupTitle],
                    onToggleSelect = { onToggleCategorySelection(groupTitle) },
                    onDismiss = onDismissCategoryMenu,
                )
            }

            if (state.isBatchMoveToCategoryOpen) {
                BatchMoveToCategoryDialog(
                    selectedCount = state.selectedItemCount,
                    categories = state.visibleCategories,
                    customCategories = state.customCategories,
                    categoryRenames = state.categoryRenames,
                    onSelectCategory = { targetGroup, placeAtTop ->
                        onMoveSelectedToCategory(targetGroup, placeAtTop)
                        showMessage(
                            context.getString(
                                R.string.selection_moved_snackbar,
                                resolveGroupDisplayName(targetGroup, state.categoryRenames),
                            )
                        )
                    },
                    onCreateAndMoveCategory = { newGroup, placeAtTop ->
                        onCreateCategoryAndMoveSelected(newGroup, placeAtTop)
                        showMessage(
                            context.getString(
                                R.string.selection_moved_snackbar,
                                newGroup,
                            )
                        )
                    },
                    onDismiss = onDismissBatchMoveToCategoryDialog,
                )
            }

            state.moveToCategoryTarget?.let { channel ->
                MoveToCategoryDialog(
                    channel = channel,
                    categories = state.visibleCategories,
                    customCategories = state.customCategories,
                    categoryRenames = state.categoryRenames,
                    onSelectCategory = { targetGroup ->
                        onMoveChannelToCategory(channel, targetGroup)
                        showMessage(
                            context.getString(
                                R.string.channel_moved_to_category_snackbar,
                                formatChannelName(channel),
                                resolveGroupDisplayName(targetGroup, state.categoryRenames),
                            )
                        )
                    },
                    onCreateAndMoveCategory = { newGroup ->
                        onCreateCategoryAndMoveChannel(channel, newGroup)
                        showMessage(
                            context.getString(
                                R.string.channel_moved_to_category_snackbar,
                                formatChannelName(channel),
                                newGroup,
                            )
                        )
                    },
                    onDismiss = onDismissMoveToCategoryDialog,
                )
            }

            if (state.showCreateCategoryDialog) {
                CreateCategoryDialog(
                    onConfirm = { newName ->
                        onCreateCategory(newName)
                        showMessage(context.getString(R.string.category_created_snackbar, newName))
                    },
                    onDismiss = onDismissCreateCategoryDialog,
                )
            }

            state.renameCategoryTarget?.let { groupTitle ->
                RenameItemDialog(
                    title = context.getString(R.string.rename_category_title),
                    initialValue = resolveGroupDisplayName(groupTitle, state.categoryRenames),
                    hint = context.getString(R.string.create_category_name_hint),
                    onConfirm = { newName -> onRenameCategory(groupTitle, newName) },
                    onDismiss = onDismissRenameCategoryDialog,
                )
            }

            state.renameChannelTarget?.let { channel ->
                RenameItemDialog(
                    title = context.getString(R.string.rename_channel_title),
                    initialValue = formatChannelName(channel),
                    hint = context.getString(R.string.rename_channel_hint),
                    onConfirm = { newName -> onRenameChannel(channel, newName) },
                    onDismiss = onDismissRenameChannelDialog,
                )
            }

            state.manualQualityTarget?.let { channel ->
                ChannelQualityDialog(
                    channel = channel,
                    onSelectVariant = { variant ->
                        onSelectManualQuality(channel, variant)
                    },
                    onDismiss = onDismissManualQualityDialog,
                )
            }

            if (state.showLayoutSettingsDialog) {
                PlaylistLayoutSettingsDialog(
                    channelMergeMode = state.channelMergeMode,
                    onSelectChannelMergeMode = onSelectChannelMergeMode,
                    groupSortMode = state.groupSortMode,
                    onSelectGroupSortMode = onSelectGroupSortMode,
                    channelSortMode = state.channelSortMode,
                    onSelectChannelSortMode = onSelectChannelSortMode,
                    removeNamePrefixes = state.removeNamePrefixes,
                    onToggleRemoveNamePrefixes = onToggleRemoveNamePrefixes,
                    onOpenCreateCategory = onOpenCreateCategoryDialog,
                    categoryRenames = state.categoryRenames,
                    hiddenCategories = state.hiddenCategories,
                    hiddenChannels = state.hiddenChannels,
                    hasCustomLayout = state.hasCustomLayout,
                    onUnhideCategory = { groupTitle ->
                        onUnhideCategory(groupTitle)
                        showMessage(
                            context.getString(
                                R.string.item_shown_snackbar,
                                resolveGroupDisplayName(groupTitle, state.categoryRenames),
                            )
                        )
                    },
                    onUnhideChannel = { hash ->
                        val item = state.hiddenChannels.firstOrNull { it.channelHash == hash }
                        onUnhideChannel(hash)
                        val name = item?.let { h ->
                            h.fallbackIndex?.let { context.getString(R.string.channel_fallback_name_format, it) } ?: h.name
                        }.orEmpty()
                        if (name.isNotEmpty()) {
                            showMessage(context.getString(R.string.item_shown_snackbar, name))
                        }
                    },
                    onResetLayout = {
                        onResetPlaylistLayout()
                        showMessage(context.getString(R.string.layout_reset_done_snackbar))
                    },
                    onDismiss = onDismissLayoutSettingsDialog,
                )
            }

            AnimatedContent(
                targetState = state.playlistState is PlaylistUiState.Loaded,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "playlist_mode_transition",
                modifier = Modifier.fillMaxSize(),
            ) { isLoaded ->
                if (isLoaded && state.playlistState is PlaylistUiState.Loaded) {
                    if (useTvLayout) {
                        TvLoadedChannelsView(
                            loaded = state.playlistState,
                            isTvDevice = isTvDevice,
                            selectedGroup = state.selectedGroup,
                            searchQuery = state.searchQuery,
                            favoriteStreamUrls = state.favoriteStreamUrls,
                            epgByChannelId = epgState.epgByChannelId,
                            nowEpochMs = nowEpochMs,
                            lastFocusedChannelId = state.lastFocusedChannelId,
                            restoreChannelFocus = state.restoreChannelFocus,
                            hasCustomLayout = state.hasCustomLayout || state.channelMergeMode != ChannelMergeMode.OFF,
                            hiddenCount = state.hiddenCategories.size + state.hiddenChannels.size,
                            activeMoveTarget = state.activeMoveTarget,
                            activeSection = activeSection,
                            showHomeSections = showHomeSections,
                            livePreviewEnabled = livePreviewEnabled,
                            channelMergeMode = state.channelMergeMode,
                            customCategories = state.customCategories,
                            categoryRenames = state.categoryRenames,
                            onToggleLivePreview = { setLivePreviewEnabled(!livePreviewEnabled) },
                            onSelectSection = onSelectSection,
                            onReload = onReload,
                            onOpenEpgDialog = onOpenEpgDialog,
                            onClearEpgCache = onClearEpgCache,
                            onOpenEpgGrid = onOpenEpgGrid,
                            onOpenPlaybackSettings = onOpenPlaybackSettings,
                            onOpenBufferSettings = onOpenBufferSettings,
                            onOpenBrightness = onOpenBrightness,
                            onOpenAppearance = onOpenAppearance,
                            onOpenBackupRestore = onOpenBackupRestore,
                            onOpenAbout = onOpenAbout,
                            onOpenChangeUrlSheet = onOpenChangeUrlSheet,
                            onOpenLanguageDialog = onOpenLanguageDialog,
                            onOpenLayoutSettingsDialog = onOpenLayoutSettingsDialog,
                            onOpenCreateCategoryDialog = onOpenCreateCategoryDialog,
                            onGroupSelected = onGroupSelected,
                            onSearchQueryChange = onSearchQueryChange,
                            onClearFilters = onClearFilters,
                            onChannelClick = onChannelClick,
                            onToggleFavorite = ::handleToggleFavorite,
                            onOpenChannelMenu = ::handleOpenChannelMenu,
                            onOpenCategoryMenu = onOpenCategoryMenu,
                            onMoveUp = { onMoveActiveItem(-1) },
                            onMoveDown = { onMoveActiveItem(1) },
                            onMoveToTop = { onMoveActiveItemToEdge(true) },
                            onMoveToBottom = { onMoveActiveItemToEdge(false) },
                            onOpenMultiView = onOpenMultiView,
                            onConfirmMove = onConfirmMove,
                            onCancelMove = onCancelMove,
                            onChannelFocusRestored = onChannelFocusRestored,
                            selectedChannelPriorities = state.selectedChannelPriorities,
                            selectedCategoryPriorities = state.selectedCategoryPriorities,
                            selectedItemCount = state.selectedItemCount,
                            hasSelectedChannelsInCurrentGroup = state.hasSelectedChannelsInCurrentGroup,
                            onToggleChannelSelection = onToggleChannelSelection,
                            onMoveSelectedUp = { onMoveSelectedItems(-1) },
                            onMoveSelectedDown = { onMoveSelectedItems(1) },
                            onMoveSelectedToTop = { onMoveSelectedItemsToEdge(true) },
                            onOpenBatchMoveToCategory = onOpenBatchMoveToCategoryDialog,
                            onHideSelected = {
                                val count = state.selectedItemCount
                                onHideSelectedItems()
                                showMessage(context.getString(R.string.selection_hidden_snackbar, count))
                            },
                            onClearSelection = onClearSelection,
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 680.dp),
                            ) {
                                PhoneLoadedChannelsView(
                                    loaded = state.playlistState,
                                    selectedGroup = state.selectedGroup,
                                    searchQuery = state.searchQuery,
                                    collapsedGroups = state.collapsedGroups,
                                    favoriteStreamUrls = state.favoriteStreamUrls,
                                    epgByChannelId = epgState.epgByChannelId,
                                    nowEpochMs = nowEpochMs,
                                    lastFocusedChannelId = state.lastFocusedChannelId,
                                    restoreChannelFocus = state.restoreChannelFocus,
                                    hasCustomLayout = state.hasCustomLayout || state.channelMergeMode != ChannelMergeMode.OFF,
                                    hiddenCount = state.hiddenCategories.size + state.hiddenChannels.size,
                                    activeMoveTarget = state.activeMoveTarget,
                                    activeSection = activeSection,
                                    showHomeSections = showHomeSections,
                                    livePreviewEnabled = livePreviewEnabled,
                                    onToggleLivePreview = { setLivePreviewEnabled(!livePreviewEnabled) },
                                    onSelectSection = onSelectSection,
                                    onReload = onReload,
                                    onOpenEpgDialog = onOpenEpgDialog,
                                    onOpenChangeUrlSheet = onOpenChangeUrlSheet,
                                    onOpenLanguageDialog = onOpenLanguageDialog,
                                    onOpenLayoutSettingsDialog = onOpenLayoutSettingsDialog,
                                    onGroupSelected = onGroupSelected,
                                    onSearchQueryChange = onSearchQueryChange,
                                    onClearFilters = onClearFilters,
                                    onToggleGroupCollapsed = onToggleGroupCollapsed,
                                    onChannelClick = onChannelClick,
                                    onToggleFavorite = ::handleToggleFavorite,
                                    onOpenChannelMenu = ::handleOpenChannelMenu,
                                    onOpenCategoryMenu = onOpenCategoryMenu,
                                    onMoveUp = { onMoveActiveItem(-1) },
                                    onMoveDown = { onMoveActiveItem(1) },
                                    onMoveToTop = { onMoveActiveItemToEdge(true) },
                                    onMoveToBottom = { onMoveActiveItemToEdge(false) },
                                    onOpenMultiView = onOpenMultiView,
                                    onConfirmMove = onConfirmMove,
                                    onCancelMove = onCancelMove,
                                    onChannelFocusRestored = onChannelFocusRestored,
                                    selectedChannelPriorities = state.selectedChannelPriorities,
                                    selectedCategoryPriorities = state.selectedCategoryPriorities,
                                    selectedItemCount = state.selectedItemCount,
                                    hasSelectedChannelsInCurrentGroup = state.hasSelectedChannelsInCurrentGroup,
                                    onToggleChannelSelection = onToggleChannelSelection,
                                    onMoveSelectedUp = { onMoveSelectedItems(-1) },
                                    onMoveSelectedDown = { onMoveSelectedItems(1) },
                                    onMoveSelectedToTop = { onMoveSelectedItemsToEdge(true) },
                                    onOpenBatchMoveToCategory = onOpenBatchMoveToCategoryDialog,
                                    onHideSelected = {
                                        val count = state.selectedItemCount
                                        onHideSelectedItems()
                                        showMessage(context.getString(R.string.selection_hidden_snackbar, count))
                                    },
                                    onClearSelection = onClearSelection,
                                )
                            }
                        }
                    }
                } else {
                    if (useTvLayout) {
                        TvUrlEntryHomeView(
                            isTvDevice = isTvDevice,
                            state = state,
                            onSelectSourceMode = onSelectSourceMode,
                            onUrlChange = onUrlChange,
                            onClearUrl = onClearUrl,
                            onPasteUrl = { readClipboardUrl()?.let { onUrlChange(it) } },
                            onLoadClick = {
                                keyboard?.hide()
                                onLoadPlaylist()
                            },
                            onXtreamServerUrlChange = onXtreamServerUrlChange,
                            onXtreamUsernameChange = onXtreamUsernameChange,
                            onXtreamPasswordChange = onXtreamPasswordChange,
                            onPasteXtreamServer = { readClipboardUrl()?.let { onXtreamServerUrlChange(it) } },
                            onLoginXtream = {
                                keyboard?.hide()
                                onLoginXtream()
                            },
                            onClearSavedXtream = onClearSavedXtream,
                            onRetry = {
                                keyboard?.hide()
                                onReload()
                            },
                            onDismissError = onDismissError,
                            onOpenEpgDialog = onOpenEpgDialog,
                            onOpenLanguageDialog = onOpenLanguageDialog,
                        )
                    } else {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.TopCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .widthIn(max = 680.dp),
                            ) {
                                PhoneUrlEntryHomeView(
                                    state = state,
                                    onSelectSourceMode = onSelectSourceMode,
                                    onUrlChange = onUrlChange,
                                    onClearUrl = onClearUrl,
                                    onPasteUrl = { readClipboardUrl()?.let { onUrlChange(it) } },
                                    onLoadClick = {
                                        keyboard?.hide()
                                        onLoadPlaylist()
                                    },
                                    onXtreamServerUrlChange = onXtreamServerUrlChange,
                                    onXtreamUsernameChange = onXtreamUsernameChange,
                                    onXtreamPasswordChange = onXtreamPasswordChange,
                                    onPasteXtreamServer = { readClipboardUrl()?.let { onXtreamServerUrlChange(it) } },
                                    onLoginXtream = {
                                        keyboard?.hide()
                                        onLoginXtream()
                                    },
                                    onClearSavedXtream = onClearSavedXtream,
                                    onRetry = {
                                        keyboard?.hide()
                                        onReload()
                                    },
                                    onDismissError = onDismissError,
                                    onOpenEpgDialog = onOpenEpgDialog,
                                    onOpenLanguageDialog = onOpenLanguageDialog,
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }
}
