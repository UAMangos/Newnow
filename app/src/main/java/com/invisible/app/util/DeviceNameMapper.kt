package com.invisible.app.util

object DeviceNameMapper {

    private val mappings = mapOf(
        // Samsung Galaxy S24 line
        "SM-S921B" to "Samsung Galaxy S24 (SM-S921B)",
        "SM-S921U" to "Samsung Galaxy S24 (SM-S921U)",
        "SM-S921U1" to "Samsung Galaxy S24 (SM-S921U1)",
        "SM-S921W" to "Samsung Galaxy S24 (SM-S921W)",
        "SM-S926B" to "Samsung Galaxy S24+ (SM-S926B)",
        "SM-S928B" to "Samsung Galaxy S24 Ultra (SM-S928B)",
        // Samsung Galaxy S23 line
        "SM-S911B" to "Samsung Galaxy S23 (SM-S911B)",
        "SM-S916B" to "Samsung Galaxy S23+ (SM-S916B)",
        "SM-S918B" to "Samsung Galaxy S23 Ultra (SM-S918B)",
        // Samsung Galaxy S25 line
        "SM-S931B" to "Samsung Galaxy S25 (SM-S931B)",
        "SM-S936B" to "Samsung Galaxy S25+ (SM-S936B)",
        "SM-S938B" to "Samsung Galaxy S25 Ultra (SM-S938B)",
        // Popular Xiaomi
        "2206123SL" to "Xiaomi 12T Pro (2206123SL)",
        "21091116C" to "Xiaomi Mi 11T Pro (21091116C)",
        "M2101K9G" to "Xiaomi Mi 11 Ultra (M2101K9G)",
        "M2011K2C" to "Xiaomi Mi 10T Pro (M2011K2C)",
        // Popular Pixel
        "gctvkq" to "Google Pixel 8 (gctvkq)",
        "gctplq" to "Google Pixel 8 Pro (gctplq)",
        "gctidq" to "Google Pixel 8a (gctidq)",
        "g1cqz" to "Google Pixel 7a (g1cqz)",
    )

    fun getFriendlyName(model: String): String {
        return mappings[model] ?: model
    }

    fun getManufacturer(model: String): String {
        return when {
            model.startsWith("SM-") -> "Samsung"
            model.startsWith("Pixel") || model.startsWith("gct") -> "Google"
            model.startsWith("22") || model.startsWith("21") || model.startsWith("M2") -> "Xiaomi"
            else -> "Неизвестно"
        }
    }
}
