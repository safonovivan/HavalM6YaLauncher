package com.haval.yamlauncher

object TileGroups {

    data class Group(val id: String, val label: String, val icon: Int)

    val ALL = listOf(
        Group("nav", "Навигация", R.drawable.ic_nav),
        Group("music", "Музыка", R.drawable.ic_note),
        Group("radio", "Радио", R.drawable.ic_radio),
        Group("video", "Видео", R.drawable.ic_play),
        Group("browser", "Браузер", R.drawable.ic_globe),
        Group("files", "Файлы", R.drawable.ic_tile_folder),
        Group("settings", "Настройки", R.drawable.ic_settings),
        Group("camera", "Камера", R.drawable.ic_tile_camera),
        Group("dvr", "Регистратор", R.drawable.ic_tile_dvr),
        Group("phone", "Телефон", R.drawable.ic_tile_phone),
        Group("messages", "Сообщения", R.drawable.ic_tile_message),
        Group("messengers", "Мессенджеры", R.drawable.ic_tile_chat),
        Group("weather", "Погода", R.drawable.ic_sun),
        Group("diagnostics", "Диагностика", R.drawable.ic_speed),
        Group("store", "Магазин", R.drawable.ic_tile_store),
        Group("apps", "Приложения", R.drawable.ic_apps),
        Group("search", "Поиск", R.drawable.ic_search)
    )

    fun byId(id: String?): Group = ALL.firstOrNull { it.id == id } ?: ALL.first { it.id == "apps" }

    fun indexOf(id: String?): Int = ALL.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: ALL.indexOfFirst { it.id == "apps" }
}
