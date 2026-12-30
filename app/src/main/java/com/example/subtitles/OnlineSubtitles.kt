package com.example.subtitles

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.example.ui.playlist.dpadFocusRing
import kotlinx.coroutines.delay
import com.example.R
import com.example.ui.common.OkToTypeContainer
import com.example.ui.playlist.dpadIconFocusRing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Non-null while a live player is shown; calling it opens the online subtitle panel. */
val LocalOnlineSubtitles = compositionLocalOf<(() -> Unit)?> { null }

/** [anchorRealMs] on the device clock corresponds to [anchorSubMs] in the subtitle file. */
private data class Sync(val anchorRealMs: Long, val anchorSubMs: Long, val speed: Double = 1.0) {
    fun position(): Long =
        anchorSubMs + ((SystemClock.elapsedRealtime() - anchorRealMs) * speed).toLong()
}

/**
 * Draws downloaded subtitles over a live player of either engine. A live stream has no film
 * position, so the user marks one spoken line and the device clock runs on from there.
 */
@Composable
fun OnlineSubtitleHost(
    channelId: String,
    suggestedTitle: String,
    content: @Composable () -> Unit,
) {
    var open by remember(channelId) { mutableStateOf(false) }
    var cues by remember(channelId) { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    var sync by remember(channelId) { mutableStateOf<Sync?>(null) }
    var line by remember(channelId) { mutableStateOf("") }

    LaunchedEffect(cues, sync) {
        val current = sync
        if (current == null) {
            line = ""
            return@LaunchedEffect
        }
        while (true) {
            val at = current.position()
            line = cues.lastOrNull { it.startMs <= at && at < it.endMs }?.text.orEmpty()
            delay(200L)
        }
    }

    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalOnlineSubtitles provides { open = true }, content = content)
        if (line.isNotEmpty()) {
            Text(
                text = line,
                color = Color.White,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Content),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 48.dp, end = 48.dp, bottom = 40.dp)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }

    if (open) {
        SubtitlePanel(
            suggestedTitle = suggestedTitle,
            cues = cues,
            sync = sync,
            onCues = { cues = it; sync = null },
            onSync = { sync = it },
            onClose = { open = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtitlePanel(
    suggestedTitle: String,
    cues: List<SubtitleCue>,
    sync: Sync?,
    onCues: (List<SubtitleCue>) -> Unit,
    onSync: (Sync) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val account = remember { SubtitleAccount(context) }
    val client = remember { OpenSubtitlesClient(account) }
    val scope = rememberCoroutineScope()
    val initialFocus = remember { FocusRequester() }
    var editAccount by remember { mutableStateOf(account.apiKey.isBlank()) }
    var key by remember { mutableStateOf(account.apiKey) }
    var user by remember { mutableStateOf(account.username) }
    var password by remember { mutableStateOf(account.password) }
    var query by remember { mutableStateOf(suggestedTitle) }
    var language by remember { mutableStateOf("fa") }
    var results by remember { mutableStateOf<List<SubtitleResult>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(editAccount, cues.isNotEmpty(), sync != null) {
        delay(60L)
        runCatching { initialFocus.requestFocus() }
    }

    fun <T> run(block: () -> T, done: (T) -> Unit) {
        busy = true
        error = null
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { block() } }
                .onSuccess(done)
                .onFailure { error = it.message ?: it.javaClass.simpleName }
            busy = false
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.online_sub_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (busy) Text(stringResource(R.string.online_sub_busy))
                error?.let { Text(stringResource(R.string.online_sub_error, it)) }
                when {
                    editAccount -> {
                        Field(key, { key = it }, R.string.online_sub_api_key, Modifier.focusRequester(initialFocus))
                        Field(user, { user = it }, R.string.online_sub_username)
                        Field(password, { password = it }, R.string.online_sub_password)
                        Action(R.string.online_sub_save, enabled = key.isNotBlank()) {
                            account.apiKey = key
                            account.username = user
                            account.password = password
                            editAccount = false
                        }
                    }

                    cues.isNotEmpty() && sync == null -> SyncList(cues, initialFocus, onSync)

                    cues.isNotEmpty() && sync != null -> {
                        Text(stringResource(R.string.online_sub_adjust))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf(-5_000L, -500L, 500L, 5_000L).forEachIndexed { idx, step ->
                                TextButton(
                                    onClick = { onSync(sync.copy(anchorSubMs = sync.anchorSubMs + step)) },
                                    modifier = Modifier
                                        .then(if (idx == 0) Modifier.focusRequester(initialFocus) else Modifier)
                                        .dpadIconFocusRing(),
                                ) { Text((if (step > 0) "+" else "−") + (kotlin.math.abs(step) / 1000.0) + "s") }
                            }
                        }
                        Text(stringResource(R.string.online_sub_speed))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            // 25/23.976 covers films broadcast at PAL speed.
                            listOf(0.959, 1.0, 1.0427).forEach { speed ->
                                TextButton(
                                    onClick = {
                                        onSync(Sync(SystemClock.elapsedRealtime(), sync.position(), speed))
                                    },
                                    modifier = Modifier.dpadIconFocusRing(),
                                ) { Text((if (sync.speed == speed) "● " else "") + speed) }
                            }
                        }
                        Action(R.string.online_sub_remove) { onCues(emptyList()) }
                    }

                    else -> {
                        Field(query, { query = it }, R.string.online_sub_query, Modifier.focusRequester(initialFocus))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            listOf("fa", "en").forEach { code ->
                                TextButton(
                                    onClick = { language = code },
                                    modifier = Modifier.dpadIconFocusRing(),
                                ) { Text((if (language == code) "● " else "") + code.uppercase()) }
                            }
                            Action(R.string.online_sub_search, enabled = !busy && query.isNotBlank()) {
                                run({ client.search(query, language) }) { results = it }
                            }
                            Action(R.string.online_sub_account) { editAccount = true }
                        }
                        if (results?.isEmpty() == true) Text(stringResource(R.string.online_sub_none))
                        LazyColumn(Modifier.heightIn(max = 220.dp)) {
                            items(results.orEmpty()) { result ->
                                TextButton(
                                    enabled = !busy,
                                    onClick = {
                                        run({ client.download(result.fileId) }) {
                                            if (it.isEmpty()) error = "SRT" else onCues(it)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().dpadIconFocusRing(),
                                ) {
                                    Text("${result.title} • ${result.release} (${result.downloads})", maxLines = 2)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { Action(R.string.dismiss, onClick = onClose) },
    )
}

/** Step 1: pick a line that is about to be spoken. Step 2: confirm the moment it is heard. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SyncList(cues: List<SubtitleCue>, initialFocus: FocusRequester, onSync: (Sync) -> Unit) {
    var picked by remember(cues) { mutableStateOf<SubtitleCue?>(null) }
    val state = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val chosen = picked

    if (chosen != null) {
        Text(stringResource(R.string.online_sub_wait))
        Text(chosen.text, style = MaterialTheme.typography.titleMedium)
        Action(R.string.online_sub_heard) {
            onSync(Sync(SystemClock.elapsedRealtime(), chosen.startMs))
        }
        Action(R.string.online_sub_other) { picked = null }
        return
    }

    Text(stringResource(R.string.online_sub_pick))
    fun jump(minutes: Int) {
        val from = cues.getOrNull(state.firstVisibleItemIndex)?.startMs ?: 0L
        val target = from + minutes * 60_000L
        val index = cues.indexOfFirst { it.startMs >= target }.let { if (it < 0) cues.lastIndex else it }
        scope.launch { state.scrollToItem(index) }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        listOf(-10, -1, 1, 10).forEachIndexed { idx, minutes ->
            TextButton(
                onClick = { jump(minutes) },
                modifier = Modifier
                    .then(if (idx == 0) Modifier.focusRequester(initialFocus) else Modifier)
                    .dpadIconFocusRing(),
            ) {
                Text((if (minutes > 0) "+" else "−") + kotlin.math.abs(minutes) + " min")
            }
        }
    }
    LazyColumn(state = state, modifier = Modifier.heightIn(max = 220.dp)) {
        itemsIndexed(cues) { _, cue ->
            val seconds = cue.startMs / 1000
            TextButton(
                onClick = { picked = cue },
                modifier = Modifier.fillMaxWidth().dpadIconFocusRing(),
            ) {
                Text("${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}  ${cue.text}", maxLines = 2)
            }
        }
    }
}

@Composable
private fun Action(label: Int, enabled: Boolean = true, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled, modifier = Modifier.dpadIconFocusRing()) {
        Text(stringResource(label))
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: Int,
    modifier: Modifier = Modifier,
) {
    OkToTypeContainer(isEmpty = value.isEmpty()) { okToTypeModifier, interactionSource ->
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(stringResource(label)) },
            singleLine = true,
            interactionSource = interactionSource,
            modifier = modifier
                .fillMaxWidth()
                .dpadFocusRing(shape = RoundedCornerShape(10.dp), borderWidth = 2.dp, scaleOnFocus = 1.0f)
                .then(okToTypeModifier),
        )
    }
}
