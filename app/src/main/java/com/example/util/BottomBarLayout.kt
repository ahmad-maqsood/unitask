package com.example.util

import android.content.Context
import androidx.core.content.edit

/**
 * Everything that can sit in the bottom bar. The first five are the main tabs, the rest come from
 * the More menu. [key] is what is saved, so never change a key once released.
 */
enum class BarItem(val key: String, val isMainTab: Boolean) {
    DEADLINES("deadlines", true),
    TIMETABLE("timetable", true),
    COURSES("courses", true),
    GROUPS("groups", true),
    MYTASKS("mytasks", true),
    NOTES("notes", false),
    TIMER("timer", false),
    PROGRESS("progress", false),
    RECENTLY_DELETED("recently_deleted", false),
    HELP("help", false),
    SETTINGS("settings", false)
}

/**
 * The rules for the customizable bottom bar. The bar is an ordered list of [BarItem]s:
 *  - it holds at most [MAX_ITEMS] (more would not fit on a phone),
 *  - it always keeps at least one main tab, so the person can never lock themselves out of the content,
 *  - an item appears at most once.
 * Everything here is plain Kotlin so it can be tested without a phone.
 */
object BottomBarLayout {

    const val MAX_ITEMS = 5

    /** The bar as it was before it could be changed. */
    val DEFAULT: List<BarItem> = listOf(
        BarItem.DEADLINES, BarItem.TIMETABLE, BarItem.COURSES, BarItem.GROUPS, BarItem.MYTASKS
    )

    /** Reads a saved layout. Anything unreadable or against the rules gives [DEFAULT] or is trimmed. */
    fun parse(stored: String?): List<BarItem> {
        if (stored.isNullOrBlank()) return DEFAULT
        val items = stored.split(',')
            .mapNotNull { key -> BarItem.entries.firstOrNull { it.key == key.trim() } }
            .distinct()
            .take(MAX_ITEMS)
        return if (items.any { it.isMainTab }) items else DEFAULT
    }

    fun serialize(items: List<BarItem>): String = items.joinToString(",") { it.key }

    /** Items that are not in the bar, main tabs first, in their usual order. */
    fun available(items: List<BarItem>): List<BarItem> = BarItem.entries.filter { it !in items }

    fun canAdd(items: List<BarItem>): Boolean = items.size < MAX_ITEMS

    /** False when [item] is not in the bar, or is the last main tab. */
    fun canRemove(items: List<BarItem>, item: BarItem): Boolean =
        item in items && !(item.isMainTab && items.count { it.isMainTab } == 1)

    fun add(items: List<BarItem>, item: BarItem): List<BarItem> =
        if (item in items || !canAdd(items)) items else items + item

    fun remove(items: List<BarItem>, item: BarItem): List<BarItem> =
        if (canRemove(items, item)) items - item else items

    /** Moves [item] one place earlier (-1) or later (+1). At the ends nothing changes. */
    fun move(items: List<BarItem>, item: BarItem, delta: Int): List<BarItem> {
        val from = items.indexOf(item)
        val to = from + delta
        if (from < 0 || to !in items.indices) return items
        return items.toMutableList().also {
            it.removeAt(from)
            it.add(to, item)
        }
    }

    /** The first main tab in the bar: where Back returns to, and the tab the app starts on. */
    fun homeTab(items: List<BarItem>): BarItem = items.firstOrNull { it.isMainTab } ?: BarItem.DEADLINES
}

/** Remembers the bottom bar layout on this phone. */
class BottomBarPrefs(context: Context) {

    private val prefs =
        context.applicationContext.getSharedPreferences("bottom_bar_prefs", Context.MODE_PRIVATE)

    var layout: List<BarItem>
        get() = BottomBarLayout.parse(prefs.getString(KEY_LAYOUT, null))
        set(value) = prefs.edit { putString(KEY_LAYOUT, BottomBarLayout.serialize(value)) }

    private companion object {
        const val KEY_LAYOUT = "layout"
    }
}
