package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.net.toUri
import com.example.R
import com.example.util.Changelog
import com.example.util.ChangelogResult
import com.example.util.ReleaseNote
import com.example.util.UpdateChecker
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val ALL_RELEASES_URL = "https://github.com/ahmad-maqsood/unitask/releases"

/**
 * Settings > About & help > Changelog: what changed in every published version. It opens full screen,
 * like the Markdown guide in Notes (back arrow and title on top). The saved list shows at once, then
 * the newest one is downloaded. Without internet the saved list stays on screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangelogDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val noAppMessage = stringResource(R.string.toast_no_app_can_open_this)
    val installedVersion = remember { UpdateChecker.currentVersion(context) }
    var releases by remember { mutableStateOf<List<ReleaseNote>>(emptyList()) }
    var fetchedAt by remember { mutableLongStateOf(0L) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshCount by remember { mutableIntStateOf(0) }
    var expandedTag by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(refreshCount) {
        loading = true
        error = null
        if (releases.isEmpty()) {
            Changelog.loadSaved(context)?.let {
                releases = it.releases
                fetchedAt = it.fetchedAt
            }
        }
        when (val result = Changelog.refresh(context)) {
            is ChangelogResult.Loaded -> {
                releases = result.releases
                fetchedAt = result.fetchedAt
            }
            is ChangelogResult.Failed -> error = result.message
        }
        loading = false
        // The newest release opens by default; an open one the person chose stays open.
        if (expandedTag == null) expandedTag = releases.firstOrNull()?.tag
    }

    // Back (system or arrow) closes it through onDismissRequest, like the guide's BackHandler.
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .testTag("changelog_screen"),
            color = MaterialTheme.colorScheme.surface
        ) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.surface,
                topBar = {
                    TopAppBar(
                        title = {
                            Text(
                                text = stringResource(R.string.settings_changelog),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("changelog_back_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = stringResource(R.string.common_back)
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = { openUrl(context, ALL_RELEASES_URL, noAppMessage) },
                                modifier = Modifier.testTag("changelog_all_releases_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = stringResource(R.string.changelog_all_releases)
                                )
                            }
                            IconButton(
                                enabled = !loading,
                                onClick = { refreshCount++ },
                                modifier = Modifier.testTag("changelog_refresh_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = stringResource(R.string.changelog_refresh)
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface
                        )
                    )
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (loading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                    val status = when {
                        error != null && releases.isNotEmpty() -> stringResource(R.string.changelog_showing_saved, error.orEmpty())
                        error != null -> error.orEmpty()
                        loading && releases.isEmpty() -> stringResource(R.string.changelog_loading)
                        releases.isEmpty() -> stringResource(R.string.changelog_empty)
                        fetchedAt > 0L -> stringResource(R.string.changelog_last_updated, formatDateTime(fetchedAt))
                        else -> null
                    }
                    if (status != null) {
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp)
                        )
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("changelog_list"),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(releases, key = { it.tag }) { release ->
                            val expanded = expandedTag == release.tag
                            ReleaseCard(
                                release = release,
                                installed = Changelog.isInstalled(release.tag, installedVersion),
                                isNew = !release.prerelease && UpdateChecker.isNewer(release.tag, installedVersion),
                                expanded = expanded,
                                onClick = { expandedTag = if (expanded) "" else release.tag }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReleaseCard(release: ReleaseNote, installed: Boolean, isNew: Boolean, expanded: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .clickable(onClick = onClick)
            .animateContentSize()
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(release.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            val details = listOfNotNull(
                formatReleaseDate(release.publishedAt),
                if (release.prerelease) stringResource(R.string.changelog_prerelease) else null,
                if (isNew) stringResource(R.string.changelog_new) else null,
                if (installed) stringResource(R.string.changelog_installed) else null
            ).joinToString(" · ")
            if (details.isNotEmpty()) {
                Text(
                    details,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (installed || isNew) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (expanded) {
                val notes = remember(release.body) { changelogMarkdown(release.body) }
                if (notes.isEmpty()) {
                    Text(
                        text = stringResource(R.string.changelog_no_notes),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                } else {
                    // Same renderer as notes: headings, bullets and links (only https, http and mailto open).
                    MarkdownSnippet(
                        markdown = notes,
                        onToggleChecklist = {},
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
        }
        Icon(
            imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
            contentDescription = stringResource(if (expanded) R.string.feature_guide_collapse else R.string.feature_guide_expand),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private fun openUrl(context: Context, url: String, noAppMessage: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
    } catch (_: Exception) {
        Toast.makeText(context, noAppMessage, Toast.LENGTH_SHORT).show()
    }
}

/** "20 Nov 2026" in the phone's language, or null when the release has no readable date. */
private fun formatReleaseDate(iso: String): String? {
    if (iso.isBlank()) return null
    return try {
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(Instant.parse(iso).atZone(ZoneId.systemDefault()))
    } catch (_: Exception) {
        iso.substringBefore('T').ifBlank { null }
    }
}

private fun formatDateTime(millis: Long): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

/**
 * A release description ready for the Markdown renderer: GitHub's hidden comments and images are
 * removed (the renderer has no pictures here), and an empty result means there is nothing to show.
 */
internal fun changelogMarkdown(body: String): String =
    body.replace("\r\n", "\n")
        .replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("!\\[[^\\]]*]\\([^)]*\\)"), "")
        .replace(Regex("\\n{3,}"), "\n\n")
        .trim()
