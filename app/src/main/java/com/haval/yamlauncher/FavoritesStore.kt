package com.haval.yamlauncher

import android.content.Context

object FavoritesStore {
    private const val FILE = "launcher_ui"
    private const val KEY = "radio_favorites"

    fun ids(context: Context): Set<String> =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet())
            ?.toSet()
            ?: emptySet()

    fun isFavorite(context: Context, id: String): Boolean = ids(context).contains(id)

    fun toggle(context: Context, id: String): Boolean {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val current = (prefs.getStringSet(KEY, emptySet()) ?: emptySet()).toMutableSet()
        val nowFavorite = if (current.contains(id)) {
            current.remove(id)
            false
        } else {
            current.add(id)
            true
        }
        prefs.edit().putStringSet(KEY, current).apply()
        return nowFavorite
    }
}
