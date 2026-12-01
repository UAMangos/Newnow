package com.invisible.app.data.system

import android.location.Location

/**
 * Общее хранилище последней точной позиции GPS-навигации.
 * Экран «GPS» кладёт сюда ту же позицию, которую показывает пользователю, а экран «Погода»
 * берёт её как главный источник координат: если сетевое/приблизительное место отличается от GPS, верим GPS.
 */
object GpsFixStore {

    @Volatile
    private var last: Location? = null

    /** Грубые позиции (вышки, IP, Wi-Fi) хуже этого порога не считаются навигационными. */
    private const val MAX_ACCURACY_M = 500f

    /**
     * Запоминает позицию (копию). Принимает её, если она достаточно точная и либо точнее прежней,
     * либо заметно новее: так грубая сетевая точка не затирает хороший GPS-фикс.
     */
    fun publish(loc: Location) {
        if (loc.hasAccuracy() && loc.accuracy > MAX_ACCURACY_M) return
        val cur = last
        val take = cur == null ||
            (loc.hasAccuracy() && cur.hasAccuracy() && loc.accuracy <= cur.accuracy + 5f && loc.time >= cur.time) ||
            loc.time > cur.time + 10_000L
        if (take) last = Location(loc)
    }

    /** Последняя позиция GPS-экрана, если она не старше [maxAgeMs]. */
    fun fresh(maxAgeMs: Long): Location? {
        val l = last ?: return null
        return if (System.currentTimeMillis() - l.time <= maxAgeMs) l else null
    }
}
