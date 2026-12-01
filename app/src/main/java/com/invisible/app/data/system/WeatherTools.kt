package com.invisible.app.data.system

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.core.location.LocationListenerCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.coroutines.resume

data class WeatherData(
    val tempC: Double,
    val feelsC: Double,
    val code: Int,
    val isDay: Boolean,
    val windKmh: Double
)

data class PlaceInfo(
    val country: String,
    val countryCode: String,
    val city: String,
    val district: String
)

data class WeatherReport(
    val weather: WeatherData,
    val place: PlaceInfo?,
    val approximate: Boolean,
    /** Координаты, по которым получена погода (по ним же определяется название места). */
    val lat: Double,
    val lon: Double,
    /** true — взяты координаты GPS-навигации (они в приоритете над сетевыми и IP). */
    val fromGps: Boolean
)

enum class SceneKind { Clear, PartlyCloudy, Cloudy, Fog, Rain, Snow, Thunder }

/**
 * Погода без ключей и регистрации: Open-Meteo.
 * Название места: OpenStreetMap Nominatim, запасной вариант — Geocoder телефона.
 */
object WeatherTools {

    fun sceneOf(code: Int): SceneKind = when (code) {
        0, 1 -> SceneKind.Clear
        2 -> SceneKind.PartlyCloudy
        3 -> SceneKind.Cloudy
        45, 48 -> SceneKind.Fog
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> SceneKind.Rain
        71, 73, 75, 77, 85, 86 -> SceneKind.Snow
        95, 96, 99 -> SceneKind.Thunder
        else -> SceneKind.Cloudy
    }

    fun isHeavy(code: Int): Boolean = code in listOf(63, 65, 66, 67, 81, 82, 75, 86, 95, 96, 99)

    fun describe(code: Int): String = when (code) {
        0 -> "Ясно"
        1 -> "В основном ясно"
        2 -> "Переменная облачность"
        3 -> "Пасмурно"
        45 -> "Туман"
        48 -> "Изморозный туман"
        51 -> "Лёгкая морось"
        53 -> "Морось"
        55 -> "Сильная морось"
        56, 57 -> "Ледяная морось"
        61 -> "Небольшой дождь"
        63 -> "Дождь"
        65 -> "Сильный дождь"
        66, 67 -> "Ледяной дождь"
        71 -> "Небольшой снег"
        73 -> "Снег"
        75 -> "Сильный снегопад"
        77 -> "Снежная крупа"
        80 -> "Небольшие ливни"
        81 -> "Ливни"
        82 -> "Сильные ливни"
        85 -> "Снежные заряды"
        86 -> "Сильные снежные заряды"
        95 -> "Гроза"
        96, 99 -> "Гроза с градом"
        else -> "Погода неизвестна"
    }

    /** Флаг страны из двухбуквенного кода (UA -> флаг Украины). */
    fun flagEmoji(countryCode: String): String {
        val cc = countryCode.trim().uppercase()
        if (cc.length != 2 || !cc.all { it in 'A'..'Z' }) return "🌍"
        val sb = StringBuilder()
        for (ch in cc) {
            sb.appendCodePoint(0x1F1E6 + (ch - 'A'))
        }
        return sb.toString()
    }

    /** Определяет позицию, погоду и название места. Бросает IllegalStateException с понятным текстом. */
    suspend fun load(context: Context): WeatherReport = withContext(Dispatchers.IO) {
        val loc = findLocation(context)
        val lat: Double
        val lon: Double
        var approx = false
        var fromGps = false
        if (loc != null) {
            lat = loc.latitude
            lon = loc.longitude
            fromGps = loc.provider == LocationManager.GPS_PROVIDER || loc.provider == FUSED_PROVIDER
        } else {
            val ip = ipLocation()
                ?: throw IllegalStateException(
                    "Не удалось определить местоположение. Включите геолокацию и проверьте интернет."
                )
            lat = ip.first
            lon = ip.second
            approx = true
        }
        val weather = fetchWeather(lat, lon)
            ?: throw IllegalStateException(
                "Не удалось получить погоду. Проверьте интернет и нажмите «Обновить»."
            )
        val place = fetchPlace(context, lat, lon)
        WeatherReport(weather, place, approx, lat, lon, fromGps)
    }

    // ---------- местоположение ----------

    /** Допустимый возраст позиции GPS и сетевой позиции. */
    private const val GPS_MAX_AGE_MS = 30L * 60L * 1000L
    private const val NET_MAX_AGE_MS = 20L * 60L * 1000L

    private const val FUSED_PROVIDER = "fused"

    /**
     * Координаты для погоды. Приоритет у GPS-навигации:
     *  1) позиция, которую только что получил экран «GPS» (или последняя известная позиция GPS-датчика);
     *  2) если GPS-позиции нет, но датчик включён, делаем короткое свежее измерение GPS;
     *  3) только потом сеть (быстро, для города хватает) и устаревшие данные.
     * Если сетевая позиция отличается от GPS, берётся GPS.
     */
    @SuppressLint("MissingPermission")
    private suspend fun findLocation(context: Context): Location? {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val fine = ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val now = System.currentTimeMillis()

        // последние известные позиции: отдельно GPS и отдельно всё остальное
        var gpsKnown: Location? = GpsFixStore.fresh(GPS_MAX_AGE_MS)
        var netKnown: Location? = null
        val enabledProviders = try {
            lm.getProviders(true)
        } catch (_: Exception) {
            emptyList<String>()
        }
        for (p in enabledProviders) {
            // GPS-датчик при одном лишь приблизительном разрешении бросает исключение: пропускаем его, но не всё остальное
            try {
                val l = lm.getLastKnownLocation(p) ?: continue
                if (p == LocationManager.GPS_PROVIDER) {
                    val g = gpsKnown
                    // позиция из GPS-экрана в приоритете; системная «последняя известная» берётся, только если она новее
                    // не меньше чем на минуту и не грубее (иначе остаётся то, что видит пользователь на экране GPS)
                    val usable = now - l.time <= GPS_MAX_AGE_MS && (!l.hasAccuracy() || l.accuracy <= 500f)
                    if (usable && (g == null || l.time > g.time + 60_000L)) gpsKnown = l
                } else {
                    val n = netKnown
                    if (n == null || l.time > n.time) netKnown = l
                }
            } catch (_: Exception) {
            }
        }

        // 1. свежий GPS: он главный. Сеть нужна лишь для сравнения.
        val gps = gpsKnown
        if (gps != null) {
            // Сетевое место может отличаться от GPS (вышки, Wi-Fi, IP). Какая бы ни была разница,
            // берём GPS-навигацию: она точнее.
            return gps
        }

        // 2. GPS-позиции нет: пробуем получить свежую по GPS (если можно), затем по сети
        val providers = mutableListOf<String>()
        if (fine) providers.add(LocationManager.GPS_PROVIDER)
        providers.add(LocationManager.NETWORK_PROVIDER)
        var freshNet: Location? = null
        for (p in providers) {
            val enabled = try {
                lm.isProviderEnabled(p)
            } catch (_: Exception) {
                false
            }
            if (!enabled) continue
            val fix = freshFix(lm, p, 6000L) ?: continue
            if (p == LocationManager.GPS_PROVIDER) return fix
            freshNet = fix
            break
        }
        if (freshNet != null) return freshNet

        // 3. сеть, найденная ранее, затем устаревшая позиция (не старше 12 часов)
        val net = netKnown
        if (net != null && now - net.time <= NET_MAX_AGE_MS) return net
        val stale = listOfNotNull(net, GpsFixStore.fresh(12L * 60L * 60L * 1000L)).maxByOrNull { it.time }
        if (stale != null && now - stale.time < 12L * 60L * 60L * 1000L) return stale
        return null
    }

    @SuppressLint("MissingPermission")
    private suspend fun freshFix(lm: LocationManager, provider: String, timeoutMs: Long): Location? {
        var listener: LocationListenerCompat? = null
        try {
            return withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine<Location?> { cont ->
                    val l = object : LocationListenerCompat {
                        override fun onLocationChanged(loc: Location) {
                            if (cont.isActive) cont.resume(loc)
                        }
                    }
                    listener = l
                    lm.requestLocationUpdates(provider, 0L, 0f, l, Looper.getMainLooper())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return null
        } finally {
            val l = listener
            if (l != null) {
                try {
                    lm.removeUpdates(l)
                } catch (_: Exception) {
                }
            }
        }
    }

    /** Запасной вариант: примерное место по IP. */
    private fun ipLocation(): Pair<Double, Double>? {
        val body = httpGet("https://ipwho.is/") ?: return null
        return try {
            val o = JSONObject(body)
            if (!o.optBoolean("success", false)) null
            else Pair(o.getDouble("latitude"), o.getDouble("longitude"))
        } catch (_: Exception) {
            null
        }
    }

    // ---------- погода ----------

    private fun fetchWeather(lat: Double, lon: Double): WeatherData? {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=" +
            String.format(Locale.US, "%.4f", lat) +
            "&longitude=" + String.format(Locale.US, "%.4f", lon) +
            "&current=temperature_2m,apparent_temperature,weather_code,is_day,wind_speed_10m" +
            "&timezone=auto"
        val body = httpGet(url) ?: return null
        return try {
            val c = JSONObject(body).getJSONObject("current")
            WeatherData(
                tempC = c.getDouble("temperature_2m"),
                feelsC = c.optDouble("apparent_temperature", c.getDouble("temperature_2m")),
                code = c.getInt("weather_code"),
                isDay = c.optInt("is_day", 1) == 1,
                windKmh = c.optDouble("wind_speed_10m", 0.0)
            )
        } catch (_: Exception) {
            null
        }
    }

    // ---------- название места ----------

    private fun fetchPlace(context: Context, lat: Double, lon: Double): PlaceInfo? =
        nominatim(lat, lon) ?: geocoder(context, lat, lon)

    private fun firstNonBlank(o: JSONObject, vararg keys: String): String {
        for (k in keys) {
            val v = o.optString(k, "").trim()
            if (v.isNotEmpty()) return v
        }
        return ""
    }

    private fun nominatim(lat: Double, lon: Double): PlaceInfo? {
        val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2" +
            "&lat=" + String.format(Locale.US, "%.5f", lat) +
            "&lon=" + String.format(Locale.US, "%.5f", lon) +
            "&zoom=14&addressdetails=1&accept-language=ru"
        val body = httpGet(url) ?: return null
        return try {
            val a = JSONObject(body).optJSONObject("address") ?: return null
            val country = a.optString("country", "")
            val code = a.optString("country_code", "").uppercase()
            val city = firstNonBlank(a, "city", "town", "village", "municipality", "hamlet", "state")
            var district = firstNonBlank(a, "city_district", "suburb", "borough", "district", "county", "state_district")
            if (district == city) district = ""
            if (country.isBlank() && city.isBlank()) null
            else PlaceInfo(country, code, city, district)
        } catch (_: Exception) {
            null
        }
    }

    private fun geocoder(context: Context, lat: Double, lon: Double): PlaceInfo? {
        if (!Geocoder.isPresent()) return null
        return try {
            @Suppress("DEPRECATION")
            val list = Geocoder(context, Locale("ru")).getFromLocation(lat, lon, 1)
            val a = list?.firstOrNull() ?: return null
            val city = a.locality ?: a.subAdminArea ?: ""
            var district = a.subLocality ?: a.subAdminArea ?: ""
            if (district == city) district = ""
            PlaceInfo(a.countryName ?: "", a.countryCode ?: "", city, district)
        } catch (_: Exception) {
            null
        }
    }

    // ---------- сеть ----------

    private fun httpGet(url: String): String? = try {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10000
        c.readTimeout = 10000
        c.setRequestProperty("User-Agent", "InvisibleApp/1.0 (Android; personal use)")
        c.setRequestProperty("Accept-Language", "ru")
        try {
            if (c.responseCode in 200..299) c.inputStream.bufferedReader().use { it.readText() } else null
        } finally {
            c.disconnect()
        }
    } catch (_: Exception) {
        null
    }
}
