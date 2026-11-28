package com.muz.sdprobe.ui.theme

import android.content.Context

enum class ThemeMode(val label: String) {
    SYSTEM("Ikut Sistem"),
    DARK("Gelap"),
    LIGHT("Cerah")
}

object ThemePrefs {
    private const val PREF_NAME = "sdprobe_ui_prefs"
    private const val KEY_THEME = "theme_mode"

    fun load(context: Context): ThemeMode {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME, ThemeMode.SYSTEM.name)
        return ThemeMode.entries.firstOrNull { it.name == raw } ?: ThemeMode.SYSTEM
    }

    fun save(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, mode.name)
            .apply()
    }
}
