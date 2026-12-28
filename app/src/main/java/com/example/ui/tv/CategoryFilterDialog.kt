package com.example.ui.tv

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.storage.CategoryFilterStore
import com.example.ui.playlist.dpadIconFocusRing

/** Chooses which Xtream live categories are loaded. */
@Composable
fun CategoryFilterDialog(
    onApply: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { CategoryFilterStore(context) }
    val categories = remember { store.categories() }
    var hidden by remember { mutableStateOf(store.hiddenIds()) }
    val anyEnabled = categories.any { it.first !in hidden }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.category_filter_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (categories.isEmpty()) {
                    Text(stringResource(R.string.category_filter_empty))
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = { hidden = emptySet() },
                            modifier = Modifier.dpadIconFocusRing(),
                        ) { Text(stringResource(R.string.category_filter_all)) }
                        TextButton(
                            onClick = { hidden = categories.map { it.first }.toSet() },
                            modifier = Modifier.dpadIconFocusRing(),
                        ) { Text(stringResource(R.string.category_filter_none)) }
                    }
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(categories, key = { it.first }) { (id, name) ->
                            TvAppearanceToggleRow(
                                title = name,
                                enabled = id !in hidden,
                                onClick = { hidden = if (id in hidden) hidden - id else hidden + id },
                                testTag = "category_filter_$id",
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = anyEnabled,
                onClick = {
                    store.saveHiddenIds(hidden)
                    onApply()
                },
                modifier = Modifier.dpadIconFocusRing(),
            ) { Text(stringResource(R.string.category_filter_apply)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.dpadIconFocusRing()) {
                Text(stringResource(R.string.dismiss))
            }
        },
    )
}
