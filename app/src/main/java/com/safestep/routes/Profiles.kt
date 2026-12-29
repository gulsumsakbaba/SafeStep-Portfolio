package com.safestep.routes

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

enum class WalkProfile(val title:String,val speed:Int,val sensitivity:Int) {
    STANDARD("Standart",75,2), STUDENT("Öğrenci",80,1),
    SENIOR("İleri yaş",55,4), LIMITED("Hareket kısıtlılığı",40,5)
}

fun Options.comparison(speed:Int):String? {
    if(same || !hasRisk) return null
    val diff=(short.score() ?: return null)-(balanced.score() ?: return null)
    val time=balanced.minutes(speed)-short.minutes(speed)
    val duration=if(time>0) "$time dk daha uzun" else "yaklaşık aynı sürede"
    val risk=when {
        diff>0 -> "risk puanı $diff puan daha düşük"
        diff<0 -> "risk puanı ${-diff} puan daha yüksek"
        else -> "risk puanı aynı"
    }
    return "Dengeli rota en kısa yola göre $duration, $risk."
}

@Composable fun ProfileSelector(profile:WalkProfile,choose:(WalkProfile)->Unit) {
    WalkProfile.entries.chunked(2).forEach { row ->
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            row.forEach { option ->
                FilterChip(selected=profile==option,onClick={choose(option)},modifier=Modifier.weight(1f),
                    label={Text(listOf("◉ ","🎓 ","◷ ","♿ ")[option.ordinal]+option.title)})
            }
        }
    }
    Text("Tahmini hız ${profile.speed} m/dk. Profil seçimi hassasiyeti de ayarlar. Merdiven ve eğim kontrol edilmez.",color=muted)
}

@Composable fun riskColor(score:Int)=if(LocalSettings.current.night) {
    if(score>=70) Color(0xffffa9a2) else if(score>=35) Color(0xffffdc88) else Color(0xff80efcc)
} else if(score>=70) Color(0xffbe3d31) else if(score>=35) Color(0xff945609) else Color(0xff007264)

@Composable fun MapKey(sample:Boolean) {
    var open by remember { mutableStateOf(false) }
    Surface(onClick={open=true},shape=round,color=paper,shadowElevation=3.dp) {
        Text("Harita renkleri",Modifier.padding(horizontal=12.dp,vertical=14.dp),color=blue)
    }
    if(open) AlertDialog(onDismissRequest={open=false},title={Text("Harita renkleri")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(9.dp)) {
            Text("Açık mavi seçili yolu, lacivert en kısa yolu, turkuaz dengeli yolu gösterir. Dış bantlar yol kesimlerinin riskini gösterir.")
            Text("Rota kartındaki ortalama risk puanı")
            Text("●  Yeşil · 0–34   Düşük",color=riskColor(0))
            Text("◆  Turuncu · 35–69   Orta",color=riskColor(35))
            Text("▲  Kırmızı · 70–100   Yüksek",color=riskColor(70))
            Text(if(sample) "Örnek puanlar simülasyondur." else "Puan yoksa risk bilinmiyor. Renksiz yolun güvenliği doğrulanmamıştır.")
        }
    },confirmButton={TextButton({open=false}){Text("Kapat")}})
}
