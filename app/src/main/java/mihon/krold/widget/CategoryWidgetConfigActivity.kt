package mihon.krold.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.ui.base.activity.BaseActivity
import eu.kanade.tachiyomi.util.view.setComposeContent
import kotlinx.coroutines.launch
import mihon.app.di.appGraph
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource
import tachiyomi.presentation.core.util.collectAsState

class CategoryWidgetConfigActivity : BaseActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val graph = appGraph
        val widgetPreferences = graph.kroldWidgetPreferences
        val sfwPreferences = graph.sfwModePreferences
        val getCategories = graph.getCategories

        setComposeContent {
            val scope = rememberCoroutineScope()
            val categories by remember { getCategories.subscribe() }.collectAsState(initial = emptyList())
            val sfwEnabled by sfwPreferences.sfwModeEnabled.collectAsState()
            val hiddenCategoryIds by sfwPreferences.sfwHiddenCategoryIds.collectAsState()
            val currentSelectedId = remember(appWidgetId) { widgetPreferences.getCategoryId(appWidgetId) }

            val visibleCategories = remember(categories, sfwEnabled, hiddenCategoryIds) {
                val hiddenLongs = hiddenCategoryIds.mapNotNullTo(mutableSetOf()) { it.toLongOrNull() }
                categories.filter { cat ->
                    !cat.isSystemCategory && (!sfwEnabled || cat.id !in hiddenLongs)
                }
            }

            fun onPickCategory(categoryId: Long) {
                scope.launch {
                    widgetPreferences.setCategoryId(appWidgetId, categoryId)
                    CategoryGridGlanceWidget.updateWidget(this@CategoryWidgetConfigActivity, appWidgetId)
                    val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                    setResult(RESULT_OK, result)
                    finish()
                }
            }

            Scaffold(
                topBar = { scrollBehavior ->
                    AppBar(
                        title = stringResource(MR.strings.krold_widget_category_pick_title),
                        navigateUp = ::finish,
                        scrollBehavior = scrollBehavior,
                    )
                },
            ) { paddingValues ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(paddingValues),
                ) {
                    Text(
                        text = stringResource(MR.strings.krold_widget_category_pick_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                    HorizontalDivider()
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item(key = "all_library") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPickCategory(KroldWidgetPreferences.ALL_LIBRARY_CATEGORY_ID) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = currentSelectedId == KroldWidgetPreferences.ALL_LIBRARY_CATEGORY_ID,
                                    onClick = null,
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(MR.strings.krold_widget_category_all),
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }

                        items(visibleCategories, key = { it.id }) { category ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onPickCategory(category.id) }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = currentSelectedId == category.id,
                                    onClick = null,
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = category.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                )
                            }
                        }

                        item {
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
            }
        }
    }
}
