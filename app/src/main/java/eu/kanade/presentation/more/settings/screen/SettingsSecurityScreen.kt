package eu.kanade.presentation.more.settings.screen

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.tachiyomi.core.security.PrivacyPreferences
import eu.kanade.tachiyomi.core.security.SecurityPreferences
import eu.kanade.tachiyomi.extension.ExtensionManager
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil.authenticate
import eu.kanade.tachiyomi.util.system.AuthenticatorUtil.isAuthenticationSupported
import eu.kanade.tachiyomi.util.system.telemetryIncluded
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import mihon.app.di.appGraph
import mihon.krold.sfw.SfwFilterEngine
import mihon.krold.sfw.SfwModePreferences
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.domain.category.interactor.GetCategories
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.i18n.pluralStringResource
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

@Serializable
data object SettingsSecurityScreen : SearchableSettings {

    @ReadOnlyComposable
    @Composable
    override fun getTitleRes() = MR.strings.pref_category_security

    @Composable
    override fun getPreferences(): List<Preference> {
        val context = LocalContext.current
        val securityPreferences = remember { context.appGraph.securityPreferences }
        val sfwPreferences = remember { context.appGraph.sfwModePreferences }
        val getCategories = remember { context.appGraph.getCategories }
        val extensionManager = remember { context.appGraph.extensionManager }
        val privacyPreferences = remember { context.appGraph.privacyPreferences }
        return buildList(3) {
            add(getSecurityGroup(securityPreferences))
            add(getSfwModeGroup(sfwPreferences, getCategories, extensionManager))
            if (!telemetryIncluded) return@buildList
            add(getFirebaseGroup(privacyPreferences))
        }
    }

    @Composable
    private fun getSfwModeGroup(
        sfwPreferences: SfwModePreferences,
        getCategories: GetCategories,
        extensionManager: ExtensionManager,
    ): Preference.PreferenceGroup {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val authSupported = remember { context.isAuthenticationSupported() }
        val sfwEnabled by sfwPreferences.sfwModeEnabled.collectAsState()
        val customHiddenTags by sfwPreferences.sfwCustomHiddenTags.collectAsState()
        var showCustomTagsDialog by remember { mutableStateOf(false) }

        val categories by remember { getCategories.subscribe() }.collectAsState(initial = emptyList())
        val categoryEntries = remember(categories) {
            categories
                .filterNot { it.isSystemCategory }
                .associate { it.id.toString() to it.name }
        }

        val loadedExtensions by remember { extensionManager.loadedExtensionsFlow }.collectAsState(initial = emptyList())
        val sourceEntries = remember(loadedExtensions) {
            loadedExtensions
                .flatMap { it.sources }
                .distinctBy { it.id }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
                .associate { source ->
                    source.id.toString() to "${source.name} (${source.lang.uppercase()})"
                }
        }

        if (showCustomTagsDialog) {
            var draft by remember(customHiddenTags) { mutableStateOf(customHiddenTags) }
            AlertDialog(
                onDismissRequest = { showCustomTagsDialog = false },
                title = { Text(stringResource(MR.strings.krold_sfw_mode_custom_tags)) },
                text = {
                    Column {
                        Text(
                            text = stringResource(MR.strings.krold_sfw_mode_custom_tags_dialog_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = { Text("ecchi, harem, doujinshi, gore") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val normalized = SfwFilterEngine.parseCustomTags(draft).joinToString(", ")
                            val oldSet = SfwFilterEngine.parseCustomTags(customHiddenTags)
                            val newSet = SfwFilterEngine.parseCustomTags(normalized)
                            val removed = oldSet - newSet
                            scope.launch {
                                val allowed = if (sfwEnabled && removed.isNotEmpty()) {
                                    (context as FragmentActivity).authenticate(
                                        title = context.stringResource(MR.strings.krold_sfw_mode_auth_settings_title),
                                    )
                                } else {
                                    true
                                }
                                if (allowed) {
                                    sfwPreferences.sfwCustomHiddenTags.set(normalized)
                                    showCustomTagsDialog = false
                                }
                            }
                        },
                    ) {
                        Text(stringResource(MR.strings.action_ok))
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showCustomTagsDialog = false }) {
                        Text(stringResource(MR.strings.action_cancel))
                    }
                },
            )
        }

        val customTagsSubtitle = customHiddenTags.takeIf { it.isNotBlank() }
            ?: stringResource(MR.strings.none)

        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.krold_sfw_mode_group_title),
            preferenceItems = listOf(
                Preference.PreferenceItem.SwitchPreference(
                    preference = sfwPreferences.sfwModeEnabled,
                    title = stringResource(MR.strings.krold_sfw_mode_title),
                    subtitle = stringResource(MR.strings.krold_sfw_mode_summary),
                    onValueChanged = { newValue ->
                        if (newValue) {
                            true
                        } else {
                            (context as FragmentActivity).authenticate(
                                title = context.stringResource(MR.strings.krold_sfw_mode_auth_disable_title),
                                subtitle = context.stringResource(MR.strings.krold_sfw_mode_auth_disable_subtitle),
                            )
                        }
                    },
                ),
                Preference.PreferenceItem.MultiSelectListPreference(
                    preference = sfwPreferences.sfwHiddenCategoryIds,
                    entries = categoryEntries,
                    title = stringResource(MR.strings.krold_sfw_mode_hidden_categories),
                    visible = categoryEntries.isNotEmpty(),
                    onValueChanged = { newValue ->
                        val removed = sfwPreferences.sfwHiddenCategoryIds.get() - newValue
                        if (sfwEnabled && removed.isNotEmpty()) {
                            (context as FragmentActivity).authenticate(
                                title = context.stringResource(MR.strings.krold_sfw_mode_auth_settings_title),
                            )
                        } else {
                            true
                        }
                    },
                ),
                Preference.PreferenceItem.MultiSelectListPreference(
                    preference = sfwPreferences.sfwHiddenSourceIds,
                    entries = sourceEntries,
                    title = stringResource(MR.strings.krold_sfw_mode_hidden_sources),
                    visible = sourceEntries.isNotEmpty(),
                    onValueChanged = { newValue ->
                        val removed = sfwPreferences.sfwHiddenSourceIds.get() - newValue
                        if (sfwEnabled && removed.isNotEmpty()) {
                            (context as FragmentActivity).authenticate(
                                title = context.stringResource(MR.strings.krold_sfw_mode_auth_settings_title),
                            )
                        } else {
                            true
                        }
                    },
                ),
                Preference.PreferenceItem.TextPreference(
                    title = stringResource(MR.strings.krold_sfw_mode_custom_tags),
                    subtitle = customTagsSubtitle,
                    onClick = { showCustomTagsDialog = true },
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = sfwPreferences.sfwHideNsfwSources,
                    title = stringResource(MR.strings.krold_sfw_mode_hide_nsfw_sources),
                    subtitle = stringResource(MR.strings.krold_sfw_mode_hide_nsfw_sources_summary),
                    onValueChanged = { newValue ->
                        if (sfwEnabled && !newValue) {
                            (context as FragmentActivity).authenticate(
                                title = context.stringResource(MR.strings.krold_sfw_mode_auth_settings_title),
                            )
                        } else {
                            true
                        }
                    },
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = sfwPreferences.sfwHideByMetadata,
                    title = stringResource(MR.strings.krold_sfw_mode_hide_metadata),
                    subtitle = stringResource(MR.strings.krold_sfw_mode_hide_metadata_summary),
                    onValueChanged = { newValue ->
                        if (sfwEnabled && !newValue) {
                            (context as FragmentActivity).authenticate(
                                title = context.stringResource(MR.strings.krold_sfw_mode_auth_settings_title),
                            )
                        } else {
                            true
                        }
                    },
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = sfwPreferences.sfwHideEcchiTags,
                    title = stringResource(MR.strings.krold_sfw_mode_hide_ecchi),
                    subtitle = stringResource(MR.strings.krold_sfw_mode_hide_ecchi_summary),
                    onValueChanged = { newValue ->
                        if (sfwEnabled && !newValue) {
                            (context as FragmentActivity).authenticate(
                                title = context.stringResource(MR.strings.krold_sfw_mode_auth_settings_title),
                            )
                        } else {
                            true
                        }
                    },
                ),
                Preference.PreferenceItem.InfoPreference(
                    title = stringResource(
                        if (authSupported) {
                            MR.strings.krold_sfw_mode_info
                        } else {
                            MR.strings.krold_sfw_mode_info_no_lock
                        },
                    ),
                ),
            ),
        )
    }

    @Composable
    private fun getSecurityGroup(
        securityPreferences: SecurityPreferences,
    ): Preference.PreferenceGroup {
        val context = LocalContext.current
        val authSupported = remember { context.isAuthenticationSupported() }
        val useAuthPref = securityPreferences.useAuthenticator
        val useAuth by useAuthPref.collectAsState()

        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.pref_security),
            preferenceItems = listOf(
                Preference.PreferenceItem.SwitchPreference(
                    preference = useAuthPref,
                    title = stringResource(MR.strings.lock_with_biometrics),
                    visible = authSupported,
                    onValueChanged = {
                        (context as FragmentActivity).authenticate(
                            title = context.stringResource(MR.strings.lock_with_biometrics),
                        )
                    },
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = securityPreferences.lockAppAfter,
                    entries = LockAfterValues
                        .associateWith {
                            when (it) {
                                -1 -> stringResource(MR.strings.lock_never)
                                0 -> stringResource(MR.strings.lock_always)
                                else -> pluralStringResource(MR.plurals.lock_after_mins, count = it, it)
                            }
                        },
                    title = stringResource(MR.strings.lock_when_idle),
                    visible = authSupported && useAuth,
                    onValueChanged = {
                        (context as FragmentActivity).authenticate(
                            title = context.stringResource(MR.strings.lock_when_idle),
                        )
                    },
                ),

                Preference.PreferenceItem.SwitchPreference(
                    preference = securityPreferences.hideNotificationContent,
                    title = stringResource(MR.strings.hide_notification_content),
                ),
                Preference.PreferenceItem.ListPreference(
                    preference = securityPreferences.secureScreen,
                    entries = SecurityPreferences.SecureScreenMode.entries
                        .associateWith { stringResource(it.titleRes) },
                    title = stringResource(MR.strings.secure_screen),
                ),
                Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.secure_screen_summary)),
            ),
        )
    }

    @Composable
    private fun getFirebaseGroup(
        privacyPreferences: PrivacyPreferences,
    ): Preference.PreferenceGroup {
        return Preference.PreferenceGroup(
            title = stringResource(MR.strings.pref_firebase),
            preferenceItems = listOf(
                Preference.PreferenceItem.SwitchPreference(
                    preference = privacyPreferences.crashlytics,
                    title = stringResource(MR.strings.onboarding_permission_crashlytics),
                    subtitle = stringResource(MR.strings.onboarding_permission_crashlytics_description),
                ),
                Preference.PreferenceItem.SwitchPreference(
                    preference = privacyPreferences.analytics,
                    title = stringResource(MR.strings.onboarding_permission_analytics),
                    subtitle = stringResource(MR.strings.onboarding_permission_analytics_description),
                ),
                Preference.PreferenceItem.InfoPreference(stringResource(MR.strings.firebase_summary)),
            ),
        )
    }
}

private val LockAfterValues = listOf(
    0, // Always
    1,
    2,
    5,
    10,
    -1, // Never
)
