package com.safestep.routes

import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import javax.net.ssl.HttpsURLConnection

fun interface RiskSource {
    fun score(segmentId: String): Double?
}

class ServiceError(val code:Int): java.io.IOException()

fun roads(a: Point, b: Point, feed: RiskFeed = RiskFeed { emptyList() }): Network {
    val center = Point((a.lat+b.lat)/2,(a.lon+b.lon)/2)
    val dy = 0.003
    val dx = dy / kotlin.math.cos(Math.toRadians(center.lat)).coerceAtLeast(0.1)
    val box = listOf(minOf(a.lat,b.lat)-dy,minOf(a.lon,b.lon)-dx,maxOf(a.lat,b.lat)+dy,maxOf(a.lon,b.lon)+dx).joinToString(",")
    val query = """[out:json][timeout:20];
        way($box)
        ["highway"~"^(pedestrian|footway|steps|living_street|residential|path|service|unclassified)$"]
        ["access"!~"^(no|private|customers|permit)$"]["foot"!~"^(no|private|use_sidepath)$"]
        ["oneway:foot"!~"^(yes|1|-1)$"]["area"!="yes"];
        out body geom;"""
    val connection = URL("https://overpass-api.de/api/interpreter").openConnection() as HttpsURLConnection
    val json = try {
        connection.connectTimeout = 10000
        connection.readTimeout = 25000
        connection.setRequestProperty("User-Agent","SafeStepRoutes/0.1 (Android student project)")
        connection.setRequestProperty("Content-Type","application/x-www-form-urlencoded; charset=UTF-8")
        connection.doOutput = true
        connection.outputStream.use { it.write(("data="+URLEncoder.encode(query,"UTF-8")).toByteArray()) }
        if(connection.responseCode!=200) throw ServiceError(connection.responseCode)
        JSONObject(connection.inputStream.bufferedReader().use { it.readText() })
    } finally { connection.disconnect() }
    val graph = parseRoads(json, RiskSource { null })
    return graph.scored(feed)
}

fun Network.scored(feed:RiskFeed):Network {
    val records = try { feed.read(streets.map { it.id }.toSet()) }
        catch(e:java.io.IOException) { emptyList() }
    return withReadings(records, System.currentTimeMillis())
}

// OSM etiketleri ölçüm değildir. Soğukta yaya geçişi için yaklaşık ek risk verir.
data class RoadDetails(val factor: Double = 0.0, val labels: List<String> = emptyList(),
    val slopeKnown: Boolean = false, val shadeKnown: Boolean = false, val surfaceKnown: Boolean = false)

internal fun roadDetails(tags: JSONObject?): RoadDetails {
    if (tags == null) return RoadDetails()
    val labels = mutableListOf<String>()
    fun mark(label: String, value: Double): Double { labels.add(label); return value }
    val sidewalk = tags.optString("sidewalk")
    val type = when (tags.optString("highway")) {
        "steps" -> mark("Merdiven", .55)
        "path" -> mark("Patika", .30)
        "service", "unclassified", "residential", "living_street" -> when(sidewalk) {
            "no", "none" -> mark("Kaldırım yok", .32)
            "yes","both","left","right" -> mark("Kaldırım", .10)
            else -> if (tags.optString("highway") in listOf("service","unclassified")) .22 else .15
        }
        "footway", "pedestrian" -> when(tags.optString("footway")) {
            "crossing" -> mark("Yaya geçidi", .18)
            "sidewalk" -> mark("Kaldırım", .06)
            else -> mark("Yaya yolu", .04)
        }
        else -> 0.0
    }
    val surface = when (tags.optString("surface")) {
        "wood", "metal" -> mark("Ahşap / metal", .45)
        "unpaved", "gravel", "ground", "dirt", "fine_gravel" -> mark("Gevşek zemin", .25)
        "cobblestone", "sett", "stone" -> mark("Taş zemin", .28)
        "paving_stones", "concrete:plates" -> mark("Plak taş", .12)
        "concrete", "asphalt", "paved" -> mark("Sert kaplama", .04)
        else -> null
    }
    val bridge = if (tags.optString("bridge") !in listOf("", "no", "false", "0"))
        mark("Köprü / üst geçit", .50) else 0.0
    val raw = tags.optString("incline").trim().replace(',', '.')
    val slope = when {
        raw in listOf("up","down") -> .08
        raw.endsWith("°") -> raw.dropLast(1).toDoubleOrNull()?.takeIf { kotlin.math.abs(it)<90 }
            ?.let { kotlin.math.abs(kotlin.math.tan(Math.toRadians(it))) }
        else -> raw.removeSuffix("%").toDoubleOrNull()?.takeIf { it.isFinite() }?.let { kotlin.math.abs(it)/100 }
    }
    val incline = if (slope != null && slope >= .03) mark("Eğim", (slope*2).coerceAtMost(.32)) else 0.0
    val shade = tags.optString("shade")
    val shadow = when (shade) {
        "yes", "always" -> mark("Gölge", .15)
        "partial", "limited" -> mark("Kısmi gölge", .07)
        "no" -> 0.0
        else -> null
    }
    return RoadDetails((maxOf(type, surface ?: 0.0, bridge) + incline + (shadow ?: 0.0)).coerceAtMost(.9),
        labels, slope != null, shadow != null, surface != null)
}

fun Path.roadSummary(): String {
    val details = streets.map { it.details }
    val labels = details.flatMap { it.labels }.distinct().toMutableList()
    if (streets.any { it.reported }) labels.add("Güncel bildirim")
    val missing = buildList {
        if (details.any { !it.slopeKnown }) add("eğim")
        if (details.any { !it.shadeKnown }) add("gölge")
        if (details.any { !it.surfaceKnown }) add("kaplama")
    }
    return listOfNotNull(labels.takeIf { it.isNotEmpty() }?.joinToString(" · "),
        missing.takeIf { it.isNotEmpty() }?.let { "Bazı kesimlerde veri eksik: " + it.joinToString() }).joinToString("\n")
}

fun parseRoads(json: JSONObject, risks: RiskSource): Network {
    check(!json.has("remark"))
    val ways = json.getJSONArray("elements")
    val edges = mutableListOf<Street>()
    for(i in 0 until ways.length()) {
        val way = ways.getJSONObject(i)
        val tags = way.optJSONObject("tags")
        val details = roadDetails(tags)
        val nodes = way.getJSONArray("nodes")
        val geom = way.getJSONArray("geometry")
        fun point(j: Int) = geom.getJSONObject(j).let { Point(it.getDouble("lat"),it.getDouble("lon"),nodes.getLong(j)) }
        for(j in 1 until nodes.length()) {
            val x = nodes.getLong(j-1)
            val y = nodes.getLong(j)
            val id = "${way.getLong("id")}:${minOf(x,y)}:${maxOf(x,y)}"
            edges.add(Street(id,point(j-1),point(j),risks.score(id), tags?.optString("name").orEmpty(),
                roadFactor = details.factor, details = details))
        }
    }
    return Network(edges)
}





