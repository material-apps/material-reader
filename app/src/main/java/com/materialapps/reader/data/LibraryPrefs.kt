package com.materialapps.reader.data

import android.content.Context

enum class LibraryViewMode { GRID, LIST }

object LibraryPrefs {
    private const val PREFS_NAME = "library_prefs"
    private const val KEY_VIEW_MODE = "view_mode"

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
}
