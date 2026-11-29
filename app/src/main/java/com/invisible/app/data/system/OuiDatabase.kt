package com.invisible.app.data.system

/**
 * Небольшая встроенная таблица производителей по OUI (первые 3 байта MAC).
 * Это не полная база IEEE: список можно расширять. Совпадение означает только
 * «вероятный производитель», а не точное определение устройства.
 */
object OuiDatabase {

    private val table: Map<String, String> = mapOf(
        // TP-Link
        "50C7BF" to "TP-Link", "14CC20" to "TP-Link", "EC086B" to "TP-Link", "C025E9" to "TP-Link",
        "F4F26D" to "TP-Link", "A42BB0" to "TP-Link", "98DAC4" to "TP-Link",
        // ASUS
        "04D4C4" to "ASUS", "1C872C" to "ASUS", "2C56DC" to "ASUS", "50465D" to "ASUS", "AC220B" to "ASUS",
        // Ubiquiti
        "24A43C" to "Ubiquiti", "44D9E7" to "Ubiquiti", "788A20" to "Ubiquiti", "802AA8" to "Ubiquiti",
        "F09FC2" to "Ubiquiti", "FCECDA" to "Ubiquiti",
        // MikroTik
        "4C5E0C" to "MikroTik", "64D154" to "MikroTik", "6C3B6B" to "MikroTik", "B869F4" to "MikroTik",
        "CC2DE0" to "MikroTik", "E48D8C" to "MikroTik",
        // Netgear
        "00146C" to "Netgear", "204E7F" to "Netgear", "28C68E" to "Netgear", "9C3DCF" to "Netgear", "A06391" to "Netgear",
        // D-Link
        "00055D" to "D-Link", "14D64D" to "D-Link", "28107B" to "D-Link", "78542E" to "D-Link", "1C7EE5" to "D-Link",
        // Huawei
        "00E0FC" to "Huawei", "286ED4" to "Huawei", "4846FB" to "Huawei", "74A528" to "Huawei", "ACE215" to "Huawei",
        // Xiaomi
        "286C07" to "Xiaomi", "34CE00" to "Xiaomi", "640980" to "Xiaomi", "7811DC" to "Xiaomi", "F8A45F" to "Xiaomi",
        // Apple
        "3C22FB" to "Apple", "28CFE9" to "Apple", "F01898" to "Apple", "A483E7" to "Apple", "BC926B" to "Apple",
        // Samsung
        "001247" to "Samsung", "8C7712" to "Samsung", "CC07AB" to "Samsung", "5C0A5B" to "Samsung", "94350A" to "Samsung"
    )

    private val routerVendors = setOf("TP-Link", "ASUS", "Ubiquiti", "MikroTik", "Netgear", "D-Link")
    private val phoneVendors = setOf("Apple", "Samsung", "Xiaomi", "Huawei")

    fun clean(mac: String?): String? {
        val hex = mac?.uppercase()?.filter { it in '0'..'9' || it in 'A'..'F' } ?: return null
        return if (hex.length == 12) hex else null
    }

    fun vendor(mac: String?): String? {
        val hex = clean(mac) ?: return null
        return table[hex.substring(0, 6)]
    }

    fun isRouterVendor(vendor: String?): Boolean = vendor != null && vendor in routerVendors
    fun isPhoneVendor(vendor: String?): Boolean = vendor != null && vendor in phoneVendors

    /**
     * «Локально администрируемый» MAC (второй по значимости бит первого байта = 1):
     * так выглядят случайные и виртуальные адреса, например у точки доступа смартфона.
     */
    fun isLocallyAdministered(mac: String?): Boolean {
        val hex = clean(mac) ?: return false
        val first = hex.substring(0, 2).toInt(16)
        return (first and 0x02) != 0
    }
}
