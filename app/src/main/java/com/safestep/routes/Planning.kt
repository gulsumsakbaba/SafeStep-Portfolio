package com.safestep.routes

// UTC epoch milliseconds. Producers choose the validity window.
data class Reading(val segmentId:String, val score:Double, val measuredAt:Long, val expiresAt:Long)
fun interface RiskFeed {
    fun read(ids:Set<String>): List<Reading>
}
fun Network.withReadings(records:List<Reading>, now:Long): Network {
    val latest = records.filter { it.measuredAt in 0..now && it.score in 0.0..1.0 }
        .groupBy { it.segmentId }.mapValues { it.value.maxBy { row -> row.measuredAt } }
    return Network(streets.map { edge ->
        edge.copy(risk=latest[edge.id]?.takeIf { it.expiresAt>now }?.score)
    })
}
val exampleA = Point(39.9062246,41.2718708,10554166004L)
val exampleB = Point(39.9057888,41.278114,2231516146L)
fun Network.example():Network {
    val icy = requireNotNull(route(exampleA,exampleB,0.0)).streets.map { it.id }.toSet()
    return Network(streets.map { it.copy(risk=if(it.id in icy) .90 else .06) })
}
// One reproducible scenario per plan. The original network is never modified.
enum class Scenario(val title:String, val note:String, val hotspot:Double, val main:Double, val other:Double) {
    CLASSIC("Örnek riskler","Başlangıca yakın yüksek riskli örnek kesim",.90,.42,.08),
    SNOW("Yoğun kar yağışı","Kar birikimi ve yavaş geçiş senaryosu",.95,.78,.56),
    NIGHT("Gece buzlanması","Gece soğuyan yol kesimleri",.94,.64,.41),
    THAW("Yağmur sonrası donma","Islak zeminde yeniden donma",1.0,.86,.68),
    SUN("Güneşli kış günü","Güneşte çözülme ve yerel buz kalıntısı",.45,.22,.12),
    REPORT("Buzlu yol bildirimi","Sanal bildirim yalnızca bu cihazda gösterilir",1.0,.29,.29)
}

fun Network.simulated(a:Point,b:Point,mode:Scenario=Scenario.CLASSIC):Network? {
    val short=options(a,b,0.0)?.short ?: return null
    val high=mutableSetOf<String>()
    val from=minOf(45.0,short.meters*.35)
    val until=from+minOf(120.0,short.meters*.35)
    var distance=0.0
    for(edge in short.streets) {
        if(distance<until && distance+edge.meters>from) high.add(edge.id)
        distance+=edge.meters
    }
    val main=short.streets.map { it.id }.toSet()
    return Network(streets.map { edge ->
        edge.copy(reported=mode==Scenario.REPORT && edge.id in high, localPenalty=0.0, risk=when(edge.id) {
            in high -> mode.hotspot
            in main -> mode.main
            else -> mode.other
        })
    })
}

data class Options(val short:Path, val balanced:Path, val explanation:String="") {
    val hasRisk = (short.streets + balanced.streets).any { it.risk!=null }
    val same = short.streets == balanced.streets
}
fun Network.options(a:Point,b:Point,sensitivity:Double):Options? {
    if(a.distance(b)<1) return null
    val (x,y)=match(a,b) ?: return null
    val short=route(x,y,0.0) ?: return null
    if(sensitivity==0.0) return Options(short,short,"Hassasiyet sıfır olduğu için mesafe öncelikli.")
    if(streets.none { it.risk!=null }) return Options(short,short,"Karşılaştırma için risk verisi yok.")
    // Ortak kesimlere geçici maliyet ekleyerek farklı koridorları ara.
    // Son sıralamada bu yapay maliyet kullanılmaz.
    val paths = mutableListOf(short)
    val used = short.streets.mapTo(hashSetOf()) { it.id }
    fun include(candidate:Path?) {
        if(candidate == null || paths.any { it.streets==candidate.streets }) return
        paths.add(candidate)
        candidate.streets.mapTo(used) { it.id }
    }
    include(route(x,y,sensitivity))
    include(route(x,y,0.0,used,.35))
    include(route(x,y,sensitivity,used,2.0))
    include(route(x,y,sensitivity,used,6.0))
    val extra = (short.meters*.25).coerceIn(100.0,350.0)
    val eligible = paths.filter { it.meters<=short.meters+extra }
    fun Path.cost() = streets.sumOf { it.cost(sensitivity) }
    val balanced = eligible.minBy { it.cost() }
    val reason = when {
        paths.size==1 -> "Aranan yol ağında farklı bir güzergâh bulunamadı."
        eligible.size==1 -> "Diğer yollar ek mesafe sınırını aştı."
        balanced==short -> "Ek yürüyüşe değecek bir risk avantajı bulunamadı."
        else -> "Dengeli rota, mesafe ve kesim riskleri birlikte değerlendirilerek seçildi."
    }
    return Options(short,balanced,"${paths.size} güzergâh incelendi · En fazla +${extra.toInt()} m. $reason")
}
fun Path.summary():String {
    val names=streets.map { it.name }.filter { it.isNotBlank() }.distinct()
    return names.take(3).joinToString(" → ")
}

val places = listOf(
    "Yakutiye Medresesi" to exampleA,
    "Çifte Minareli Medrese" to exampleB,
    "Erzurum Kalesi" to Point(39.9074659,41.2769913,10554166064L),
    "Ulu Cami" to Point(39.9059556,41.2773728,2231516148L)
)
fun inErzurum(p:Point) = p.lat in 39.888..39.922 && p.lon in 41.220..41.296

fun Path.projection(p:Point):Pair<Double,Double> {
    var nearest=Double.POSITIVE_INFINITY
    var left=meters
    var remaining=meters
    for(i in streets.indices) {
        val a=points[i]
        val b=points[i+1]
        val length=streets[i].meters
        if(length==0.0) continue
        val x=p.distance(a)
        val y=p.distance(b)
        val t=((x*x+length*length-y*y)/(2*length*length)).coerceIn(0.0,1.0)
        val d=p.distance(Point(a.lat+t*(b.lat-a.lat),a.lon+t*(b.lon-a.lon)))
        if(d<nearest) { nearest=d; remaining=left-length*t }
        left-=length
    }
    return nearest to remaining
}
fun Path.progress(p:Point,accuracy:Float,speed:Int=75):String {
    if(accuracy>40f) return "GPS doğruluğu düşük"
    val (nearest,remaining)=projection(p)
    return when {
        nearest>maxOf(30.0,accuracy.toDouble()) -> "Rota dışındasın"
        remaining<15 && points.last().distance(p)<20 -> "Hedefe yaklaştın"
        else -> "Kalan ${remaining.toInt()} m · ${kotlin.math.ceil(remaining/speed).toInt()} dk"
    }
}


class DeviationGuard {
    private var count=0
    private var retryAt=0L
    fun check(path:Path,fix:Point,accuracy:Float,now:Long):Boolean {
        if(accuracy !in 0f..25f || now<retryAt || path.projection(fix).first<=35) {
            count=0
            return false
        }
        if(++count<2) return false
        retryAt=now+20000
        count=0
        return true
    }
}
