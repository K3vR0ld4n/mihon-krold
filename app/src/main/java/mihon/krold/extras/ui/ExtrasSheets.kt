package mihon.krold.extras.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.icerock.moko.resources.StringResource
import eu.kanade.presentation.components.AdaptiveSheet
import mihon.icons.materialsymbols.MaterialSymbols
import mihon.icons.materialsymbols.rounded.Book
import mihon.icons.materialsymbols.rounded.Person
import mihon.icons.materialsymbols.rounded.Search
import mihon.icons.materialsymbols.roundedfilled.Visibility
import mihon.icons.materialsymbols.roundedfilled.VisibilityOff
import mihon.krold.extras.model.CoverLocaleFilter
import mihon.krold.extras.model.DanbooruOfficialSubtype
import mihon.krold.extras.model.ExtraContentType
import mihon.krold.extras.model.ExtraOrientationFilter
import mihon.krold.extras.model.ExtraRatingFilter
import mihon.krold.extras.model.ExtraSortOrder
import mihon.krold.extras.model.ExtraSourceTab
import mihon.krold.extras.model.ExtrasFilterState
import mihon.krold.extras.model.ExtrasSettings
import mihon.krold.extras.model.MangaDexSearchCandidate
import mihon.krold.extras.model.ManualSearchMode
import mihon.krold.extras.model.PinterestQueryFocus
import mihon.krold.extras.model.PixivSortOrder
import mihon.krold.extras.model.PixivWorkType
import mihon.krold.extras.model.ZerochanSizeFilter
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun ExtrasFilterSheet(
    tab: ExtraSourceTab,
    filters: ExtrasFilterState,
    isSfwModeLocked: Boolean = false,
    hasDanbooruCredentials: Boolean,
    hasPixivSession: Boolean,
    onApply: (ExtrasFilterState) -> Unit,
    onReset: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    var draft by remember(filters) { mutableStateOf(filters) }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(MR.strings.krold_extras_filters_button),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                TextButton(onClick = onReset) {
                    Text(stringResource(MR.strings.krold_extras_reset_auto))
                }
            }

            when (tab) {
                ExtraSourceTab.COVERS -> {
                    FilterSectionTitle(stringResource(MR.strings.krold_extras_cover_lang_title))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.coverLocale == CoverLocaleFilter.ORIGINAL_JA,
                            onClick = { draft = draft.copy(coverLocale = CoverLocaleFilter.ORIGINAL_JA) },
                            label = { Text(stringResource(MR.strings.krold_extras_cover_jp)) },
                        )
                        FilterChip(
                            selected = draft.coverLocale == CoverLocaleFilter.ALL,
                            onClick = { draft = draft.copy(coverLocale = CoverLocaleFilter.ALL) },
                            label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
                        )
                        FilterChip(
                            selected = draft.coverLocale == CoverLocaleFilter.EN,
                            onClick = { draft = draft.copy(coverLocale = CoverLocaleFilter.EN) },
                            label = { Text("English (EN)") },
                        )
                        FilterChip(
                            selected = draft.coverLocale == CoverLocaleFilter.ES,
                            onClick = { draft = draft.copy(coverLocale = CoverLocaleFilter.ES) },
                            label = { Text("Español (ES)") },
                        )
                    }
                }

                ExtraSourceTab.DANBOORU -> {
                    FilterSectionTitle(stringResource(MR.strings.krold_extras_section_art_type))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.contentType == ExtraContentType.OFFICIAL,
                            onClick = { draft = draft.copy(contentType = ExtraContentType.OFFICIAL) },
                            label = { Text(stringResource(MR.strings.krold_extras_filter_official)) },
                        )
                        FilterChip(
                            selected = draft.contentType == ExtraContentType.UNOFFICIAL,
                            onClick = { draft = draft.copy(contentType = ExtraContentType.UNOFFICIAL) },
                            label = { Text(stringResource(MR.strings.krold_extras_filter_unofficial)) },
                        )
                        FilterChip(
                            selected = draft.contentType == ExtraContentType.ALL,
                            onClick = { draft = draft.copy(contentType = ExtraContentType.ALL) },
                            label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
                        )
                    }

                    if (draft.contentType == ExtraContentType.OFFICIAL) {
                        FilterSectionTitle(stringResource(MR.strings.krold_extras_official_subtype))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = draft.danbooruOfficialSubtype == DanbooruOfficialSubtype.ANY,
                                onClick = {
                                    draft = draft.copy(danbooruOfficialSubtype = DanbooruOfficialSubtype.ANY)
                                },
                                label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
                            )
                            FilterChip(
                                selected = draft.danbooruOfficialSubtype == DanbooruOfficialSubtype.MANGA_COVER,
                                onClick = {
                                    draft = draft.copy(danbooruOfficialSubtype = DanbooruOfficialSubtype.MANGA_COVER)
                                },
                                label = { Text(stringResource(MR.strings.krold_extras_subtype_cover)) },
                            )
                            FilterChip(
                                selected = draft.danbooruOfficialSubtype == DanbooruOfficialSubtype.MAGAZINE_COVER,
                                onClick = {
                                    draft = draft.copy(danbooruOfficialSubtype = DanbooruOfficialSubtype.MAGAZINE_COVER)
                                },
                                label = { Text(stringResource(MR.strings.krold_extras_subtype_magazine)) },
                            )
                            FilterChip(
                                selected = draft.danbooruOfficialSubtype == DanbooruOfficialSubtype.SCAN,
                                onClick = {
                                    draft = draft.copy(danbooruOfficialSubtype = DanbooruOfficialSubtype.SCAN)
                                },
                                label = { Text("Scans") },
                            )
                        }
                    }

                    FilterSectionTitle(stringResource(MR.strings.krold_extras_section_rating))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isSfwModeLocked) {
                            RatingChip(draft.ratingFilter, ExtraRatingFilter.ALL, MR.strings.krold_extras_rating_all) {
                                draft = draft.copy(ratingFilter = it)
                            }
                        }
                        RatingChip(draft.ratingFilter, ExtraRatingFilter.SFW, MR.strings.krold_extras_rating_sfw) {
                            draft = draft.copy(ratingFilter = it)
                        }
                        RatingChip(
                            draft.ratingFilter,
                            ExtraRatingFilter.GENERAL_ONLY,
                            MR.strings.krold_extras_rating_general,
                        ) { draft = draft.copy(ratingFilter = it) }
                        if (!isSfwModeLocked) {
                            RatingChip(
                                draft.ratingFilter,
                                ExtraRatingFilter.SENSITIVE_ONLY,
                                MR.strings.krold_extras_rating_ecchi,
                            ) { draft = draft.copy(ratingFilter = it) }
                            RatingChip(
                                draft.ratingFilter,
                                ExtraRatingFilter.NSFW,
                                MR.strings.krold_extras_rating_nsfw,
                            ) { draft = draft.copy(ratingFilter = it) }
                            RatingChip(
                                draft.ratingFilter,
                                ExtraRatingFilter.EXPLICIT_ONLY,
                                MR.strings.krold_extras_rating_explicit,
                            ) { draft = draft.copy(ratingFilter = it) }
                        }
                    }
                    if (isSfwModeLocked) {
                        Text(
                            text = stringResource(MR.strings.krold_sfw_gallery_locked_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    FilterSectionTitle(stringResource(MR.strings.krold_extras_section_sort))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.sortOrder == ExtraSortOrder.RECENT,
                            onClick = { draft = draft.copy(sortOrder = ExtraSortOrder.RECENT) },
                            label = { Text(stringResource(MR.strings.krold_extras_sort_recent)) },
                        )
                        FilterChip(
                            selected = draft.sortOrder == ExtraSortOrder.SCORE,
                            onClick = { draft = draft.copy(sortOrder = ExtraSortOrder.SCORE) },
                            label = { Text(stringResource(MR.strings.krold_extras_sort_score)) },
                        )
                    }

                    SourceToggleRow(
                        title = stringResource(MR.strings.krold_extras_static_only),
                        subtitle = if (hasDanbooruCredentials) {
                            stringResource(MR.strings.krold_extras_danbooru_server_active)
                        } else {
                            stringResource(MR.strings.krold_extras_danbooru_client_note)
                        },
                        checked = draft.danbooruStaticOnly,
                        enabled = true,
                        onCheckedChange = { draft = draft.copy(danbooruStaticOnly = it) },
                    )
                }

                ExtraSourceTab.YANDERE -> {
                    FilterSectionTitle(stringResource(MR.strings.krold_extras_section_rating))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isSfwModeLocked) {
                            RatingChip(draft.ratingFilter, ExtraRatingFilter.ALL, MR.strings.krold_extras_rating_all) {
                                draft = draft.copy(ratingFilter = it)
                            }
                        }
                        RatingChip(draft.ratingFilter, ExtraRatingFilter.SFW, MR.strings.krold_extras_rating_sfw) {
                            draft = draft.copy(ratingFilter = it)
                        }
                        if (!isSfwModeLocked) {
                            RatingChip(
                                draft.ratingFilter,
                                ExtraRatingFilter.NSFW,
                                MR.strings.krold_extras_rating_nsfw,
                            ) { draft = draft.copy(ratingFilter = it) }
                            RatingChip(
                                draft.ratingFilter,
                                ExtraRatingFilter.EXPLICIT_ONLY,
                                MR.strings.krold_extras_rating_explicit,
                            ) { draft = draft.copy(ratingFilter = it) }
                        }
                    }
                    if (isSfwModeLocked) {
                        Text(
                            text = stringResource(MR.strings.krold_sfw_gallery_locked_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    FilterSectionTitle(stringResource(MR.strings.krold_extras_section_sort))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.sortOrder == ExtraSortOrder.RECENT,
                            onClick = { draft = draft.copy(sortOrder = ExtraSortOrder.RECENT) },
                            label = { Text(stringResource(MR.strings.krold_extras_sort_recent)) },
                        )
                        FilterChip(
                            selected = draft.sortOrder == ExtraSortOrder.SCORE,
                            onClick = { draft = draft.copy(sortOrder = ExtraSortOrder.SCORE) },
                            label = { Text(stringResource(MR.strings.krold_extras_sort_score)) },
                        )
                    }

                    OrientationFilterRow(draft.orientation) { draft = draft.copy(orientation = it) }

                    SourceToggleRow(
                        title = stringResource(MR.strings.krold_extras_hd_only),
                        checked = draft.yandereHdOnly,
                        enabled = true,
                        onCheckedChange = { draft = draft.copy(yandereHdOnly = it) },
                    )
                }

                ExtraSourceTab.PIXIV -> {
                    FilterSectionTitle(stringResource(MR.strings.krold_extras_section_rating))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isSfwModeLocked) {
                            RatingChip(draft.ratingFilter, ExtraRatingFilter.ALL, MR.strings.krold_extras_rating_all) {
                                draft = draft.copy(ratingFilter = it)
                            }
                        }
                        RatingChip(draft.ratingFilter, ExtraRatingFilter.SFW, MR.strings.krold_extras_rating_sfw) {
                            draft = draft.copy(ratingFilter = it)
                        }
                        if (!isSfwModeLocked) {
                            RatingChip(
                                draft.ratingFilter,
                                ExtraRatingFilter.NSFW,
                                MR.strings.krold_extras_rating_nsfw,
                            ) { draft = draft.copy(ratingFilter = it) }
                        }
                    }
                    if (isSfwModeLocked) {
                        Text(
                            text = stringResource(MR.strings.krold_sfw_gallery_locked_note),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (!hasPixivSession) {
                        Text(
                            text = stringResource(MR.strings.krold_extras_pixiv_auth_desc),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    FilterSectionTitle(stringResource(MR.strings.krold_extras_pixiv_type_title))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.pixivWorkType == PixivWorkType.ALL,
                            onClick = { draft = draft.copy(pixivWorkType = PixivWorkType.ALL) },
                            label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
                        )
                        FilterChip(
                            selected = draft.pixivWorkType == PixivWorkType.ILLUST_ONLY,
                            onClick = { draft = draft.copy(pixivWorkType = PixivWorkType.ILLUST_ONLY) },
                            label = { Text(stringResource(MR.strings.krold_extras_pixiv_illust)) },
                        )
                        FilterChip(
                            selected = draft.pixivWorkType == PixivWorkType.MANGA_ONLY,
                            onClick = { draft = draft.copy(pixivWorkType = PixivWorkType.MANGA_ONLY) },
                            label = { Text("Manga") },
                        )
                    }

                    FilterSectionTitle(stringResource(MR.strings.krold_extras_section_sort))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.pixivSortOrder == PixivSortOrder.NEWEST,
                            onClick = { draft = draft.copy(pixivSortOrder = PixivSortOrder.NEWEST) },
                            label = { Text(stringResource(MR.strings.krold_extras_sort_recent)) },
                        )
                        FilterChip(
                            selected = draft.pixivSortOrder == PixivSortOrder.OLDEST,
                            onClick = { draft = draft.copy(pixivSortOrder = PixivSortOrder.OLDEST) },
                            label = { Text(stringResource(MR.strings.krold_extras_sort_oldest)) },
                        )
                    }
                }

                ExtraSourceTab.ZEROCHAN -> {
                    FilterSectionTitle(stringResource(MR.strings.krold_extras_section_art_type))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.contentType == ExtraContentType.OFFICIAL,
                            onClick = { draft = draft.copy(contentType = ExtraContentType.OFFICIAL) },
                            label = { Text(stringResource(MR.strings.krold_extras_filter_official)) },
                        )
                        FilterChip(
                            selected = draft.contentType != ExtraContentType.OFFICIAL,
                            onClick = { draft = draft.copy(contentType = ExtraContentType.ALL) },
                            label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
                        )
                    }

                    FilterSectionTitle(stringResource(MR.strings.krold_extras_section_sort))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.sortOrder == ExtraSortOrder.RECENT,
                            onClick = { draft = draft.copy(sortOrder = ExtraSortOrder.RECENT) },
                            label = { Text(stringResource(MR.strings.krold_extras_sort_recent)) },
                        )
                        FilterChip(
                            selected = draft.sortOrder == ExtraSortOrder.SCORE,
                            onClick = { draft = draft.copy(sortOrder = ExtraSortOrder.SCORE) },
                            label = { Text(stringResource(MR.strings.krold_extras_sort_score)) },
                        )
                    }

                    OrientationFilterRow(draft.orientation) {
                        draft = draft.copy(orientation = it, zerochanSize = ZerochanSizeFilter.ALL)
                    }

                    FilterSectionTitle(stringResource(MR.strings.krold_extras_size_title))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.zerochanSize == ZerochanSizeFilter.ALL,
                            onClick = { draft = draft.copy(zerochanSize = ZerochanSizeFilter.ALL) },
                            label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
                        )
                        FilterChip(
                            selected = draft.zerochanSize == ZerochanSizeFilter.LARGE,
                            onClick = {
                                draft = draft.copy(
                                    zerochanSize = ZerochanSizeFilter.LARGE,
                                    orientation = ExtraOrientationFilter.ALL,
                                )
                            },
                            label = { Text("HD (Large)") },
                        )
                        FilterChip(
                            selected = draft.zerochanSize == ZerochanSizeFilter.HUGE,
                            onClick = {
                                draft = draft.copy(
                                    zerochanSize = ZerochanSizeFilter.HUGE,
                                    orientation = ExtraOrientationFilter.ALL,
                                )
                            },
                            label = { Text("Ultra HD (Huge)") },
                        )
                    }
                }

                ExtraSourceTab.PINTEREST -> {
                    FilterSectionTitle(stringResource(MR.strings.krold_extras_section_art_type))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = draft.pinterestFocus == PinterestQueryFocus.OFFICIAL_ART,
                            onClick = { draft = draft.copy(pinterestFocus = PinterestQueryFocus.OFFICIAL_ART) },
                            label = { Text(stringResource(MR.strings.krold_extras_filter_official)) },
                        )
                        FilterChip(
                            selected = draft.pinterestFocus == PinterestQueryFocus.COVERS,
                            onClick = { draft = draft.copy(pinterestFocus = PinterestQueryFocus.COVERS) },
                            label = { Text(stringResource(MR.strings.krold_extras_tab_covers)) },
                        )
                        FilterChip(
                            selected = draft.pinterestFocus == PinterestQueryFocus.ALL,
                            onClick = { draft = draft.copy(pinterestFocus = PinterestQueryFocus.ALL) },
                            label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
                        )
                    }

                    OrientationFilterRow(draft.orientation) { draft = draft.copy(orientation = it) }

                    SourceToggleRow(
                        title = stringResource(MR.strings.krold_extras_pinterest_hd_only),
                        checked = draft.pinterestHdOnly,
                        enabled = true,
                        onCheckedChange = { draft = draft.copy(pinterestHdOnly = it) },
                    )

                    Text(
                        text = stringResource(MR.strings.krold_extras_pinterest_sfw_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))
            Button(
                onClick = { onApply(draft) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(MR.strings.krold_extras_apply_filters))
            }
        }
    }
}

@Composable
private fun FilterSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun RatingChip(
    current: ExtraRatingFilter,
    target: ExtraRatingFilter,
    labelRes: StringResource,
    onSelect: (ExtraRatingFilter) -> Unit,
) {
    FilterChip(
        selected = current == target,
        onClick = { onSelect(target) },
        label = { Text(stringResource(labelRes)) },
    )
}

@Composable
private fun OrientationFilterRow(
    selected: ExtraOrientationFilter,
    onSelect: (ExtraOrientationFilter) -> Unit,
) {
    FilterSectionTitle(stringResource(MR.strings.krold_extras_orientation_title))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = selected == ExtraOrientationFilter.ALL,
            onClick = { onSelect(ExtraOrientationFilter.ALL) },
            label = { Text(stringResource(MR.strings.krold_extras_filter_all)) },
        )
        FilterChip(
            selected = selected == ExtraOrientationFilter.PORTRAIT,
            onClick = { onSelect(ExtraOrientationFilter.PORTRAIT) },
            label = { Text(stringResource(MR.strings.krold_extras_orient_portrait)) },
        )
        FilterChip(
            selected = selected == ExtraOrientationFilter.LANDSCAPE,
            onClick = { onSelect(ExtraOrientationFilter.LANDSCAPE) },
            label = { Text(stringResource(MR.strings.krold_extras_orient_landscape)) },
        )
        FilterChip(
            selected = selected == ExtraOrientationFilter.SQUARE,
            onClick = { onSelect(ExtraOrientationFilter.SQUARE) },
            label = { Text(stringResource(MR.strings.krold_extras_orient_square)) },
        )
    }
}

@Composable
fun ManualSearchSheet(
    tab: ExtraSourceTab,
    searchState: MangaExtrasViewModel.ManualSearchState,
    hasOverride: Boolean,
    onQueryChange: (query: String, mode: ManualSearchMode) -> Unit,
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

            if (searchState.alternativeTitles.isNotEmpty()) {
                Text(
                    text = stringResource(MR.strings.krold_extras_alt_titles_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    searchState.alternativeTitles.forEach { alt ->
                        AssistChip(
                            onClick = { onQueryChange(alt, searchState.mode) },
                            label = {
                                Text(
                                    text = alt,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(
                    selected = searchState.mode == ManualSearchMode.MANGA_NAME,
                    onClick = { onQueryChange(searchState.query, ManualSearchMode.MANGA_NAME) },
                    leadingIcon = {
                        Icon(
                            imageVector = MaterialSymbols.Rounded.Search,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                    },
                    label = { Text(stringResource(MR.strings.krold_extras_mode_name)) },
                )
                if (tab == ExtraSourceTab.DANBOORU || tab == ExtraSourceTab.YANDERE) {
                    FilterChip(
                        selected = searchState.mode == ManualSearchMode.SERIES_TAG,
                        onClick = { onQueryChange(searchState.query, ManualSearchMode.SERIES_TAG) },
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
                        selected = searchState.mode == ManualSearchMode.ARTIST_TAG,
                        onClick = { onQueryChange(searchState.query, ManualSearchMode.ARTIST_TAG) },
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
                onValueChange = { onQueryChange(it, searchState.mode) },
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
                val headerRes = when {
                    searchState.mangaDexCandidates.isNotEmpty() -> MR.strings.krold_extras_results_mangadex_header
                    tab == ExtraSourceTab.DANBOORU -> MR.strings.krold_extras_results_danbooru_header
                    else -> MR.strings.krold_extras_results_yandere_header
                }
                Text(
                    text = stringResource(headerRes),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp),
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = suggestion.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!suggestion.aliasHint.isNullOrBlank()) {
                                    Text(
                                        text = "← ${suggestion.aliasHint}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            if (suggestion.count > 0) {
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${suggestion.count} " +
                                        stringResource(MR.strings.krold_extras_unit_posts),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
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
            } else if (!searchState.isSearching && searchState.query.trim().length >= 2) {
                Text(
                    text = stringResource(MR.strings.krold_extras_manual_no_suggestions),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun ExtrasSettingsSheet(
    settings: ExtrasSettings,
    authTestState: MangaExtrasViewModel.AuthTestUiState,
    onTestDanbooru: (username: String, apiKey: String) -> Unit,
    onTestPixiv: (cookie: String) -> Unit,
    onSave: (ExtrasSettings) -> Unit,
    onClearCache: () -> Unit,
    onDismissRequest: () -> Unit,
) {
    var enableCovers by remember(settings) { mutableStateOf(settings.enableCovers) }
    var enableDanbooru by remember(settings) { mutableStateOf(settings.enableDanbooru) }
    var enableYandere by remember(settings) { mutableStateOf(settings.enableYandere) }
    var enablePixiv by remember(settings) { mutableStateOf(settings.enablePixiv) }
    var enableZerochan by remember(settings) { mutableStateOf(settings.enableZerochan) }
    var enablePinterest by remember(settings) { mutableStateOf(settings.enablePinterest) }
    var showRatingBadges by remember(settings) { mutableStateOf(settings.showRatingBadges) }
    var defaultRating by remember(settings) { mutableStateOf(settings.defaultRatingFilter) }
    var danbooruUser by remember(settings) { mutableStateOf(settings.danbooruUsername) }
    var danbooruKey by remember(settings) { mutableStateOf(settings.danbooruApiKey) }
    var hideDanbooruKey by remember { mutableStateOf(true) }
    var pixivCookie by remember(settings) { mutableStateOf(settings.pixivSessionCookie) }
    var hidePixivCookie by remember { mutableStateOf(true) }

    val enabledCount = listOf(
        enableCovers,
        enableDanbooru,
        enableYandere,
        enablePixiv,
        enableZerochan,
        enablePinterest,
    ).count { it }

    AdaptiveSheet(onDismissRequest = onDismissRequest) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(MR.strings.krold_extras_settings),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(MR.strings.krold_extras_settings_global_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            HorizontalDivider()

            SourceToggleRow(
                title = stringResource(MR.strings.krold_extras_show_rating_badges),
                subtitle = stringResource(MR.strings.krold_extras_show_rating_badges_sub),
                checked = showRatingBadges,
                enabled = true,
                onCheckedChange = { showRatingBadges = it },
            )

            FilterSectionTitle(stringResource(MR.strings.krold_extras_default_rating_title))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RatingChip(defaultRating, ExtraRatingFilter.SFW, MR.strings.krold_extras_rating_sfw) {
                    defaultRating = it
                }
                RatingChip(defaultRating, ExtraRatingFilter.ALL, MR.strings.krold_extras_rating_all) {
                    defaultRating = it
                }
            }

            HorizontalDivider()

            Text(
                text = stringResource(MR.strings.krold_extras_visible_tabs_title),
                style = MaterialTheme.typography.labelLarge,
            )
            SourceToggleRow(
                title = stringResource(MR.strings.krold_extras_tab_covers) + " (MangaDex)",
                checked = enableCovers,
                enabled = !enableCovers || enabledCount > 1,
                onCheckedChange = { enableCovers = it },
            )
            SourceToggleRow(
                title = "Danbooru",
                checked = enableDanbooru,
                enabled = !enableDanbooru || enabledCount > 1,
                onCheckedChange = { enableDanbooru = it },
            )
            SourceToggleRow(
                title = "Yande.re",
                checked = enableYandere,
                enabled = !enableYandere || enabledCount > 1,
                onCheckedChange = { enableYandere = it },
            )
            SourceToggleRow(
                title = "Pixiv",
                checked = enablePixiv,
                enabled = !enablePixiv || enabledCount > 1,
                onCheckedChange = { enablePixiv = it },
            )
            SourceToggleRow(
                title = "Zerochan",
                subtitle = stringResource(MR.strings.krold_extras_enable_zerochan_sub),
                checked = enableZerochan,
                enabled = !enableZerochan || enabledCount > 1,
                onCheckedChange = { enableZerochan = it },
            )
            SourceToggleRow(
                title = "Pinterest",
                subtitle = stringResource(MR.strings.krold_extras_enable_pinterest_sub),
                checked = enablePinterest,
                enabled = !enablePinterest || enabledCount > 1,
                onCheckedChange = { enablePinterest = it },
            )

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
                visualTransformation = if (hideDanbooruKey) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { hideDanbooruKey = !hideDanbooruKey }) {
                        Icon(
                            imageVector = if (hideDanbooruKey) {
                                MaterialSymbols.RoundedFilled.Visibility
                            } else {
                                MaterialSymbols.RoundedFilled.VisibilityOff
                            },
                            contentDescription = null,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { onTestDanbooru(danbooruUser, danbooruKey) },
                    enabled = danbooruUser.isNotBlank() &&
                        danbooruKey.isNotBlank() &&
                        !authTestState.isTestingDanbooru,
                ) {
                    if (authTestState.isTestingDanbooru) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(stringResource(MR.strings.krold_extras_test_connection))
                }
            }
            if (!authTestState.danbooruMessage.isNullOrBlank()) {
                Text(
                    text = authTestState.danbooruMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (authTestState.danbooruValid == true) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }

            HorizontalDivider()

            Text(
                text = stringResource(MR.strings.krold_extras_pixiv_auth_title),
                style = MaterialTheme.typography.labelLarge,
            )
            Text(
                text = stringResource(MR.strings.krold_extras_pixiv_auth_desc),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = pixivCookie,
                onValueChange = { pixivCookie = it },
                label = { Text("Pixiv PHPSESSID") },
                singleLine = true,
                visualTransformation = if (hidePixivCookie) {
                    PasswordVisualTransformation()
                } else {
                    VisualTransformation.None
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                trailingIcon = {
                    IconButton(onClick = { hidePixivCookie = !hidePixivCookie }) {
                        Icon(
                            imageVector = if (hidePixivCookie) {
                                MaterialSymbols.RoundedFilled.Visibility
                            } else {
                                MaterialSymbols.RoundedFilled.VisibilityOff
                            },
                            contentDescription = null,
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = { onTestPixiv(pixivCookie) },
                    enabled = pixivCookie.isNotBlank() && !authTestState.isTestingPixiv,
                ) {
                    if (authTestState.isTestingPixiv) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(6.dp))
                    }
                    Text(stringResource(MR.strings.krold_extras_test_connection))
                }
            }
            if (!authTestState.pixivMessage.isNullOrBlank()) {
                Text(
                    text = authTestState.pixivMessage,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (authTestState.pixivValid == true) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                )
            }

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
                                enableCovers = enableCovers,
                                enableDanbooru = enableDanbooru,
                                enableYandere = enableYandere,
                                enablePixiv = enablePixiv,
                                enableZerochan = enableZerochan,
                                enablePinterest = enablePinterest,
                                showRatingBadges = showRatingBadges,
                                defaultRatingFilter = defaultRating,
                                danbooruUsername = danbooruUser.trim(),
                                danbooruApiKey = danbooruKey.trim(),
                                pixivSessionCookie = pixivCookie.trim(),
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

@Composable
private fun SourceToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyMedium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
        )
    }
}
