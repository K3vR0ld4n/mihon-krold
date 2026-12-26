package mihon.krold.extras.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AdaptiveSheet
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Book
import mihon.icons.materialsymbols.rounded.Person
import mihon.icons.materialsymbols.rounded.Search
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.ExtrasSettings
import mihon.krold.extras.model.MangaDexSearchCandidate
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun ManualSearchSheet(
    tab: ExtraSourceTab,
    searchState: MangaExtrasViewModel.ManualSearchState,
    hasOverride: Boolean,
    onQueryChange: (query: String, artistMode: Boolean) -> Unit,
    onSelectTag: (String) -> Unit,
    onSelectMangaDex: (MangaDexSearchCandidate) -> Unit,
    onApplyGlobalQuery: (String) -> Unit,
    onResetOverrides: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(MR.strings.krold_extras_manual_search),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                if (hasOverride) {
                    TextButton(onClick = onResetOverrides) {
                        Text(stringResource(MR.strings.krold_extras_reset_auto))
                    }
                }
            }

            if (tab == ExtraSourceTab.DANBOORU || tab == ExtraSourceTab.YANDERE) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !searchState.artistMode,
                        onClick = { onQueryChange(searchState.query, false) },
                        leadingIcon = {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Book,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(stringResource(MR.strings.krold_extras_mode_series)) },
                    )
                    FilterChip(
                        selected = searchState.artistMode,
                        onClick = { onQueryChange(searchState.query, true) },
                        leadingIcon = {
                            Icon(
                                imageVector = MaterialSymbols.Rounded.Person,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        label = { Text(stringResource(MR.strings.krold_extras_mode_artist)) },
                    )
                }
            }

            OutlinedTextField(
                value = searchState.query,
                onValueChange = { onQueryChange(it, searchState.artistMode) },
                label = { Text(stringResource(MR.strings.krold_extras_search_hint)) },
                singleLine = true,
                leadingIcon = {
                    Icon(
                        imageVector = MaterialSymbols.Rounded.Search,
                        contentDescription = null,
                    )
                },
                trailingIcon = {
                    if (searchState.isSearching) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (tab != ExtraSourceTab.COVERS) {
                    Button(
                        onClick = { onSelectTag(searchState.query) },
                        enabled = searchState.query.isNotBlank(),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(stringResource(MR.strings.krold_extras_apply_tab_tag))
                    }
                }
                OutlinedButton(
                    onClick = { onApplyGlobalQuery(searchState.query) },
                    enabled = searchState.query.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(MR.strings.krold_extras_apply_all_tabs))
                }
            }

            if (searchState.tagSuggestions.isNotEmpty() || searchState.mangaDexCandidates.isNotEmpty()) {
                HorizontalDivider()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp),
                ) {
                    items(searchState.tagSuggestions, key = { it.name }) { suggestion ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectTag(suggestion.name) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = suggestion.name,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${suggestion.count}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    items(searchState.mangaDexCandidates, key = { it.id }) { candidate ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectMangaDex(candidate) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                        ) {
                            Text(
                                text = candidate.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = listOfNotNull(
                                candidate.altTitle.takeIf { it.isNotBlank() },
                                candidate.year?.toString(),
                            ).joinToString(" · ")
                            if (sub.isNotBlank()) {
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ExtrasSettingsSheet(
    settings: ExtrasSettings,
    onSave: (ExtrasSettings) -> Unit,
    onClearCache: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    var enableZerochan by remember(settings) { mutableStateOf(settings.enableZerochan) }
    var danbooruUser by remember(settings) { mutableStateOf(settings.danbooruUsername) }
    var danbooruKey by remember(settings) { mutableStateOf(settings.danbooruApiKey) }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(MR.strings.krold_extras_settings),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(MR.strings.krold_extras_enable_zerochan),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = stringResource(MR.strings.krold_extras_enable_zerochan_sub),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Switch(
                    checked = enableZerochan,
                    onCheckedChange = { enableZerochan = it },
                )
            }

            HorizontalDivider()

            Text(
                text = stringResource(MR.strings.krold_extras_danbooru_auth_title),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = stringResource(MR.strings.krold_extras_danbooru_auth_desc),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = danbooruUser,
                onValueChange = { danbooruUser = it },
                label = { Text("Danbooru Username") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = danbooruKey,
                onValueChange = { danbooruKey = it },
                label = { Text("Danbooru API Key") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = onClearCache,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(MR.strings.krold_extras_clear_cache))
                }
                Button(
                    onClick = {
                        onSave(
                            settings.copy(
                                enableZerochan = enableZerochan,
                                danbooruUsername = danbooruUser.trim(),
                                danbooruApiKey = danbooruKey.trim(),
                            ),
                        )
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(stringResource(MR.strings.action_save))
                }
            }
        }
    }
}
