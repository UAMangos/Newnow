package com.invisible.app.data.datastore

import android.content.Context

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
    const val CUBES = "cubes"
    const val GLITCH = "glitch"
    const val CRACK = "crack"

    val all: List<ScreensaverInfo> = listOf(
        ScreensaverInfo(PLASMA, "1. Плазменный шар", "пульсирующий шар с плазмой и музыкой", true),
        ScreensaverInfo(CUBES, "2. Неоновые кубики", "объёмные светящиеся кубики, по ним бегут волны света", false),
        ScreensaverInfo(GLITCH, "3. Глитч", "цифровые помехи: полосы сдвигаются, цвета раздваиваются", false),
        ScreensaverInfo(CRACK, "4. Разбитый экран", "трещины растут, и экран гаснет", false)
    )

    private const val PREFS = "screensaver"
    private const val KEY_LAST = "last"

    /**
     * Выбирает, какую заставку показать сейчас: следующую после прошлой среди включённых (по кругу в порядке
     * списка). Номер запоминается между запусками приложения. Если ни одна не включена, возвращает null.
     */
    fun pickNext(context: Context, enabled: List<String>): String? {
        val order = all.map { it.id }.filter { it in enabled }
        if (order.isEmpty()) return null
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = prefs.getString(KEY_LAST, null)
        val next = order.getOrNull(order.indexOf(last) + 1) ?: order.first()
        prefs.edit().putString(KEY_LAST, next).apply()
        return next
    }
}
