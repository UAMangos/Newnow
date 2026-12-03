package com.invisible.app.data.datastore

/** Описание одной заставки для раздела «Настройки → Заставка». */
data class ScreensaverInfo(
    val id: String,
    val title: String,
    val description: String,
    val enabledByDefault: Boolean
)

/** Перечень заставок приложения. Новая заставка добавляется одной строкой в [all]. */
object Screensavers {
    const val PLASMA = "plasma"

    val all: List<ScreensaverInfo> = listOf(
        ScreensaverInfo(
            id = PLASMA,
            title = "1. Плазменный шар",
            description = "пульсирующий шар с плазмой и музыкой",
            enabledByDefault = true
        )
    )
}
