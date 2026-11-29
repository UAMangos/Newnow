package com.invisible.app.util

/**
 * Таблица соответствия кодов моделей названиям.
 * Если кода нет в таблице, возвращается сырой код.
 */
object DeviceNameMapper {

    private val models = mapOf(
        // Galaxy S24
        "SM-S921B" to "Samsung Galaxy S24",
        "SM-S921U" to "Samsung Galaxy S24",
        "SM-S921U1" to "Samsung Galaxy S24",
        "SM-S921W" to "Samsung Galaxy S24",
        "SM-S921N" to "Samsung Galaxy S24",
        "SM-S9210" to "Samsung Galaxy S24",
        "SM-S926B" to "Samsung Galaxy S24+",
        "SM-S926U" to "Samsung Galaxy S24+",
        "SM-S926N" to "Samsung Galaxy S24+",
        "SM-S928B" to "Samsung Galaxy S24 Ultra",
        "SM-S928U" to "Samsung Galaxy S24 Ultra",
        "SM-S928N" to "Samsung Galaxy S24 Ultra",
        "SM-S721B" to "Samsung Galaxy S24 FE",
        // Galaxy S23
        "SM-S911B" to "Samsung Galaxy S23",
        "SM-S916B" to "Samsung Galaxy S23+",
        "SM-S918B" to "Samsung Galaxy S23 Ultra",
        "SM-S711B" to "Samsung Galaxy S23 FE",
        // Galaxy S25
        "SM-S931B" to "Samsung Galaxy S25",
        "SM-S936B" to "Samsung Galaxy S25+",
        "SM-S938B" to "Samsung Galaxy S25 Ultra",
        "SM-S937B" to "Samsung Galaxy S25 Edge",
        // Galaxy Z
        "SM-F946B" to "Samsung Galaxy Z Fold5",
        "SM-F731B" to "Samsung Galaxy Z Flip5",
        "SM-F956B" to "Samsung Galaxy Z Fold6",
        "SM-F741B" to "Samsung Galaxy Z Flip6",
        // Galaxy A
        "SM-A546B" to "Samsung Galaxy A54",
        "SM-A556B" to "Samsung Galaxy A55",
        "SM-A346B" to "Samsung Galaxy A34",
        "SM-A356B" to "Samsung Galaxy A35",
        // Xiaomi
        "2206123SL" to "Xiaomi 12T Pro",
        "21091116C" to "Xiaomi Mi 11T Pro",
        "M2101K9G" to "Xiaomi Mi 11 Ultra",
        "M2011K2C" to "Xiaomi Mi 10T Pro"
    )

    private val chips = mapOf(
        "S5E9945" to "Exynos 2400",
        "S5E9925" to "Exynos 2200",
        "S5E9935" to "Exynos 2400e",
        "SM8750" to "Snapdragon 8 Elite",
        "SM8650" to "Snapdragon 8 Gen 3",
        "SM8550" to "Snapdragon 8 Gen 2",
        "SM8475" to "Snapdragon 8+ Gen 1",
        "SM8450" to "Snapdragon 8 Gen 1",
        "SM8635" to "Snapdragon 8s Gen 3",
        "TENSOR G3" to "Google Tensor G3",
        "TENSOR G4" to "Google Tensor G4"
    )

    /** Красивое название модели или null, если кода нет в таблице. */
    fun friendlyModel(code: String): String? = models[code.trim().uppercase()]

    fun friendlyChip(socCode: String): String? = chips[socCode.trim().uppercase()]
}
