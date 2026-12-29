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

import android.location.*
import android.net.Uri
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

class Speech(context:Context) {
    private var ready=false
    private var pending:String?=null
    private var engine:TextToSpeech?=null
    var unavailable by mutableStateOf(false)
    init {
        engine=TextToSpeech(context) { status ->
            ready=status==TextToSpeech.SUCCESS && (engine?.setLanguage(java.util.Locale.forLanguageTag("tr-TR")) ?: -2)>=0
            unavailable=!ready
            if(ready) pending?.let { say(it) }
        }
    }
    fun say(text:String) {
        if(!ready) pending=text
        else engine?.speak(text,TextToSpeech.QUEUE_ADD,null,text)
    }
    fun close(){ engine?.stop();engine?.shutdown();engine=null }
}
@Suppress("DEPRECATION")
fun vibrate(context:Context) {
    val v=context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    if(v?.hasVibrator()==true) v.vibrate(VibrationEffect.createWaveform(longArrayOf(0,200,120,260),-1))
}
fun mapsLink(p:Point)="https://www.google.com/maps/search/?api=1&query=${p.lat},${p.lon}"

@Composable fun Help(prefs:SharedPreferences,close:()->Unit) {
    val context=LocalContext.current
    val manager=context.getSystemService(LocationManager::class.java)
    var saved by remember { mutableStateOf(prefs.getString("contact","").orEmpty()) }
    var number by remember { mutableStateOf(saved) }
    var message by remember { mutableStateOf("") }
    var location by remember { mutableStateOf<Location?>(null) }
    var waiting by remember { mutableStateOf(false) }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if(it.values.any { granted->granted }) waiting=true else message="Konum izni verilmedi."
    }
    DisposableEffect(waiting) {
        val callback=object:LocationListener {
            override fun onLocationChanged(l:Location) {
                if(waiting && SystemClock.elapsedRealtimeNanos()-l.elapsedRealtimeNanos<30_000_000_000L) {
                    location=l;waiting=false;message=""
                }
            }
            override fun onProviderEnabled(provider:String) {}
            override fun onProviderDisabled(provider:String) {}
            override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?) {}
        }
        if(waiting) try {
            val providers=manager.getProviders(true).filter { it=="network" || it=="gps" }
            if(providers.isEmpty()) { waiting=false;message="Konum hizmetini aç." }
            providers.forEach { manager.requestLocationUpdates(it,0L,0f,callback) }
        } catch(e:SecurityException){ waiting=false;message="Konum izni gerekli." }
        onDispose { manager.removeUpdates(callback) }
    }
    LaunchedEffect(waiting) { if(waiting) { delay(20000);waiting=false;message="Konum alınamadı. Tekrar dene." } }
    LaunchedEffect(location) { if(location!=null){delay(60000);location=null;message="Konumu yenile."} }
    fun open(intent:Intent) {
        try { context.startActivity(intent) }
        catch(e:ActivityNotFoundException) { message="Uygun uygulama bulunamadı." }
    }
    fun dial(n:String)=open(Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",n,null)))
    Sheet("Acil durum",close) {
        Button({dial("112")},Modifier.fillMaxWidth(),colors=ButtonDefaults.buttonColors(containerColor=Color(0xffaf2236),contentColor=Color.White)) { Text("112 arama ekranını aç") }
        Text("Aramayı veya mesajı açılan uygulamada sen onaylarsın.")
        OutlinedTextField(number,{number=it.filter { c->c.isDigit() || c=='+' }.take(16)},label={Text("Acil durum kişisi • telefon")},singleLine=true)
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton({saved=number;prefs.edit().putString("contact",number).apply();message="Numara cihazda kaydedildi."},enabled=Regex("[+]?[0-9]{7,15}").matches(number)){Text("Kaydet")}
            if(saved.isNotEmpty()) {
                TextButton({dial(saved)}){Text("Kişiyi ara")}
                TextButton({saved="";number="";prefs.edit().remove("contact").apply()}){Text("Sil")}
            }
        }
        if(saved.isNotEmpty()) Text("Kayıtlı kişi • $saved")
        HorizontalDivider()
        OutlinedButton({location=null;message="";permission.launch(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION,android.Manifest.permission.ACCESS_COARSE_LOCATION))},enabled=!waiting){
            Text(if(waiting) "Konum aranıyor…" else "Konumumu al")
        }
        if(message.isNotBlank()) Text(message)
        location?.let { l ->
            val link=mapsLink(Point(l.latitude,l.longitude))
            Text("Tek seferlik konum • ±${l.accuracy.roundToInt()} m")
            Text(link,fontSize=13.sp)
            val text="Konumum (±${l.accuracy.roundToInt()} m) $link"
            fun send()=Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,text)
            Button({open(Intent.createChooser(send(),"Konumu paylaş"))}){ Text("Konumu paylaş") }
            OutlinedButton({open(send().setPackage("com.whatsapp"))}){Text("WhatsApp’ta aç")}
            if(saved.isNotEmpty()) TextButton({open(Intent(Intent.ACTION_SENDTO,Uri.fromParts("smsto",saved,null)).putExtra("sms_body",text))}){Text("Kişiye SMS hazırla")}
        }
    }
}

class Settings(val prefs:SharedPreferences) {
    fun flag(key:String)=object: kotlin.properties.ReadWriteProperty<Any?,Boolean> {
        var current by mutableStateOf(prefs.getBoolean(key,false))
        override fun getValue(thisRef:Any?,property:kotlin.reflect.KProperty<*>)=current
        override fun setValue(thisRef:Any?,property:kotlin.reflect.KProperty<*>,value:Boolean) {
            current=value
            prefs.edit().putBoolean(key,value).apply()
        }
    }
    var simulation by flag("simulation")
    var winter by flag("winter")
    var night by flag("night")
    var contrast by flag("contrast")
    var large by flag("large")
    var voice by flag("voice")
    var introduced by flag("introduced")
}
val LocalSettings=staticCompositionLocalOf<Settings>{error("Settings")}
@Composable fun StepTheme(content:@Composable ()->Unit) {
    val context=LocalContext.current
    val s=remember { Settings(context.getSharedPreferences("preferences",0)) }
    val density=LocalDensity.current
    val colors=if(s.night) darkColorScheme(primary=Color(0xff97daff),onPrimary=Color.Black,
        surface=if(s.contrast) Color.Black else Color(0xff0e1b30),onSurface=Color.White,
        secondaryContainer=Color(0xff163958),onSurfaceVariant=if(s.contrast) Color.White else Color(0xffccdfef))
    else lightColorScheme(primary=if(s.contrast) Color(0xff002878) else if(s.winter) Color(0xff00546d) else Color(0xff1049b5),
        surface=Color.White,onSurface=if(s.contrast) Color.Black else Color(0xff07182f),
        secondaryContainer=if(s.winter) Color(0xffd4f5ff) else Color(0xffeef5ff),
        onSurfaceVariant=if(s.contrast) Color.Black else Color(0xff304967))
    CompositionLocalProvider(LocalSettings provides s, LocalDensity provides Density(density.density,density.fontScale*if(s.large) 1.22f else 1f)) {
        MaterialTheme(colorScheme=colors) {
            CompositionLocalProvider(LocalContentColor provides colors.onSurface) { content() }
        }
    }
}
@Composable fun Setting(title:String,value:Boolean,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=48.dp).clickable {change(!value)},verticalAlignment=Alignment.CenterVertically) {
        Text(title,Modifier.weight(1f),color=ink)
        Switch(value,change)
    }
}
