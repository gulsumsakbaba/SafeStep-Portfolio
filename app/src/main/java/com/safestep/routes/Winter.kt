package com.safestep.routes

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.geometry.Offset
import kotlin.math.*

val ink:Color @Composable get()=MaterialTheme.colorScheme.onSurface
val blue:Color @Composable get()=MaterialTheme.colorScheme.primary
val ice=Color(0xff87e6ff)
val muted:Color @Composable get()=MaterialTheme.colorScheme.onSurfaceVariant
val frost:Color @Composable get()=MaterialTheme.colorScheme.secondaryContainer
val paper:Color @Composable get()=MaterialTheme.colorScheme.surface
val round=RoundedCornerShape(17.dp)

enum class Symbol(val d:String) {
    Snow("M12 2V22 M3.34 7L20.66 17 M3.34 17L20.66 7 M9 4L12 7L15 4 M9 20L12 17L15 20 M4 11L7.7 9.5L7 5.5 M17 18.5L16.3 14.5L20 13 M4 13L7.7 14.5L7 18.5 M17 5.5L16.3 9.5L20 11"),
    Map("M2 5L9 2L15 5L22 2V19L15 22L9 19L2 22Z M9 2V19 M15 5V22"),
    Route("M5 8A3 3 0 1 0 5 2A3 3 0 1 0 5 8 M19 22A3 3 0 1 0 19 16A3 3 0 1 0 19 22 M8 5H17 Q23 5 21 10 Q20 12 17 12H7 Q1 12 3 17 Q4 19 7 19H16"),
    Tune("M3 6H9 M15 6H21 M3 18H13 M19 18H21 M12 9A3 3 0 1 0 12 3A3 3 0 1 0 12 9 M16 21A3 3 0 1 0 16 15A3 3 0 1 0 16 21"),
    Locate("M12 1V5 M12 19V23 M1 12H5 M19 12H23 M12 20A8 8 0 1 0 12 4A8 8 0 1 0 12 20 M12 14A2 2 0 1 0 12 10A2 2 0 1 0 12 14"),
    Fit("M3 9V3H9 M15 3H21V9 M21 15V21H15 M9 21H3V15"),
    Check("M4 12L10 18L20 6"),
    Arrow("M4 12H20 M13 5L20 12L13 19"),
    Walk("M14 5A2 2 0 1 0 14 1A2 2 0 1 0 14 5 M4 13L6 9L12 7L16 12H20 M12 7L10 15L15 18L16 22 M10 15L7 21H4")
}
@Composable fun Mark(symbol:Symbol,tint:Color,dp:Int=22) {
    val line=remember(symbol) { androidx.core.graphics.PathParser.createPathFromPathData(symbol.d)!!.asComposePath() }
    Canvas(Modifier.size(dp.dp)) {
        scale(size.width/24f,pivot=Offset.Zero) {
            drawPath(line,tint,style=Stroke(2f,cap=StrokeCap.Round,join=StrokeJoin.Round))
        }
    }
}
@Composable fun Summit(sample:Boolean, toggle:()->Unit) {
    Box(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(Color(0xff102749),if(LocalSettings.current.winter) Color(0xff006584) else Color(0xff103c74))))) {
        Canvas(Modifier.matchParentSize()) {
            val w=size.width; val h=size.height
            fun ridge(c:Color,vararg pts:Float) {
                val shape=androidx.compose.ui.graphics.Path().apply {
                    moveTo(0f,h)
                    for(i in pts.indices step 2) lineTo(w*pts[i],h*pts[i+1])
                    lineTo(w,h);close()
                }
                drawPath(shape,c)
            }
            ridge(Color(0xff23558a),.31f,1f,.48f,.50f,.53f,.62f,.64f,.19f,.82f,.8f,1f,.3f)
            ridge(Color(0xff4681b4),.45f,1f,.64f,.19f,.59f,.60f,.65f,.48f,.73f,.73f,.82f,.65f,1f,.94f)
            ridge(Color(0xff163e70),.25f,1f,.47f,.76f,.57f,.9f,.68f,.61f,.87f,1f)
            for(i in 1..16) drawCircle(ice.copy(alpha=.6f),if(i%3==0) 3f else 1.8f, Offset(w*(.4f+(i*31%53)*.01f),h*(i*17%61)*.01f))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp),verticalAlignment=Alignment.CenterVertically) {
            Mark(Symbol.Snow,ice,33)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("SafeStep",fontSize=21.sp,fontWeight=FontWeight.Bold,color=Color.White)
                Text(if(sample) "ERZURUM  /  DEMO" else "ERZURUM",fontSize=10.sp,color=ice,fontWeight=FontWeight.Bold,letterSpacing=1.sp)
            }
            Button(toggle,colors=ButtonDefaults.buttonColors(containerColor=paper,contentColor=ink),
                contentPadding=PaddingValues(horizontal=14.dp)) {
                Mark(Symbol.Route,blue,17);Spacer(Modifier.width(7.dp));Text(if(sample) "Rota planla" else "Örnek rota",fontSize=13.sp)
            }
        }
    }
}
fun Path.minutes(speed:Int=75)=ceil(meters/speed).toInt()
fun Path.score()=if(meters>0 && streets.all { it.risk!=null }) (100*exposure/meters).roundToInt() else null
@Composable fun RowScope.Choice(title:String,path:Path,active:Boolean,speed:Int=75,choose:()->Unit) {
    val score=path.score()
    Surface(onClick=choose,modifier=Modifier.weight(1f),shape=round,
        color=if(active) frost else paper,border=BorderStroke(if(active) 2.dp else 1.dp,if(active) blue else Color(0xffd4dfec))) {
        Column(Modifier.padding(horizontal=13.dp,vertical=11.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text(title,Modifier.weight(1f),color=if(active) blue else muted,fontWeight=FontWeight.Bold,fontSize=16.sp)
                if(active) Box(Modifier.background(blue,CircleShape).padding(3.dp)) { Mark(Symbol.Check,MaterialTheme.colorScheme.onPrimary,15) }
            }
            Text("${path.minutes(speed)} dk  ·  ${path.meters.toInt()} m",fontWeight=FontWeight.Bold,color=ink,fontSize=17.sp)
            if(score!=null) {
                val c=riskColor(score)
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(c,CircleShape));Spacer(Modifier.width(6.dp))
                    Text("${if(score>=70) "▲" else if(score>=35) "◆" else "●"} $score/100",color=c,fontSize=15.sp,fontWeight=FontWeight.Medium)
                }
            }
        }
    }
}
@Composable fun MenuBar(page:Int,onPage:(Int)->Unit) {
    NavigationBar(containerColor=paper,tonalElevation=3.dp) {
        listOf(Symbol.Map to "Harita",Symbol.Route to "Rotam",Symbol.Tune to "Tercihler").forEachIndexed { i,item ->
            NavigationBarItem(selected=page==i,onClick={onPage(i)},icon={Mark(item.first,if(page==i) blue else muted,23)},label={Text(item.second,color=if(page==i) blue else muted)})
        }
    }
}
