package com.safestep.routes

import android.content.*
import android.os.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.unit.*
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.*
import java.time.*
import kotlin.math.*

enum class Band(val title:String) {
    LOW("● Düşük"), MID("◆ Orta"), HIGH("▲ Yüksek"), UNKNOWN("? Bilinmiyor")
}
fun Street.band()=when {
    risk==null -> Band.UNKNOWN
    risk>=.70 -> Band.HIGH
    risk>=.35 -> Band.MID
    else -> Band.LOW
}
fun Path.breakdown()=Band.entries.associateWith { band -> streets.filter { it.band()==band }.sumOf { it.meters } }
fun departure(arrival:LocalTime,minutes:Int,buffer:Int)=arrival.minusMinutes((minutes+buffer).toLong())
fun WalkProfile.pace(winter:Boolean)=if(winter) speed*4/5 else speed
fun sensitivity(base:Float,winter:Boolean)=if(winter) max(4f,base+1).coerceAtMost(5f) else base

data class Danger(val index:Int,val distance:Int,val zone:String)
private const val RANGE=50
data class Guidance(val offset:Double,val left:Double,val next:Danger?,val reason:String?) {
    val alert get()=next?.takeIf { reason==null && it.distance<=RANGE }
    val hint get()=reason ?: when {
        next==null -> "İleride yüksek puanlı kesim yok."
        next.distance==0 -> "Yüksek riskli kesimdesin."
        alert!=null -> "▲ Yüksek riskli kesime ${next.distance} m"
        else -> "▲ Yüksek riskli kesime ${next.distance} m • Uyarı $RANGE m kala"
    }
}
fun Path.guidance(position:Point,accuracy:Float):Guidance {
    val (offset,left)=projection(position)
    val reason=when {
        accuracy !in 0f..25f -> "Uyarı bekliyor • GPS doğruluğu ±25 m veya daha iyi olmalı."
        offset>30 -> "Uyarı bekliyor • Rotaya uzaklığın en fazla 30 m olmalı."
        else -> null
    }
    if(reason!=null) return Guidance(offset,left,null,reason)
    var distance=left-meters
    var zone=""
    var unknown=false
    streets.forEachIndexed { i,edge ->
        if(edge.band()==Band.HIGH) {
            if(zone.isEmpty()) zone=edge.id
            if(distance+edge.meters>0.001) {
                val next=Danger(i,if(distance>RANGE+0.0001) ceil(distance).toInt() else distance.roundToInt().coerceAtLeast(0),zone)
                return Guidance(offset,left,next,null)
            }
        } else {
            zone=""
            if(edge.risk==null && distance+edge.meters>0.001) unknown=true
        }
        distance+=edge.meters
    }
    return Guidance(offset,left,null,if(unknown) "İleride eksik risk verisi var. Bilinmeyen kesimlerde uyarı verilemez." else null)
}
fun Path.ahead(position:Point,accuracy:Float)=guidance(position,accuracy).alert

@Composable fun WalkPanel(info:Guidance,accuracy:Float,speed:Int) {
    val accurate=accuracy in 0f..25f
    Column(Modifier.fillMaxWidth().background(frost,round).padding(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) {
        Text("KALAN  •  TAHMİNİ",color=muted,fontWeight=FontWeight.Bold,fontSize=13.sp)
        Text(if(accurate && info.offset<=30) "${info.left.roundToInt()} m  ·  ${ceil(info.left/speed).toInt()} dk"
            else "Konum bekleniyor",color=ink,fontWeight=FontWeight.Bold,fontSize=28.sp,lineHeight=34.sp)
        Text("GPS ±${ceil(accuracy).toInt()} m  ·  Rotaya ${ceil(info.offset).toInt()} m",color=ink,fontWeight=FontWeight.SemiBold)
        Text(info.hint,color=if(info.alert!=null) riskColor(90) else ink,fontWeight=FontWeight.SemiBold)
    }
}

class WalkSession(val started:Long,val balanced:Boolean) {
    private var last:Point?=null
    var meters=0.0
        private set
    var complete=false
    val warned=mutableSetOf<String>()
    fun update(p:Point,accuracy:Float,path:Path):Boolean {
        if(complete || accuracy !in 0f..25f) return false
        val prev=last
        val delta=prev?.distance(p) ?: 0.0
        if(prev==null || delta>=max(3f,accuracy/2)) {
            if(delta<=80) meters+=delta
            last=p
        }
        val (offset,left)=path.projection(p)
        complete=meters>=8 && offset<20 && left<15 && path.points.last().distance(p)<20
        return complete
    }
}

class WalkDb(context:Context):android.database.sqlite.SQLiteOpenHelper(context,"walks.db",null,1) {
    override fun onCreate(db:android.database.sqlite.SQLiteDatabase) {
        db.execSQL("CREATE TABLE walks (meters REAL, seconds INTEGER, balanced INTEGER)")
    }
    override fun onUpgrade(db:android.database.sqlite.SQLiteDatabase,oldVersion:Int,newVersion:Int)=Unit
    fun finish(session:WalkSession,now:Long) {
        if(session.complete) writableDatabase.execSQL("INSERT INTO walks VALUES(?,?,?)",
            arrayOf<Any>(session.meters,(now-session.started)/1000,if(session.balanced) 1 else 0))
    }
    fun clear()=writableDatabase.delete("walks",null,null)
    fun totals()=readableDatabase.rawQuery("SELECT COUNT(*),SUM(meters),SUM(seconds),SUM(balanced) FROM walks",null).use {
        it.moveToFirst()
        listOf(it.getInt(0),it.getDouble(1).roundToInt(),it.getInt(2),it.getInt(3))
    }
}

@Composable fun Stats(close:()->Unit) {
    val app=LocalContext.current.applicationContext
    var totals by remember { mutableStateOf<List<Int>?>(null) }
    var confirm by remember { mutableStateOf(false) }
    var erase by remember { mutableStateOf(false) }
    LaunchedEffect(erase) {
        totals=withContext(Dispatchers.IO) { WalkDb(app).use { if(erase) it.clear(); it.totals() } }
    }
    Sheet("İstatistiklerim",close) {
        Text("Yalnızca hedefe ulaşılan GPS yürüyüşleri. Konum izi tutulmaz. Mesafe tahminidir.")
        totals?.let { t ->
            listOf("Yürüyüş" to t[0],"Mesafe" to "${t[1]} m","Süre" to "${t[2]/60} dk ${t[2]%60} sn",
                "Dengeli" to t[3],"En kısa" to t[0]-t[3]).forEach { (name,v) ->
                Row(Modifier.fillMaxWidth()) { Text(name,Modifier.weight(1f)); Text("$v",fontWeight=FontWeight.Bold) }
            }
            if(t[0]>0) {
                if(confirm) Text("Tüm yürüyüş istatistikleri kalıcı olarak silinsin mi?")
                OutlinedButton({if(confirm) erase=true else confirm=true}) { Text(if(confirm) "Evet, hepsini sil" else "Geçmişi sil") }
                if(confirm) TextButton({confirm=false}) { Text("Vazgeç") }
            }
        }
    }
}

@Composable fun Sheet(title:String,close:()->Unit,body:@Composable ColumnScope.()->Unit) {
    androidx.compose.ui.window.Dialog(close,properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxWidth(.94f).heightIn(max=(LocalConfiguration.current.screenHeightDp*.84f).dp),shape=round) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(title,Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=21.sp,color=ink)
                    TextButton(close){Text("Kapat")}
                }
                body()
            }
        }
    }
}

@Composable fun Analysis(path:Path,title:String,profile:WalkProfile,winter:Boolean,sample:Boolean,weatherScore:Int?,reportCount:Int?,reason:String,scenarioName:String,simulate:()->Unit,close:()->Unit) {
    val context=LocalContext.current
    val time=path.minutes(profile.pace(winter))
    val extra=time-path.minutes(profile.speed)
    val data=remember(path){path.breakdown()}
    var arrival by remember { mutableStateOf<LocalTime?>(null) }
    var lesson by remember { mutableStateOf(false) }
    Sheet("Rota analizi",close) {
        Text(title,fontWeight=FontWeight.Bold,color=blue)
        if(sample) Text("DEMO • Örnek puanlar · $scenarioName")
        else {
            Text("Hava riski · "+(weatherScore?.let { "$it/100" } ?: "Veri yok"))
            Text("Rotaya yakın bildirim · "+(reportCount?.toString() ?: "Veri yok"))
        }
        val scores=remember(path){path.streets.mapNotNull { it.risk }}
        if(scores.isNotEmpty()) {
            Text("Kesim puanları · %.1f–%.1f / 100".format(scores.min()*100,scores.max()*100),fontWeight=FontWeight.Bold)
            Text("Yüzdeler yol uzunluğunun payıdır. Puanlar buzlanma olasılığı değildir.")
        }
        if(reason.isNotBlank()) Text(reason)
        if(!sample && data.getValue(Band.UNKNOWN)>0) Text("Bilinmeyen kesimlerde risk ölçümü yok.")
        if (!sample) remember(path) { path.roadSummary() }.takeIf { it.isNotBlank() }?.let { Text(it) }
        if (!sample && path.streets.any { it.reported }) {
            val affected = path.streets.filter { it.reported }.sumOf { it.meters }.roundToInt()
            Text("Son 24 saatte bildirilen tehlikelere 30 m yakın kesimler ($affected m) yüksek riskli sayıldı.")
        }
        data.forEach { (band,length) ->
            val percent=if(path.meters>0) (length/path.meters).toFloat() else 0f
            var shown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit){shown=true}
            val amount by androidx.compose.animation.core.animateFloatAsState(if(shown) percent else 0f,label="Pay")
            val color=when(band) { Band.UNKNOWN->muted; Band.LOW->riskColor(0); Band.MID->riskColor(35); Band.HIGH->riskColor(70) }
            Text("${band.title}   %${"%.1f".format(percent*100)}   ·   ${length.roundToInt()} m",color=color)
            LinearProgressIndicator(progress={amount},modifier=Modifier.fillMaxWidth().height(7.dp),color=color,trackColor=frost)
        }
        Text("${path.meters.roundToInt()} m   ·   $time dk   ·   Kış payı +$extra dk",fontWeight=FontWeight.Bold)
        if(sample) OutlinedButton(simulate) { Text("Risk uyarısını dene") }
        HorizontalDivider()
        Text("Ne zaman çıkmalıyım?",fontWeight=FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            listOf("Varış planla","Derse yetiş").forEachIndexed { i,label ->
                TextButton({
                    val now=LocalTime.now().plusHours(1)
                    android.app.TimePickerDialog(context,{_,h,m->lesson=i==1;arrival=LocalTime.of(h,m)},now.hour,now.minute,true).show()
                }){ Text(label) }
            }
        }
        arrival?.let {
            val buffer=if(lesson) 5 else 0
            val start=departure(it,time,buffer)
            Text("${if(lesson) "Ders" else "Varış"} $it · Hazırlık $buffer dk")
            Text("Çıkış $start${if(start>it) " (önceki gün)" else ""}",fontSize=22.sp,fontWeight=FontWeight.Bold,color=blue)
            Text("Kış payı yürüyüş süresine dahil. Bina girişine kadar ek süre gerekebilir.")
        }
    }
}
