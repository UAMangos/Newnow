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
    const val VORTEX = "vortex"
    const val PARTICLES = "particles"
    const val HYPERJUMP = "hyperjump"
    const val CRACK = "crack"

    val all: List<ScreensaverInfo> = listOf(
        ScreensaverInfo(PLASMA, "1. Плазменный шар", "пульсирующий шар с плазмой и музыкой", true),
        ScreensaverInfo(VORTEX, "2. Воронка", "чёрная дыра затягивает экран", false),
        ScreensaverInfo(PARTICLES, "3. Распад на частицы", "экран рассыпается на неоновые искры", false),
        ScreensaverInfo(HYPERJUMP, "4. Гиперпрыжок", "полёт сквозь звёзды на огромной скорости", false),
        ScreensaverInfo(CRACK, "5. Разбитый экран", "трещины растут, и экран гаснет", false)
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
