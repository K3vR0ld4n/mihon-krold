package mihon.krold.sfw

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@SingleIn(AppScope::class)
class SfwModePreferences(
    preferenceStore: PreferenceStore,
) {

    val sfwModeEnabled: Preference<Boolean> = preferenceStore.getBoolean(
        "krold_sfw_mode_enabled",
        false,
    )

    val sfwHiddenCategoryIds: Preference<Set<String>> = preferenceStore.getStringSet(
        "krold_sfw_hidden_categories",
        emptySet(),
    )

    val sfwHiddenMangaIds: Preference<Set<String>> = preferenceStore.getStringSet(
        "krold_sfw_hidden_mangas",
        emptySet(),
    )

    val sfwHiddenSourceIds: Preference<Set<String>> = preferenceStore.getStringSet(
        "krold_sfw_hidden_sources",
        emptySet(),
    )

    val sfwCustomHiddenTags: Preference<String> = preferenceStore.getString(
        "krold_sfw_custom_hidden_tags",
        "",
    )

    val sfwHideNsfwSources: Preference<Boolean> = preferenceStore.getBoolean(
        "krold_sfw_hide_nsfw_sources",
        true,
    )

    val sfwHideByMetadata: Preference<Boolean> = preferenceStore.getBoolean(
        "krold_sfw_hide_by_metadata",
        true,
    )

    val sfwHideEcchiTags: Preference<Boolean> = preferenceStore.getBoolean(
        "krold_sfw_hide_ecchi_tags",
        false,
    )
}
