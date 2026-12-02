package com.invisible.app.data.system

import android.location.Location

/**
 * Общее хранилище последней точной позиции GPS-навигации.
 * Экран «GPS» кладёт сюда каждую полученную позицию, экран «Погода» берёт её как главный источник
 * координат: если сетевое/приблизительное место отличается от GPS, верим GPS.
 */
object GpsFixStore {

    @Volatile
    private var last: Location? = null

    /** Запоминает позицию (копию), если она новее и не хуже по времени, чем уже сохранённая. */
    fun publish(loc: Location) {
        val cur = last
        if (cur == null || loc.time >= cur.time) last = Location(loc)
    }

    /** Последняя позиция GPS-экрана, если она не старше [maxAgeMs]. */
    fun fresh(maxAgeMs: Long): Location? {
        val l = last ?: return null
        return if (System.currentTimeMillis() - l.time <= maxAgeMs) l else null
    }
}
