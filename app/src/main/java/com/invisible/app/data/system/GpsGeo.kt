package com.invisible.app.data.system

import android.content.Context
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Один контур страны: плоский массив (долгота, широта, ...) и габарит для быстрого отсечения. */
class GeoPoly(
    val pts: FloatArray,
    val minLon: Float,
    val maxLon: Float,
    val minLat: Float,
    val maxLat: Float
) {
    /** Центр габарита в радианах. */
    val cLon: Float = ((minLon + maxLon) / 2f) * (PI / 180.0).toFloat()
    val cLat: Float = ((minLat + maxLat) / 2f) * (PI / 180.0).toFloat()

    /** Угловой радиус габарита в радианах (для полярных и огромных контуров — вся сфера). */
    val radius: Float = run {
        if (maxLat > 80f || minLat < -80f) {
            4f
        } else {
            val dLon = (maxLon - minLon) * cos(((minLat + maxLat) / 2f) * (PI / 180.0)).toFloat()
            val dLat = maxLat - minLat
            hypot(dLon, dLat) / 2f * (PI / 180.0).toFloat() + 0.01f
        }
    }

    fun contains(lon: Float, lat: Float): Boolean {
        if (lon < minLon || lon > maxLon || lat < minLat || lat > maxLat) return false
        var inside = false
        val n = pts.size / 2
        var j = n - 1
        for (i in 0 until n) {
            val xi = pts[2 * i]
            val yi = pts[2 * i + 1]
            val xj = pts[2 * j]
            val yj = pts[2 * j + 1]
            if ((yi > lat) != (yj > lat) && lon < (xj - xi) * (lat - yi) / (yj - yi) + xi) {
                inside = !inside
            }
            j = i
        }
        return inside
    }
}

/** Страна: ISO-код, координаты столицы и контуры. */
class GeoCountry(
    val iso: String,
    val capLat: Float,
    val capLon: Float,
    val polys: List<GeoPoly>
) {
    /** Половина углового размера главного (самого крупного) контура страны, радианы. */
    val halfExtent: Float by lazy {
        var best = 0.02f
        var bestArea = -1f
        for (p in polys) {
            val dLon = (p.maxLon - p.minLon) * cos(((p.minLat + p.maxLat) / 2f) * (PI / 180.0)).toFloat()
            val dLat = p.maxLat - p.minLat
            val area = dLon * dLat
            if (area > bestArea) {
                bestArea = area
                best = max(dLon, dLat) / 2f * (PI / 180.0).toFloat()
            }
        }
        min(max(best, 0.012f), 1.2f)
    }
}

class GeoSet(val countries: List<GeoCountry>) {
    val byIso: Map<String, GeoCountry> = countries.filter { it.iso != "--" }.associateBy { it.iso }

    /** Страна, в которую попадает точка (долгота, широта), либо null. */
    fun countryAt(lon: Float, lat: Float): GeoCountry? {
        for (c in countries) {
            if (c.iso == "--") continue
            for (p in c.polys) if (p.contains(lon, lat)) return c
        }
        return null
    }

    /** Страна, в которую попадает точка, а если она у самого берега — ближайшая страна в пределах [maxDeg] градусов. */
    fun countryNear(lon: Float, lat: Float, maxDeg: Float): GeoCountry? {
        countryAt(lon, lat)?.let { return it }
        var best: GeoCountry? = null
        var bestD = maxDeg * maxDeg
        for (c in countries) {
            if (c.iso == "--") continue
            for (p in c.polys) {
                if (lon < p.minLon - maxDeg || lon > p.maxLon + maxDeg || lat < p.minLat - maxDeg || lat > p.maxLat + maxDeg) continue
                var i = 0
                while (i < p.pts.size) {
                    val dx = p.pts[i] - lon
                    val dy = p.pts[i + 1] - lat
                    val d = dx * dx + dy * dy
                    if (d < bestD) {
                        bestD = d
                        best = c
                    }
                    i += 2
                }
            }
        }
        return best
    }
}

class GpsGeoData(val coarse: GeoSet, val fine: GeoSet)

object GpsGeo {
    private var cached: GpsGeoData? = null

    /** Читает границы стран из assets. Вызывать в фоне. */
    fun load(context: Context): GpsGeoData? {
        cached?.let { return it }
        return try {
            val coarse = parse(context, "geo_coarse.txt")
            val fine = parse(context, "geo_fine.txt")
            val d = GpsGeoData(coarse, fine)
            cached = d
            d
        } catch (_: Throwable) {
            null
        }
    }

    private fun parse(context: Context, name: String): GeoSet {
        val countries = ArrayList<GeoCountry>()
        context.assets.open(name).bufferedReader(Charsets.UTF_8).useLines { lines ->
            var iso = "--"
            var capLat = 0f
            var capLon = 0f
            var polys = ArrayList<GeoPoly>()
            var isOpen = false
            fun flush() {
                if (isOpen && polys.isNotEmpty()) countries.add(GeoCountry(iso, capLat, capLon, polys))
            }
            for (line in lines) {
                if (line.isEmpty()) continue
                if (line[0] == 'C') {
                    flush()
                    val t = line.split(' ')
                    iso = t[1]
                    capLat = t[2].toFloat()
                    capLon = t[3].toFloat()
                    polys = ArrayList()
                    isOpen = true
                } else if (line[0] == 'P') {
                    val t = line.split(' ')
                    val n = t[1].toInt()
                    val arr = FloatArray(n * 2)
                    var minLon = 1000f
                    var maxLon = -1000f
                    var minLat = 1000f
                    var maxLat = -1000f
                    for (k in 0 until n * 2) {
                        val v = t[2 + k].toFloat()
                        arr[k] = v
                        if (k % 2 == 0) {
                            if (v < minLon) minLon = v
                            if (v > maxLon) maxLon = v
                        } else {
                            if (v < minLat) minLat = v
                            if (v > maxLat) maxLat = v
                        }
                    }
                    polys.add(GeoPoly(arr, minLon, maxLon, minLat, maxLat))
                }
            }
            flush()
        }
        return GeoSet(countries)
    }
}
