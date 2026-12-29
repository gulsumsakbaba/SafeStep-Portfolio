package com.safestep.routes

import java.util.PriorityQueue
import kotlin.math.*

data class Point(val lat: Double, val lon: Double, val osmId: Long? = null) {
    fun distance(p: Point): Double {
        val r = PI / 180
        val a = sin((p.lat-lat)*r/2).pow(2) + cos(lat*r)*cos(p.lat*r)*sin((p.lon-lon)*r/2).pow(2)
        return 12742000 * asin(sqrt(a.coerceIn(0.0,1.0)))
    }
}
data class Street(val id: String, val a: Point, val b: Point, val risk: Double?, val name: String = "", val reported: Boolean = false,
    val roadFactor: Double = 0.0, val localPenalty: Double = 0.0, val details: RoadDetails = RoadDetails()) {
    val meters = a.distance(b)
    init { require(risk == null || risk in 0.0..1.0) }
}
data class Path(val points: List<Point>, val streets: List<Street>) {
    val meters = streets.sumOf { it.meters }
    val exposure = streets.sumOf { it.meters * (it.risk ?: 1.0) }
}
class Network(val streets: List<Street>) {
    private val adj = streets.flatMap { listOf(it.a to it, it.b to it) }.groupBy({it.first},{it.second})
    fun nearest(p: Point) = adj.keys.minByOrNull { p.distance(it) }?.takeIf { p.distance(it)<=100 }
    // Match both endpoints to the same connected pedestrian network.
    fun match(a: Point, b: Point): Pair<Point,Point>? {
        val seen = hashSetOf<Point>()
        var best: Pair<Point,Point>? = null
        var min = Double.POSITIVE_INFINITY
        for(root in adj.keys) {
            if(root in seen || a.distance(root)>100) continue
            val queue = ArrayDeque<Point>()
            queue.add(root)
            seen.add(root)
            var first = root
            var last = root
            while(queue.isNotEmpty()) {
                val node = queue.removeFirst()
                if(node.distance(a)<first.distance(a)) first=node
                if(node.distance(b)<last.distance(b)) last=node
                for(edge in adj.getValue(node)) {
                    val next = if(edge.a==node) edge.b else edge.a
                    if(seen.add(next)) queue.add(next)
                }
            }
            val sum = first.distance(a)+last.distance(b)
            if(first!=last && last.distance(b)<=100 && sum<min) {
                best=first to last
                min=sum
            }
        }
        return best
    }
    fun route(start: Point, end: Point, sensitivity: Double, overlap: Set<String> = emptySet(), diversity: Double = 0.0): Path? {
        require(sensitivity.isFinite() && sensitivity >= 0)
        if (start !in adj || end !in adj) return null
        val queue = PriorityQueue<Pair<Point,Double>>(compareBy { it.second })
        val dist = mutableMapOf(start to 0.0)
        val previous = mutableMapOf<Point,Street>()
        queue.add(start to 0.0)
        while(queue.isNotEmpty()) {
            val (p,cost) = queue.remove()
            if(cost != dist[p]) continue
            if(p == end) {
                val nodes = mutableListOf(end)
                val edges = mutableListOf<Street>()
                while(nodes.last()!=start) {
                    val step = previous.getValue(nodes.last())
                    edges.add(step)
                    nodes.add(if(step.a==nodes.last()) step.b else step.a)
                }
                return Path(nodes.reversed(),edges.reversed())
            }
            for(edge in adj.getValue(p)) {
                val next = if(edge.a==p) edge.b else edge.a
                val extra = if (edge.id in overlap) diversity else 0.0
                val score = cost + edge.cost(sensitivity) + edge.meters * extra
                if(score < (dist[next] ?: Double.POSITIVE_INFINITY)) {
                    dist[next] = score
                    previous[next] = edge
                    queue.add(next to score)
                }
            }
        }
        return null
    }
}



internal fun Street.cost(sensitivity: Double): Double {
    val penalty = if (reported) .5 else 0.0
    return meters * (1 + sensitivity * ((risk ?: 1.0) + localPenalty + penalty))
}
