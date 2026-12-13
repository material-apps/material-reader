package com.materialapps.reader.data

import android.content.Context

enum class LibraryViewMode { GRID, LIST }

object LibraryPrefs {
    private const val PREFS_NAME = "library_prefs"
    private const val KEY_VIEW_MODE = "view_mode"
    private const val KEY_HOME_SHOW_RECENT = "home_show_recent"
    private const val KEY_HOME_SHOW_SHELVES = "home_show_shelves"
    private const val KEY_HOME_SHOW_STATS = "home_show_stats"

    fun loadViewMode(context: Context): LibraryViewMode {
        val stored = context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_VIEW_MODE, null)
        return stored?.let { runCatching { LibraryViewMode.valueOf(it) }.getOrNull() }
            ?: LibraryViewMode.GRID
    }

    fun saveViewMode(context: Context, mode: LibraryViewMode) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_VIEW_MODE, mode.name)
            .apply()
    }

    fun loadHomeShowRecent(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HOME_SHOW_RECENT, true)

    fun saveHomeShowRecent(context: Context, v: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HOME_SHOW_RECENT, v)
            .apply()
    }

    fun loadHomeShowShelves(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HOME_SHOW_SHELVES, true)

    fun saveHomeShowShelves(context: Context, v: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HOME_SHOW_SHELVES, v)
            .apply()
    }

    fun loadHomeShowStats(context: Context): Boolean =
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HOME_SHOW_STATS, true)

    fun saveHomeShowStats(context: Context, v: Boolean) {
        context.applicationContext
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HOME_SHOW_STATS, v)
            .apply()
    }
}
