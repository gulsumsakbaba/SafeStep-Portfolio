package com.safestep.routes

import com.safestep.app.Hazard
import com.safestep.app.RiskAtPoint
import java.time.Instant
import com.safestep.app.Point as ReportPoint

fun ReportPoint.onMap() = Point(latitude, longitude)
fun Point.forForecast() = ReportPoint(lat, lon)

// Eski veya ileri tarihli veriler rota maliyetini değiştirmemeli.
fun Hazard.active(now: Instant) = !createdAt.isAfter(now) && createdAt.plusSeconds(86400).isAfter(now)

fun RiskAtPoint.appliesTo(start: Point, now: Instant) =
    !weather.time.isAfter(now) && weather.time.plusSeconds(3600).isAfter(now) &&
        point.onMap().distance(start) <= 2000

// Bildirim uzun bir kesimin ortasında da olabilir. Uçlarla sınırlı izdüşümü kullan.
internal fun Street.near(p: Point): Boolean {
    // Erzurum ağında uzaktaki bildirimler için trigonometrik hesabı atla.
    if (p.lat < minOf(a.lat, b.lat) - 0.0003 || p.lat > maxOf(a.lat, b.lat) + 0.0003) return false
    val x = a.distance(p)
    if (x > meters + 30) return false
    if (meters == 0.0) return x <= 30
    val y = b.distance(p)
    val t = ((x*x + meters*meters - y*y) / (2*meters*meters)).coerceIn(0.0, 1.0)
    return Point(a.lat + t*(b.lat-a.lat), a.lon + t*(b.lon-a.lon)).distance(p) <= 30
}

// Her güncellemede ham ağdan başla. Silinen bildirimlerin etkisi böylece kalkar.
fun Network.withCommunityRisk(forecast: RiskAtPoint?, reports: List<Hazard>): Network {
    if (forecast == null && reports.isEmpty()) return this
    val points = reports.map { it.point.onMap() }
    val center = forecast?.point?.onMap()
    return Network(streets.map { edge ->
        val weather = if (center != null && center.distance(edge.a) <= 4000 &&
            center.distance(edge.b) <= 4000) (forecast.risk.score / 100.0).coerceIn(0.0, 1.0) else null
        val reported = points.any { edge.near(it) }
        // Hava tabanının üzerindeki boşluğu yerel risk oranında doldur.
        val reading = edge.risk ?: 0.0
        val road = if (weather != null && weather > 0) edge.roadFactor else 0.0
        // Etiketlerin etkisini soğukta artır, ölçüm ve bildirimleri koru.
        val terrain = (road * (1.0 + (weather ?: 0.0))).coerceAtMost(1.0)
        val local = if (reported) 1.0 else reading + (1 - reading) * terrain
        val score = when {
            reported -> 1.0
            weather == null -> edge.risk
            else -> (weather + (1 - weather) * local).coerceIn(0.0, 1.0)
        }
        // Hava 100'e yaklaşırken yerel farkın maliyette kaybolmasını önle.
        edge.copy(risk = score, reported = reported, localPenalty = (weather ?: 0.0) * local)
    })
}
