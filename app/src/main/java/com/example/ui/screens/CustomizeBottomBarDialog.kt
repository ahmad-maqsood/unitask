package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.R
import com.example.util.BarItem
import com.example.util.BottomBarLayout

/**
 * Settings for the bottom bar, opened from the More menu. It opens full screen, so every name fits on one
 * line. The person can put the tabs in any order, move the ones they do not use into the More menu, and
 * bring Timer, Settings and the other More items into the bar.
 *
 * Every change is passed to [onChange] at once (the caller saves it), so there is no Save button: Done,
 * the back arrow and the system Back all just close the screen. Arrow buttons move an item one place at a
 * time: slower than dragging, but it works with TalkBack and a keyboard, and cannot drop an item in the
 * wrong place.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomizeBottomBarDialog(
    layout: List<BarItem>,
    onChange: (List<BarItem>) -> Unit,
    onDismiss: () -> Unit
) {
    val notInBar = BottomBarLayout.available(layout)
    val canAdd = BottomBarLayout.canAdd(layout)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("customize_bar_dialog"),
            color = MaterialTheme.colorScheme.surface
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = stringResource(R.string.bottom_bar_title),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("bar_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.common_back)
                                )
                            }
                        },
                        actions = {
                            TextButton(
                                onClick = { onChange(BottomBarLayout.DEFAULT) },
                                enabled = layout != BottomBarLayout.DEFAULT,
                                modifier = Modifier.testTag("bar_reset")
                            ) { Text(stringResource(R.string.common_reset)) }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                },
                bottomBar = {
                    Button(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                            .testTag("bar_done")
                    ) { Text(stringResource(R.string.common_done)) }
                }
            ) { innerPadding ->
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Column {
                            Text(
                                text = stringResource(R.string.bottom_bar_intro, BottomBarLayout.MAX_ITEMS),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                            SectionTitle(stringResource(R.string.bottom_bar_in_bar, layout.size, BottomBarLayout.MAX_ITEMS))
                        }
                    }
                    layout.forEachIndexed { index, entry ->
                        item(key = "in_${entry.key}") {
                            val label = stringResource(entry.labelRes)
                            BarRow(item = entry, label = label, note = null) {
                                IconButton(
                                    onClick = { onChange(BottomBarLayout.move(layout, entry, -1)) },
                                    enabled = index > 0,
                                    modifier = Modifier.testTag("bar_up_${entry.key}")
                                ) {
                                    Icon(Icons.Default.KeyboardArrowUp, stringResource(R.string.bottom_bar_move_up, label))
                                }
                                IconButton(
                                    onClick = { onChange(BottomBarLayout.move(layout, entry, +1)) },
                                    enabled = index < layout.lastIndex,
                                    modifier = Modifier.testTag("bar_down_${entry.key}")
                                ) {
                                    Icon(Icons.Default.KeyboardArrowDown, stringResource(R.string.bottom_bar_move_down, label))
                                }
                                IconButton(
                                    onClick = { onChange(BottomBarLayout.remove(layout, entry)) },
                                    enabled = BottomBarLayout.canRemove(layout, entry),
                                    modifier = Modifier.testTag("bar_remove_${entry.key}")
                                ) {
                                    Icon(Icons.Default.Close, stringResource(R.string.bottom_bar_remove, label))
                                }
                            }
                        }
                    }
                    if (layout.count { it.isMainTab } == 1) {
                        item {
                            Text(
                                text = stringResource(R.string.bottom_bar_keep_one),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (notInBar.isNotEmpty()) {
                        item {
                            Column {
                                SectionTitle(stringResource(R.string.bottom_bar_not_in_bar), Modifier.padding(top = 12.dp))
                                if (!canAdd) {
                                    Text(
                                        text = stringResource(R.string.bottom_bar_full),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    notInBar.forEach { entry ->
                        item(key = "out_${entry.key}") {
                            val label = stringResource(entry.labelRes)
                            BarRow(
                                item = entry,
                                label = label,
                                note = stringResource(R.string.bottom_bar_in_more)
                            ) {
                                FilledTonalIconButton(
                                    onClick = { onChange(BottomBarLayout.add(layout, entry)) },
                                    enabled = canAdd,
                                    modifier = Modifier.testTag("bar_add_${entry.key}")
                                ) {
                                    Icon(Icons.Default.Add, stringResource(R.string.bottom_bar_add, label))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(vertical = 4.dp)
    )
}

@Composable
private fun BarRow(
    item: BarItem,
    label: String,
    note: String?,
    actions: @Composable () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        actions()
    }
}
