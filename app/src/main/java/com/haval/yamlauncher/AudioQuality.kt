package com.haval.yamlauncher

enum class AudioQuality(val wire: String, val label: String, val hint: String) {
    AUTO("auto", "Авто", "Лучший вариант aac/mp3"),
    HIGH("high", "Высокое", "Ближе к максимуму"),
    STANDARD("standard", "Стандарт", "Средний битрейт"),
    ECONOMY("economy", "Эконом", "Меньший трафик");

    companion object {
        fun fromWire(value: String?): AudioQuality =
            entries.firstOrNull { it.wire == value } ?: AUTO
    }
}
