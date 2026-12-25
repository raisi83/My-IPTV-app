package com.example.viewmodel

import com.example.model.Channel
import com.example.model.ChannelGroup
import com.example.model.ChannelMergeMode
import com.example.model.ChannelSortMode
import com.example.model.FAVORITES_GROUP_KEY
import com.example.model.GroupSortMode
import com.example.model.HiddenCategoryItem
import com.example.model.HiddenChannelItem
import com.example.model.LoginSourceMode
import com.example.model.MainUiState
import com.example.model.MoveTarget
import com.example.model.PlaylistLayout
import com.example.model.PlaylistUiState
import com.example.parser.ChannelMerger
import com.example.storage.PlaylistLayoutStore
import com.example.util.StartupTiming
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Result of applying a [PlaylistLayout] and [ChannelMergeMode] to a playlist's raw channels.
 */
data class AppliedPlaylistLayout(
    val visibleCategories: List<String>,
    val hiddenCategories: List<HiddenCategoryItem>,
    val hiddenChannels: List<HiddenChannelItem>,
    val hasCustomLayout: Boolean,
    val customCategories: Set<String>,
    val categoryRenames: Map<String, String>,
    val channelSortMode: ChannelSortMode,
    val groupSortMode: GroupSortMode,
    val removeNamePrefixes: Boolean,
    val mergedGroups: List<ChannelGroup>,
    val mergedChannels: List<Channel>,
)

/**
 * Owns per-playlist layout state, channel/category management, move mode, menus,
 * sorting, prefix cleanup, merge-mode reapplication, and layout persistence.
 *
 * Reuses [PlaylistLayoutHelper] and [ChannelMerger] without duplicating their logic.
 */
class ChannelLayoutController(
    private val layoutStore: PlaylistLayoutStore,
    private val scope: CoroutineScope,
    private val hashOf: (String) -> String,
    private val readState: () -> MainUiState,
    private val updateState: ((MainUiState) -> MainUiState) -> Unit,
    private val saveMergeMode: suspend (ChannelMergeMode) -> Unit,
) {
    private var currentPlaylistKey: String? = null
    private var rawChannels: List<Channel> = emptyList()
    private var currentLayout: PlaylistLayout = PlaylistLayout()
    private var moveOriginalLayout: PlaylistLayout? = null

    /**
     * Loads the saved layout for the given playlist, applies it together with [mergeMode],
     * stores it as the active layout, and returns the derived groups/channels/metadata.
     */
    suspend fun loadAndApplyPlaylist(
        sourceMode: LoginSourceMode,
        playlistKeySource: String,
        channels: List<Channel>,
        mergeMode: ChannelMergeMode,
    ): AppliedPlaylistLayout {
        val playlistKey = layoutStore.computePlaylistKey(
            sourceMode = sourceMode,
            playlistUrl = playlistKeySource,
        )
        val layoutLoadStartNs = StartupTiming.startMs()
        val loadedLayout = withContext(Dispatchers.IO) {
            layoutStore.load(playlistKey)
        }
        StartupTiming.log(
            stage = "layout_store_load",
            durationMs = StartupTiming.elapsedMs(layoutLoadStartNs),
            details = "customized=${loadedLayout.isCustomized}",
        )
        val (applied, mergedGroups, mergedChannels) = withContext(Dispatchers.Default) {
            val applyStartNs = StartupTiming.startMs()
            val layoutApplied = loadedLayout.applyTo(channels, hashOf)
            StartupTiming.log(
                stage = "layout_applyTo",
                durationMs = StartupTiming.elapsedMs(applyStartNs),
                details = "rawChannels=${channels.size}, customized=${loadedLayout.isCustomized}",
            )
            val mergeStartNs = StartupTiming.startMs()
            val groups = ChannelMerger.mergeGroups(layoutApplied.visibleGroups, mergeMode)
            val merged = groups.flatMap { it.channels }
            StartupTiming.log(
                stage = "channel_merger",
                durationMs = StartupTiming.elapsedMs(mergeStartNs),
                details = "mode=${mergeMode.name}, mergedChannels=${merged.size}, groups=${groups.size}",
            )
            Triple(layoutApplied, groups, merged)
        }
        currentPlaylistKey = playlistKey
        rawChannels = channels
        currentLayout = loadedLayout
        moveOriginalLayout = null
        return AppliedPlaylistLayout(
            visibleCategories = applied.visibleCategories,
            hiddenCategories = applied.hiddenCategories,
            hiddenChannels = applied.hiddenChannels,
            hasCustomLayout = loadedLayout.isCustomized,
            customCategories = loadedLayout.customCategories.toSet(),
            categoryRenames = loadedLayout.categoryRenames,
            channelSortMode = loadedLayout.channelSortMode,
            groupSortMode = loadedLayout.groupSortMode,
            removeNamePrefixes = loadedLayout.removeNamePrefixes,
            mergedGroups = mergedGroups,
            mergedChannels = mergedChannels,
        )
    }

    fun openChannelMenu(channel: Channel) {
        if (readState().activeMoveTarget != null) return
        updateState {
            it.copy(
                channelMenuTarget = channel,
                categoryMenuTarget = null,
            )
        }
    }

    fun dismissChannelMenu() {
        updateState { it.copy(channelMenuTarget = null) }
    }

    fun openCategoryMenu(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY || readState().activeMoveTarget != null) return
        updateState {
            it.copy(
                categoryMenuTarget = groupTitle,
                channelMenuTarget = null,
            )
        }
    }

    fun dismissCategoryMenu() {
        updateState { it.copy(categoryMenuTarget = null) }
    }

    fun openMoveToCategoryDialog(channel: Channel) {
        updateState {
            it.copy(
                channelMenuTarget = null,
                moveToCategoryTarget = channel,
            )
        }
    }

    fun dismissMoveToCategoryDialog() {
        updateState { it.copy(moveToCategoryTarget = null) }
    }

    fun startMoveChannel(channel: Channel) {
        val hash = hashOf(channel.streamUrl)
        moveOriginalLayout = currentLayout
        updateState {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                activeMoveTarget = MoveTarget.ChannelMove(
                    channelId = channel.id,
                    channelHash = hash,
                    groupTitle = channel.groupTitle,
                ),
            )
        }
    }

    fun startMoveCategory(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY) return
        moveOriginalLayout = currentLayout
        updateState {
            it.copy(
                channelMenuTarget = null,
                categoryMenuTarget = null,
                activeMoveTarget = MoveTarget.CategoryMove(groupTitle = groupTitle),
            )
        }
    }

    fun moveActiveItem(delta: Int) {
        if (delta == 0) return
        val state = readState()
        val target = state.activeMoveTarget ?: return
        val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return

        val nextLayout = when (target) {
            is MoveTarget.ChannelMove -> {
                val group = loaded.groups.firstOrNull { it.title == target.groupTitle } ?: return
                PlaylistLayoutHelper.moveChannel(
                    layout = currentLayout,
                    visibleChannelsInGroup = group.channels,
                    hashOf = hashOf,
                    channelHash = target.channelHash,
                    groupTitle = target.groupTitle,
                    delta = delta,
                )
            }

            is MoveTarget.CategoryMove -> {
                PlaylistLayoutHelper.moveCategory(
                    layout = currentLayout,
                    visibleCategories = state.visibleCategories,
                    groupTitle = target.groupTitle,
                    delta = delta,
                )
            }
        }
        if (nextLayout != currentLayout) {
            currentLayout = nextLayout
            applyCurrentLayout()
        }
    }

    fun moveActiveItemToEdge(toTop: Boolean) {
        val state = readState()
        val target = state.activeMoveTarget ?: return
        val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return

        val nextLayout = when (target) {
            is MoveTarget.ChannelMove -> {
                val group = loaded.groups.firstOrNull { it.title == target.groupTitle } ?: return
                PlaylistLayoutHelper.moveChannelToEdge(
                    layout = currentLayout,
                    visibleChannelsInGroup = group.channels,
                    hashOf = hashOf,
                    channelHash = target.channelHash,
                    groupTitle = target.groupTitle,
                    toTop = toTop,
                )
            }

            is MoveTarget.CategoryMove -> {
                PlaylistLayoutHelper.moveCategoryToEdge(
                    layout = currentLayout,
                    visibleCategories = state.visibleCategories,
                    groupTitle = target.groupTitle,
                    toTop = toTop,
                )
            }
        }
        if (nextLayout != currentLayout) {
            currentLayout = nextLayout
            applyCurrentLayout()
        }
    }

    fun confirmMove() {
        if (readState().activeMoveTarget == null) return
        val layoutToSave = currentLayout
        moveOriginalLayout = null
        updateState { it.copy(activeMoveTarget = null) }
        persistLayout(layoutToSave)
    }

    fun cancelMove() {
        val original = moveOriginalLayout
        moveOriginalLayout = null
        if (original != null && original != currentLayout) {
            currentLayout = original
            applyCurrentLayout { it.copy(activeMoveTarget = null) }
        } else {
            updateState { it.copy(activeMoveTarget = null) }
        }
    }

    fun hideChannel(channel: Channel) {
        val hash = hashOf(channel.streamUrl)
        val nextLayout = PlaylistLayoutHelper.hideChannel(currentLayout, hash)
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(channelMenuTarget = null) }
        persistLayout(nextLayout)
    }

    fun unhideChannel(channelHash: String) {
        val nextLayout = PlaylistLayoutHelper.unhideChannel(currentLayout, channelHash)
        currentLayout = nextLayout
        applyCurrentLayout()
        persistLayout(nextLayout)
    }

    fun hideCategory(groupTitle: String) {
        if (groupTitle == FAVORITES_GROUP_KEY) return
        val nextLayout = PlaylistLayoutHelper.hideCategory(currentLayout, groupTitle)
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(categoryMenuTarget = null) }
        persistLayout(nextLayout)
    }

    fun unhideCategory(groupTitle: String) {
        val nextLayout = PlaylistLayoutHelper.unhideCategory(currentLayout, groupTitle)
        currentLayout = nextLayout
        applyCurrentLayout()
        persistLayout(nextLayout)
    }

    fun moveChannelToCategory(channel: Channel, targetGroup: String) {
        if (targetGroup == FAVORITES_GROUP_KEY || targetGroup.isBlank() || targetGroup == channel.groupTitle) {
            updateState { it.copy(moveToCategoryTarget = null) }
            return
        }
        val hash = hashOf(channel.streamUrl)
        val loaded = readState().playlistState as? PlaylistUiState.Loaded
        val currentTargetHashes = loaded?.groups
            ?.firstOrNull { it.title == targetGroup }
            ?.channels
            ?.map { hashOf(it.streamUrl) }
            .orEmpty()
        val nextLayout = PlaylistLayoutHelper.moveChannelToCategory(
            layout = currentLayout,
            channelHash = hash,
            fromGroup = channel.groupTitle,
            toGroup = targetGroup,
            currentTargetHashes = currentTargetHashes,
        )
        currentLayout = nextLayout
        applyCurrentLayout {
            it.copy(
                channelMenuTarget = null,
                moveToCategoryTarget = null,
            )
        }
        persistLayout(nextLayout)
    }

    fun openCreateCategoryDialog() {
        updateState { it.copy(showCreateCategoryDialog = true) }
    }

    fun dismissCreateCategoryDialog() {
        updateState { it.copy(showCreateCategoryDialog = false) }
    }

    fun createCategory(rawName: String) {
        val nextLayout = PlaylistLayoutHelper.createCategory(
            layout = currentLayout,
            rawName = rawName,
            existingCategories = readState().visibleCategories,
        )
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(showCreateCategoryDialog = false) }
        persistLayout(nextLayout)
    }

    fun createCategoryAndMoveChannel(channel: Channel, rawName: String) {
        val trimmed = rawName.trim()
        if (trimmed.isEmpty() || trimmed == FAVORITES_GROUP_KEY) {
            updateState { it.copy(moveToCategoryTarget = null) }
            return
        }
        val hash = hashOf(channel.streamUrl)
        val created = PlaylistLayoutHelper.createCategory(
            layout = currentLayout,
            rawName = trimmed,
            existingCategories = readState().visibleCategories,
        )
        val loaded = readState().playlistState as? PlaylistUiState.Loaded
        val targetHashes = loaded?.groups
            ?.firstOrNull { it.title == trimmed }
            ?.channels
            ?.map { hashOf(it.streamUrl) }
            .orEmpty()
        val moved = PlaylistLayoutHelper.moveChannelToCategory(
            layout = created,
            channelHash = hash,
            fromGroup = channel.groupTitle,
            toGroup = trimmed,
            currentTargetHashes = targetHashes,
        )
        currentLayout = moved
        applyCurrentLayout {
            it.copy(
                channelMenuTarget = null,
                moveToCategoryTarget = null,
            )
        }
        persistLayout(moved)
    }

    fun deleteCustomCategory(groupTitle: String) {
        val nextLayout = PlaylistLayoutHelper.deleteCustomCategory(currentLayout, groupTitle)
        if (nextLayout == currentLayout) {
            updateState { it.copy(categoryMenuTarget = null) }
            return
        }
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(categoryMenuTarget = null) }
        persistLayout(nextLayout)
    }

    fun openRenameCategoryDialog(groupTitle: String) {
        updateState {
            it.copy(
                categoryMenuTarget = null,
                renameCategoryTarget = groupTitle,
            )
        }
    }

    fun dismissRenameCategoryDialog() {
        updateState { it.copy(renameCategoryTarget = null) }
    }

    fun renameCategory(groupTitle: String, rawNewName: String) {
        val nextLayout = PlaylistLayoutHelper.renameCategory(currentLayout, groupTitle, rawNewName)
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(renameCategoryTarget = null) }
        persistLayout(nextLayout)
    }

    fun openRenameChannelDialog(channel: Channel) {
        updateState {
            it.copy(
                channelMenuTarget = null,
                renameChannelTarget = channel,
            )
        }
    }

    fun dismissRenameChannelDialog() {
        updateState { it.copy(renameChannelTarget = null) }
    }

    fun renameChannel(channel: Channel, rawNewName: String) {
        val hash = hashOf(channel.streamUrl)
        val nextLayout = PlaylistLayoutHelper.renameChannel(currentLayout, hash, rawNewName)
        currentLayout = nextLayout
        applyCurrentLayout { it.copy(renameChannelTarget = null) }
        persistLayout(nextLayout)
    }

    fun setGroupSortMode(mode: GroupSortMode) {
        val nextLayout = PlaylistLayoutHelper.setGroupSortMode(currentLayout, mode)
        currentLayout = nextLayout
        applyCurrentLayout()
        persistLayout(nextLayout)
    }

    fun setChannelSortMode(mode: ChannelSortMode) {
        val nextLayout = PlaylistLayoutHelper.setChannelSortMode(currentLayout, mode)
        currentLayout = nextLayout
        applyCurrentLayout()
        persistLayout(nextLayout)
    }

    fun setRemoveNamePrefixes(enabled: Boolean) {
        val nextLayout = PlaylistLayoutHelper.setRemoveNamePrefixes(currentLayout, enabled)
        currentLayout = nextLayout
        applyCurrentLayout()
        persistLayout(nextLayout)
    }

    fun openLayoutSettingsDialog() {
        updateState { it.copy(showLayoutSettingsDialog = true) }
    }

    fun dismissLayoutSettingsDialog() {
        updateState { it.copy(showLayoutSettingsDialog = false) }
    }

    fun setChannelMergeMode(mode: ChannelMergeMode) {
        if (readState().channelMergeMode == mode) return
        scope.launch {
            saveMergeMode(mode)
        }
        updateState {
            it.copy(
                channelMergeMode = mode,
                manualQualityTarget = null,
            )
        }
        if (rawChannels.isNotEmpty()) {
            applyCurrentLayout()
        }
    }

    fun resetPlaylistLayout() {
        val key = currentPlaylistKey
        moveOriginalLayout = null
        currentLayout = PlaylistLayout()
        applyCurrentLayout {
            it.copy(
                showLayoutSettingsDialog = false,
                activeMoveTarget = null,
                channelMenuTarget = null,
                categoryMenuTarget = null,
                moveToCategoryTarget = null,
            )
        }
        if (key != null) {
            scope.launch(Dispatchers.IO) {
                layoutStore.clear(key)
            }
        }
    }

    private fun applyCurrentLayout(extraTransform: (MainUiState) -> MainUiState = { it }) {
        val applied = currentLayout.applyTo(rawChannels, hashOf)
        val mergeMode = readState().channelMergeMode
        val mergedGroups: List<ChannelGroup> = ChannelMerger.mergeGroups(applied.visibleGroups, mergeMode)
        val mergedChannels: List<Channel> = mergedGroups.flatMap { it.channels }
        updateState { state ->
            val loaded = state.playlistState as? PlaylistUiState.Loaded ?: return@updateState extraTransform(state)
            val nextSelectedGroup = when {
                state.selectedGroup == null -> null
                state.selectedGroup == FAVORITES_GROUP_KEY -> FAVORITES_GROUP_KEY
                state.selectedGroup in applied.visibleCategories -> state.selectedGroup
                else -> null
            }
            val updated = state.copy(
                selectedGroup = nextSelectedGroup,
                visibleCategories = applied.visibleCategories,
                hiddenCategories = applied.hiddenCategories,
                hiddenChannels = applied.hiddenChannels,
                hasCustomLayout = currentLayout.isCustomized,
                customCategories = currentLayout.customCategories.toSet(),
                categoryRenames = currentLayout.categoryRenames,
                channelSortMode = currentLayout.channelSortMode,
                groupSortMode = currentLayout.groupSortMode,
                removeNamePrefixes = currentLayout.removeNamePrefixes,
                playlistState = loaded.copy(
                    channels = mergedChannels,
                    groups = mergedGroups,
                ),
            )
            extraTransform(updated)
        }
    }

    private fun persistLayout(layout: PlaylistLayout) {
        val key = currentPlaylistKey ?: return
        scope.launch(Dispatchers.IO) {
            layoutStore.save(key, layout)
        }
    }
}
