package mihon.krold.widget

import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import tachiyomi.core.common.preference.Preference
import tachiyomi.core.common.preference.PreferenceStore

@Inject
@SingleIn(AppScope::class)
class KroldWidgetPreferences(
    preferenceStore: PreferenceStore,
) {

    val categoryWidgetAssignments: Preference<Set<String>> = preferenceStore.getStringSet(
        "krold_widget_category_assignments",
        emptySet(),
    )

    fun getCategoryId(appWidgetId: Int): Long {
        return parseAssignments(categoryWidgetAssignments.get())[appWidgetId] ?: ALL_LIBRARY_CATEGORY_ID
    }

    fun observeCategoryId(appWidgetId: Int): Flow<Long> {
        return categoryWidgetAssignments.changes().map { entries ->
            parseAssignments(entries)[appWidgetId] ?: ALL_LIBRARY_CATEGORY_ID
        }
    }

    fun setCategoryId(appWidgetId: Int, categoryId: Long) {
        val map = parseAssignments(categoryWidgetAssignments.get()).toMutableMap()
        map[appWidgetId] = categoryId
        categoryWidgetAssignments.set(encodeAssignments(map))
    }

    fun removeWidgets(appWidgetIds: IntArray) {
        if (appWidgetIds.isEmpty()) return
        val map = parseAssignments(categoryWidgetAssignments.get()).toMutableMap()
        var changed = false
        appWidgetIds.forEach { id ->
            if (map.remove(id) != null) changed = true
        }
        if (changed) {
            categoryWidgetAssignments.set(encodeAssignments(map))
        }
    }

    companion object {
        const val ALL_LIBRARY_CATEGORY_ID = -1L

        fun parseAssignments(entries: Set<String>): Map<Int, Long> {
            val map = linkedMapOf<Int, Long>()
            entries.forEach { entry ->
                val parts = entry.split(':')
                if (parts.size == 2) {
                    val widgetId = parts[0].toIntOrNull()
                    val catId = parts[1].toLongOrNull()
                    if (widgetId != null && catId != null) {
                        map[widgetId] = catId
                    }
                }
            }
            return map
        }

        fun encodeAssignments(map: Map<Int, Long>): Set<String> {
            return map.entries.mapTo(linkedSetOf()) { (widgetId, catId) -> "$widgetId:$catId" }
        }
    }
}
