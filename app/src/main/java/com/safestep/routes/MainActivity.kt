package com.safestep.routes

import android.Manifest.permission.*
import android.location.*
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Person
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.*
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.*
import java.io.File
import androidx.activity.viewModels
import com.safestep.app.findPosition
import com.safestep.app.description
import com.safestep.app.ageMs
import com.safestep.app.historyLabel
import com.safestep.app.SafeStepModel
import com.safestep.app.SafetySheet
import com.safestep.app.LocationPanel
import com.safestep.app.ReportList
import com.safestep.app.AccountPanel
import com.safestep.app.LoginScreen
import com.safestep.app.rememberReports
import java.time.Instant

class PlanState: androidx.lifecycle.ViewModel() {
    var sample by mutableStateOf(true)
    var start by mutableStateOf<Point?>(exampleA)
    var end by mutableStateOf<Point?>(exampleB)
    var network by mutableStateOf<Network?>(null)
    var cached by mutableStateOf(false)
    var smart by mutableStateOf(true)
}

class MainActivity: ComponentActivity() {
    private val safety by viewModels<SafeStepModel>()
    private val plan by lazy { androidx.lifecycle.ViewModelProvider(this)[PlanState::class.java] }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if(android.os.Build.VERSION.SDK_INT>=29) window.decorView.isForceDarkAllowed=false
        Configuration.getInstance().apply {
            userAgentValue = "SafeStep/0.1 ($packageName)"
            osmdroidBasePath = File(cacheDir,"osm")
            osmdroidTileCache = File(osmdroidBasePath,"tiles")
        }
        androidx.core.view.WindowCompat.getInsetsController(window,window.decorView).isAppearanceLightStatusBars=false
        setContent { SessionContent(safety) }
    }

    @Composable
    internal fun SessionContent(model: SafeStepModel) {
        StepTheme {
            if (model.showPlanner) Planner(plan, model)
            else LoginScreen(model)
        }
    }
}

fun Point.geo() = GeoPoint(lat,lon)


@Composable
fun Planner(plan:PlanState, safety: SafeStepModel, feed:RiskFeed = RiskFeed { emptyList() }) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val map = remember { MapView(context).apply {
        setMultiTouchControls(true)
        zoomController.setVisibility(org.osmdroid.views.CustomZoomButtonsController.Visibility.NEVER)
        controller.setZoom(15.8)
        controller.setCenter(Point(39.9063,41.275).geo())
    } }
    var sample by plan::sample
    val settings=LocalSettings.current
    var simulation by settings::simulation
    var mode by remember { mutableStateOf(Scenario.entries.find { it.name==settings.prefs.getString("scenario",null) } ?: Scenario.CLASSIC) }
    var showScenario by remember { mutableStateOf(false) }
    val testing=simulation && !sample
    val simulatedRisk=sample || testing
    var start by plan::start
    var end by plan::end
    var network by plan::network
    var smart by plan::smart
    val prefs=remember { context.getSharedPreferences("preferences",0) }
    var base by remember { mutableFloatStateOf(prefs.getFloat("sensitivity",2f)) }
    val winter=settings.winter
    val value=sensitivity(base,winter)
    val app=context.applicationContext
    val voice=remember(settings.voice) { if(settings.voice) Speech(app) else null }
    DisposableEffect(voice){ onDispose { voice?.close() } }
    var overlay by remember { mutableStateOf("") }
    var demoEdge by remember { mutableStateOf<Street?>(null) }
    var status by remember { mutableStateOf("") }
    var job by remember { mutableStateOf<Job?>(null) }
    var busy by remember { mutableStateOf(false) }
    val manager = remember { context.getSystemService(LocationManager::class.java) }
    var locating by remember { mutableStateOf(false) }
    var retryLocation by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(0) }
    val book=remember { PlaceBook.instance(context.applicationContext) }
    var profile by remember { mutableStateOf(WalkProfile.entries.find { it.name==prefs.getString("profile","") } ?: WalkProfile.STANDARD) }
    val pace=profile.pace(winter)
    fun tune(level:Float) {
        base=level
        smart=true
        prefs.edit().putString("profile",profile.name).putFloat("sensitivity",level).apply()
    }
    LaunchedEffect(book.error) { book.error?.let { android.widget.Toast.makeText(context,it,android.widget.Toast.LENGTH_LONG).show(); book.error=null } }
    val directory=remember { (places+campusDirectory+decodePlaces(context.assets.open("adresler.json").bufferedReader().use { it.readText() })).distinctBy { it.first.foldName() } }
    var picker by remember { mutableIntStateOf(-1) }
    fun label(point:Point?)=(book.favorites+directory).find { it.second==point }?.first
    var tick by remember { mutableIntStateOf(0) }
    var tracking by remember { mutableStateOf(false) }
    var here by remember { mutableStateOf<Point?>(null) }
    var accuracy by remember { mutableFloatStateOf(0f) }
    fun reset() {
        page=0; picker=-1; tracking=false; here=null
        job?.cancel()
        locating=false
        retryLocation=false
        busy=false
        plan.cached=false
        network=null
        status=""
    }
    fun locate() {
        reset()
        sample=false
        start=null
        end=null
        locating=true
        status="Konum aranıyor…"
        job=scope.launch {
            try {
                val fix=findPosition(app)
                ensureActive()
                if (fix == null) {
                    status="Konum alınamadı. Konumu ve hassas konum iznini kontrol et veya haritadan seç."
                    retryLocation=true
                } else {
                    val p=Point(fix.latitude,fix.longitude)
                    start=p
                    map.controller.setCenter(p.geo())
                    status=fix.description()+" • Hedefe dokun."
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status="Konum hizmetini ve izinleri kontrol et."; retryLocation=true }
            finally { if(isActive) locating=false }
        }
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if(it.values.any { granted -> granted }) locate() else { retryLocation=true; status="İzin verilmedi. Başlangıca dokun." }
    }
    DisposableEffect(map) {
        map.onResume()
        onDispose { job?.cancel(); map.onPause(); map.onDetach() }
    }
    val saved=remember { lazy {
        val data=context.assets.open("erzurum.json").bufferedReader().use { it.readText() }
        parseRoads(org.json.JSONObject(data),RiskSource { null })
    } }
    LaunchedEffect(sample,network) {
        if(sample && network==null) {
            network=withContext(Dispatchers.Default) {
                saved.value.example()
            }
        }
    }
    val reports = rememberReports(safety)
    val now by produceState(Instant.now(), reports.items, safety.routeForecast) {
        while (true) {
            this.value = Instant.now()
            delay(60_000)
        }
    }
    val active = remember(reports.items, now) { reports.items.orEmpty().filter { it.active(now) } }
    val routeOrigin = start?.takeIf { !simulatedRisk && end != null && it != end }
    val forecast = routeOrigin?.let { origin ->
        safety.routeForecast?.takeIf { it.point == origin.forForecast() && it.appliesTo(origin, now) }
    }
    // Hedef değişse bile aynı başlangıcın güncel tahminini kullan.
    LaunchedEffect(routeOrigin, forecast == null) {
        if (routeOrigin != null && forecast == null) safety.forecast(routeOrigin.forForecast())
    }
    // Keep the same simulated roads when the GPS position changes.
    val scenario=remember(network,testing,sample,mode,simulation,forecast,if(simulatedRisk) emptyList() else active) {
        val original=network
        val a=start
        val b=end
        lazy {
            if(simulation && original!=null && a!=null && b!=null) original.simulated(a,b,mode)
            else if (!simulatedRisk) original?.withCommunityRisk(forecast, active) else original
        }
    }
    var displayed by remember(scenario) { mutableStateOf<Network?>(null) }
    var routes by remember(scenario,start,end) { mutableStateOf<Options?>(null) }
    var calculating by remember { mutableStateOf(false) }
    LaunchedEffect(scenario,start,end,value) {
        val g=network
        val a=start
        val b=end
        calculating=network!=null && a!=null && b!=null
        if (calculating && g == null) return@LaunchedEffect
        if(g!=null && a!=null && b!=null) {
            val factor=value.toDouble()
            val (active,options)=withContext(Dispatchers.Default) {
                val graph=scenario.value
                graph to graph?.options(a,b,factor)
            }
            displayed=active
            routes=options
        }
        calculating=false
    }
    val result=routes.takeIf { network!=null }
    val riskAvailable=result?.hasRisk==true
    val selected=if(smart && riskAvailable) result?.balanced else result?.short
    val trackPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if(it[ACCESS_FINE_LOCATION]==true) tracking=true
        else status="Yürüyüş takibi için hassas konum gerekli."
    }
    val lifecycle=(context as ComponentActivity).lifecycle
    DisposableEffect(lifecycle) {
        val observer=androidx.lifecycle.LifecycleEventObserver { _,event ->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                if(tracking) { tracking=false; here=null; status="Takip durdu. Yeniden başlatabilirsin." }
                if(locating) { reset(); status="Konum isteği durdu." }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if(tracking) {
        DisposableEffect(manager) {
            var expiry: Job? = null
            val cb=object:LocationListener {
                override fun onLocationChanged(l:Location) {
                    val age=l.ageMs()
                    if (age !in 0L..<15000L || !l.hasAccuracy()) return
                    expiry?.cancel()
                    expiry=scope.launch {
                        delay(15000L-age)
                        here=null
                        status="GPS sinyali bekleniyor…"
                    }
                    here=Point(l.latitude,l.longitude); accuracy=if(l.hasAccuracy()) l.accuracy else 999f; tick++
                    if(status=="GPS sinyali bekleniyor…" || status=="GPS kapalı.") status=""
                }
                override fun onProviderEnabled(provider:String) {}
                override fun onProviderDisabled(provider:String) { here=null; status="GPS kapalı." }
                override fun onStatusChanged(provider:String?,status:Int,extras:Bundle?) {}
            }
            try {
                if(manager.isProviderEnabled("gps")) {
                    status="GPS sinyali bekleniyor…"
                    manager.requestLocationUpdates("gps",2000L,0f,cb)
                } else { status="GPS kapalı."; tracking=false }
            } catch(e:Exception) { status="Konuma erişilemedi."; tracking=false }
            onDispose { expiry?.cancel(); manager.removeUpdates(cb) }
        }
    }
    val walk=remember(tracking) { WalkSession(android.os.SystemClock.elapsedRealtime(),smart && riskAvailable) }
    LaunchedEffect(tracking) { if(tracking) voice?.say(if(testing) "Simülasyon başladı. Buzlanma puanları örnektir." else "Yürüyüşünüz başladı.") }
    val guidance=remember(tracking,here,selected,accuracy) { if(tracking) here?.let { selected?.guidance(it,accuracy) } else null }
    val danger=guidance?.alert
    LaunchedEffect(danger?.zone,tracking) {
        if(danger!=null && walk.warned.add(danger.zone)) {
            vibrate(context)
            voice?.say(if(testing) "Simülasyon. Örnek yüksek riskli yol kesimi." else "Yüksek riskli yol kesimine dikkat.")
        }
    }
    val guard=remember(tracking) { DeviationGuard() }
    LaunchedEffect(tick,tracking,selected) {
        val p=here ?: return@LaunchedEffect
        val dst=end ?: return@LaunchedEffect
        val g=displayed ?: return@LaunchedEffect
        val path=selected ?: return@LaunchedEffect
        if(!tracking) return@LaunchedEffect
        if(walk.update(p,accuracy,path)) {
            val now=android.os.SystemClock.elapsedRealtime()
            voice?.say("Hedefinize yaklaştınız.")
            tracking=false
            here=null
            page=0
            status="Hedefe ulaştın • Yürüyüş tamamlandı."
            if(testing) {
                status="Simülasyon tamamlandı • İstatistiklere eklenmedi."
                return@LaunchedEffect
            }
            scope.launch {
                try { withContext(Dispatchers.IO) { WalkDb(app).use { it.finish(walk,now) } } }
                catch(e:android.database.SQLException) { status="Yürüyüş kaydedilemedi." }
            }
            return@LaunchedEffect
        }
        if(!guard.check(path,p,accuracy,android.os.SystemClock.elapsedRealtime())) return@LaunchedEffect
        voice?.say("Rotadan ayrıldınız, yeni rota hesaplanıyor.")
        status="Yeni yol hesaplanıyor…"
        val revised=withContext(Dispatchers.Default) { g.options(p,dst,value.toDouble()) }
        if(revised==null || revised.short.points.first().distance(p)>40) {
            status="Yakında bağlantılı yol yok. Mevcut rota korunuyor."
        } else {
            start=p
            status="Rota konumuna göre yenilendi."
        }
    }
    androidx.activity.compose.BackHandler(enabled=page!=0 || tracking) {
        tracking=false; here=null; page=0; status=""
    }
    fun fit() {
        val points=(result?.takeIf { network!=null }?.let { it.short.points+it.balanced.points }.orEmpty()+listOfNotNull(start,end))
        if(points.size<2) return
        val box=org.osmdroid.util.BoundingBox.fromGeoPoints(points.map { it.geo() })
        map.post { if(map.width>0 && map.height>0) map.zoomToBoundingBox(box,false,
            minOf((36*context.resources.displayMetrics.density).toInt(),map.height/5,map.width/5),19.0,null) }
    }
    LaunchedEffect(result?.short, sample,page) {
        if(result!=null && page!=2) { delay(180); fit() }
    }
    val tap = rememberUpdatedState<(Point)->Unit> { p ->
        if(tracking) return@rememberUpdatedState
        reset()
        if(sample || end!=null || start==null) { start=p; end=null } else end=p
        sample=false
    }
    val focus=androidx.compose.ui.platform.LocalFocusManager.current
    if(picker>=0) PlacePicker(picker,book,directory,{picker=-1}) { (name,point) ->
        tap.value(point)
        map.controller.setCenter(point.geo())
        if(end!=null && start!=end) fit()
        status=if(end==null) "A • $name" else "B • $name"
    }
    LaunchedEffect(demoEdge) { if(demoEdge!=null){delay(6500);demoEdge=null} }
    LaunchedEffect(selected,sample) { demoEdge=null }
    if(!settings.introduced) Sheet("SafeStep • Erzurum",{settings.introduced=true}) {
        Text("Haritadan iki nokta seç veya Kampüs’te bir fakülte ara. Rota kartlarına dokunarak risk dağılımını ve çıkış saatini incele.")
        Text("Başlangıçtaki puanlar simülasyondur. Gerçek veri yoksa yalnızca mesafe hesaplanır.")
        Setting("❄ Kış modu",winter){settings.winter=it}
        Button({settings.introduced=true},Modifier.fillMaxWidth()){Text("Haritayı keşfet")}
    }
    fun openProtectedPanel(panel: String) {
        if (safety.guest) safety.error = null
        overlay = panel
    }

    // Giriş sırasında harita ve yürüyüş durumunu koru.
    if (safety.guest && (overlay == "account" || overlay == "hazards" || overlay == "register")) {
        fun returnToMap() {
            safety.error = null
            overlay = ""
        }
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { if (!safety.busy) returnToMap() },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            LoginScreen(safety, startInRegistration = overlay == "register", onGuest = ::returnToMap)
        }
    } else when(overlay) {
        "risk" -> SafetySheet("Buzlanma riski", safety, { overlay = "" }) {
            LocationPanel(safety, if (sample) null else start?.forForecast())
        }
        "quickAccount" -> Sheet("Hesap", { overlay = "" }) {
            val action = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            if (safety.guest) {
                Text("Misafir olarak kullanıyorsunuz")
                Button({ openProtectedPanel("account") }, action) { Text("Giriş yap") }
                OutlinedButton({ openProtectedPanel("register") }, action) { Text("Hesap oluştur") }
            } else {
                Text(safety.email.orEmpty(), fontWeight = FontWeight.SemiBold)
                Text(when {
                    safety.profileReady -> "Oturum açık • Profil eşitlendi"
                    safety.busy -> "Oturum açık • Profil eşitleniyor"
                    else -> "Oturum açık • Profil eşitlenemedi"
                })
                Button({ openProtectedPanel("account") }, action) { Text("Hesabım") }
                OutlinedButton({ overlay = ""; page = 2 }, action) { Text("Tercihler") }
                TextButton(safety::logout, action, enabled = !safety.busy) {
                    Text("Çıkış yap", color = MaterialTheme.colorScheme.error)
                }
            }
        }
        "account", "register" -> SafetySheet("Hesabım", safety, { overlay = "" }) {
            AccountPanel(safety)
        }
        "hazards" -> SafetySheet("Tehlike bildirimleri", safety, { overlay = "" }) {
            ReportList(safety, reports, locate = { overlay = "risk" }) { point ->
                overlay = ""
                map.controller.setZoom(18.0)
                map.controller.animateTo(point.onMap().geo())
            }
        }
        "help"->Help(prefs){overlay=""}
        "stats"->Stats{overlay=""}
        "report"->if(selected!=null) Analysis(selected,
            if(sample) "Yakutiye Medresesi → Çifte Minareli Medrese" else "${label(start) ?: "Başlangıç"} → ${label(end) ?: "Hedef"}",
            profile,winter,simulatedRisk,forecast?.risk?.score,
            if(simulatedRisk) null else reports.items?.let { active.count { report -> selected.streets.any { it.near(report.point.onMap()) } } },
            result?.explanation.orEmpty(),if(simulation) mode.title else "Örnek rota",{
                overlay=""
                demoEdge=selected.streets.firstOrNull { it.band()==Band.HIGH }
                    ?: result?.short?.streets?.firstOrNull { it.band()==Band.HIGH }
                vibrate(context)
                voice?.say("Örnek uyarı. Yüksek riskli bölgeye yaklaşıyorsunuz.")
            }) {overlay=""}
    }
    if(showScenario) AlertDialog(onDismissRequest={showScenario=false},
        title={Text("Simülasyon senaryosu")},
        text={Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Örnek puanlar kullanılır. Gerçek hava veya bildirim verisi değildir.")
            Scenario.entries.forEach { item ->
                TextButton(onClick={
                    mode=item
                    settings.prefs.edit().putString("scenario",item.name).apply()
                    simulation=true; smart=true; showScenario=false
                },modifier=Modifier.fillMaxWidth()) {
                    Text((if(mode==item && simulation) "✓ " else "")+item.title)
                }
            }
        }},confirmButton={TextButton({showScenario=false}){Text("Kapat")}})
    val panel=rememberScrollState()
    LaunchedEffect(page,sample,network,start,end) { focus.clearFocus(); panel.scrollTo(0) }
    Column(Modifier.fillMaxSize().background(Color(0xff102749)).statusBarsPadding().background(paper).imePadding()) {
        Summit(sample) {
            reset(); smart=true
            if(sample) { sample=false; start=null; end=null; map.controller.setZoom(16.0); map.controller.setCenter(Point(39.9063,41.275).geo()) }
            else { sample=true; start=exampleA; end=exampleB }
        }
        if(simulatedRisk) Text(
            if(sample && !simulation) "Örnek rota • Gerçek buzlanma verisi değildir"
            else "SİMÜLASYON • ${mode.title} · Örnek veri",
            Modifier.fillMaxWidth().background(Color(0xffffe7ae)).padding(horizontal=12.dp,vertical=5.dp),
            color=Color(0xff4c3100),fontWeight=FontWeight.Bold,fontSize=13.sp)
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            AndroidView(factory={map},modifier=Modifier.fillMaxSize()) { view ->
                view.overlayManager.tilesOverlay.setColorFilter(if(settings.night) TilesOverlay.INVERT_COLORS else null)
                view.overlays.clear()
                view.overlays.add(MapEventsOverlay(object: MapEventsReceiver {
                    override fun singleTapConfirmedHelper(p: GeoPoint):Boolean {
                        tap.value(Point(p.latitude,p.longitude)); return true
                    }
                    override fun longPressHelper(p:GeoPoint)=false
                }))
                fun draw(points:List<Point>,color:Int,width:Float) {
                    view.overlays.add(Polyline(view).apply {
                        setPoints(points.map { it.geo() })
                        outlinePaint.strokeCap=android.graphics.Paint.Cap.ROUND
                        outlinePaint.strokeJoin=android.graphics.Paint.Join.ROUND
                        outlinePaint.color=color
                        outlinePaint.strokeWidth=width*context.resources.displayMetrics.density
                        setOnClickListener { _,_,_ -> false }
                    })
                }
                if (simulatedRisk) displayed?.streets?.filter { (it.risk ?: 0.0)>=0.7 }?.forEach {
                    draw(listOf(it.a,it.b),if(winter || settings.contrast) 0xdaef3522.toInt() else 0x99ef553c.toInt(),if(winter || settings.contrast) 19f else 13f)
                }
                fun riskBands(path: Path, width: Float) {
                    // Bitişik aynı renkleri tek çizgide birleştir.
                    var first = 0
                    while (first < path.streets.size) {
                        val band = path.streets[first].band()
                        var last = first + 1
                        while (last < path.streets.size && path.streets[last].band() == band) last++
                        val color = when (band) {
                            Band.LOW -> 0xff16834a.toInt()
                            Band.MID -> 0xffff920e.toInt()
                            Band.HIGH -> 0xffdc2929.toInt()
                            Band.UNKNOWN -> null
                        }
                        if (color != null) draw(path.points.subList(first, last + 1), color, width)
                        first = last
                    }
                }
                result?.let {
                    if (!it.same) riskBands(if (selected == it.short) it.balanced else it.short, 10f)
                    draw(it.short.points,0xff4d6298.toInt(),5f)
                    if(riskAvailable) draw(it.balanced.points,0xff569f98.toInt(),5f)
                }
                selected?.let {
                    riskBands(it, if (winter || settings.contrast) 18f else 14f)
                    draw(it.points,0xff103471.toInt(),8f)
                    draw(it.points,0xff38b5ff.toInt(),4f)
                }
                (demoEdge ?: danger?.let { selected?.streets?.getOrNull(it.index) })?.let { edge ->
                    draw(listOf(edge.a,edge.b),0xff441122.toInt(),24f)
                    draw(listOf(edge.a,edge.b),0xffffb000.toInt(),17f)
                }
                fun pin(p:Point?,label:String) {
                    if(p!=null) view.overlays.add(Marker(view).apply {
                        position=p.geo(); title=label; setAnchor(0.5f,1f)
                        textLabelBackgroundColor=if(label=="A") 0xff102749.toInt() else 0xff155ada.toInt()
                        textLabelForegroundColor=android.graphics.Color.WHITE
                        textLabelFontSize=(17*context.resources.displayMetrics.density).toInt()
                        setTextIcon(" $label ")
                    })
                }
                if (!simulatedRisk) reports.items.orEmpty().forEach { hazard ->
                    view.overlays.add(Marker(view).apply {
                        position = hazard.point.onMap().geo()
                        val current = hazard in active
                        textLabelBackgroundColor = if (current) 0xffb3261e.toInt() else 0xff596579.toInt()
                        textLabelForegroundColor = android.graphics.Color.WHITE
                        textLabelFontSize = (16 * context.resources.displayMetrics.density).toInt()
                        setTextIcon(if (current) " ! " else " • ")
                        title = if (current) "Tehlike bildirimi" else "Eski bildirim"
                        snippet = hazard.description
                    })
                }
                pin(start,"A"); pin(end,"B"); pin(here,"Ben")
                view.invalidate()
            }
            Column(Modifier.align(Alignment.TopEnd).padding(12.dp),verticalArrangement=Arrangement.spacedBy(9.dp)) {
                Surface(onClick = { overlay = "quickAccount" }, shape = CircleShape,
                    color = paper, shadowElevation = 4.dp, modifier = Modifier.size(50.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.Person, contentDescription = "Hesap menüsü", tint = blue)
                    }
                }
                Surface(onClick={
                    if(tracking) here?.let { map.controller.animateTo(it.geo()) }
                    else permission.launch(arrayOf(ACCESS_FINE_LOCATION,ACCESS_COARSE_LOCATION))
                },shape=round,color=paper,shadowElevation=4.dp) {
                    Row(Modifier.heightIn(min=50.dp).padding(horizontal=10.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                        Mark(Symbol.Locate,blue)
                        Text("Konumum",color=ink,fontWeight=FontWeight.Bold,fontSize=14.sp)
                    }
                }
                if(result!=null) Surface(onClick={fit()},shape=CircleShape,color=paper,shadowElevation=4.dp,modifier=Modifier.size(50.dp).semantics { contentDescription="Rotayı göster" }) {
                    Box(contentAlignment=Alignment.Center){ Mark(Symbol.Fit,ink) }
                }
            }
            Column(Modifier.align(Alignment.TopStart).padding(8.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                MapKey(simulatedRisk)
                Surface(onClick={overlay="help"},shape=round,color=paper,shadowElevation=3.dp) {
                    Text("SOS",Modifier.padding(horizontal=16.dp,vertical=12.dp),color=riskColor(80),fontWeight=FontWeight.Bold)
                }
            }
            if(danger!=null || demoEdge!=null) Text(
                if(demoEdge!=null) "▲ DEMO • Örnek uyarı, 50 m ileride yüksek risk"
                else if(testing) "▲ Simülasyon • Örnek yüksek risk • ${danger?.distance} m"
                else if(danger?.distance==0) "▲ Yüksek riskli kesimdesin"
                else "▲ Yüksek risk • ${danger?.distance} m ileride",
                Modifier.align(Alignment.BottomCenter).padding(bottom=24.dp).background(Color(0xff901831),round).padding(12.dp),
                color=Color.White,fontWeight=FontWeight.Bold)
            Text("© OpenStreetMap contributors", Modifier.align(androidx.compose.ui.Alignment.BottomEnd).background(paper).padding(3.dp), style=MaterialTheme.typography.labelSmall)
        }
        val maxPanel=(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * (if(page==2 || settings.large) .56f else .45f)).dp
        Column(Modifier.fillMaxWidth().animateContentSize().heightIn(max=maxPanel).verticalScroll(panel).padding(horizontal=17.dp,vertical=12.dp), verticalArrangement=Arrangement.spacedBy(9.dp)) {
            if(page==2) {
                Text("Yürüyüş tercihleri",fontWeight=FontWeight.Bold,color=ink,fontSize=21.sp)
                OutlinedButton({ openProtectedPanel("account") },Modifier.fillMaxWidth()){Text("Hesabım")}
                Setting("Simülasyon modu",simulation){simulation=it;smart=true}
                OutlinedButton({showScenario=true},Modifier.fillMaxWidth()){ Text(if(simulation) "Senaryo · ${mode.title}" else "Sunum senaryoları") }
                Text("Kendi rotanda örnek risk puanlarıyla GPS ve uyarıları dene. Gerçek ölçüm yapılmaz. Seçimin saklanır. Test yürüyüşleri kaydedilmez.",color=muted,fontSize=13.sp)
                Setting("❄ Kış modu",winter){settings.winter=it}
                if(winter) Text("Kısa adımlar at, buzlu eğimlerde alternatif yol ara. Süreye kış payı eklendi.",color=blue)
                OutlinedButton({overlay="stats"},Modifier.fillMaxWidth()){Text("İstatistiklerim")}
                Setting("Sesli yürüyüş asistanı",settings.voice){settings.voice=it}
                if(settings.voice) TextButton({voice?.say("SafeStep sesli yürüyüş asistanı açık.")}){Text("Türkçe sesi dene")}
                if(voice?.unavailable==true) Text("Türkçe ses bulunamadı.")
                Setting("Koyu tema",settings.night){settings.night=it}
                Setting("Büyük yazı",settings.large){settings.large=it}
                Setting("Yüksek kontrast",settings.contrast){settings.contrast=it}
                ProfileSelector(profile) { profile=it; tune(it.sensitivity.toFloat()) }
                Text("Buzlanma hassasiyeti   ${value.toInt()} / 5",color=blue,fontWeight=FontWeight.SemiBold)
                Slider(base,{tune(it)},valueRange=0f..5f,steps=4)
                Text(if(winter) "Temel ayar ${base.toInt()}/5. Kış modunda hassasiyet en az 4, hız $pace m/dk." else "0 en kısa yolu seçer. Değer arttıkça buzlanma puanı daha fazla önem kazanır. Seçimin bu telefonda saklanır.",color=muted,fontSize=14.sp)
                TextButton({settings.introduced=false}) { Text("Tanıtımı yeniden göster") }
                Button({page=0},Modifier.fillMaxWidth(),shape=round) { Text("Haritaya dön") }
            } else {
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                OutlinedButton({overlay="risk"}, shape=round) { Text("Buzlanma riski") }
                OutlinedButton({ openProtectedPanel("hazards") }, shape=round) { Text("Bildirimler · ${active.size}") }
            }
            if (reports.failed) Text("Bildirimler alınamadı. Bildirimler bölümünden tekrar dene.", color=muted)
            if (!sample && forecast != null) {
                Text("Open-Meteo • ${forecast.risk.level.label} · ${forecast.risk.score}/100 • ${forecast.weather.celsius} °C", color=blue)
                if (result != null && !tracking) {
                    Text(forecast.weather.historyLabel(), color=muted, fontSize=13.sp)
                    Text(forecast.risk.reasons.joinToString(" · "), color=muted, fontSize=13.sp)
                    Text("Yol türü ve yüzey etkisi tahminidir, buz ölçümü değildir.", color=muted, fontSize=13.sp)
                }
            } else if (routeOrigin != null) {
                if (safety.forecastLoading) Text("Open-Meteo • Rota tahmini alınıyor…", color = blue)
                safety.forecastError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error)
                    TextButton({ safety.forecast(routeOrigin.forForecast()) }) { Text("Tahmini tekrar dene") }
                }
            }
            if (!simulatedRisk && selected?.streets?.any { it.reported } == true) {
                Text("▲ Bu rotanın 30 m yakınında son 24 saatten tehlike bildirimi var.",color=riskColor(100))
            }
            if(winter && !tracking) Text("❄ Kış modu • Kısa adımlar at, kaygan zeminlere dikkat et.",color=blue,fontSize=13.sp)
            if(locating) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(retryLocation) OutlinedButton({ permission.launch(arrayOf(ACCESS_FINE_LOCATION,ACCESS_COARSE_LOCATION)) }) { Text("Konumu tekrar dene") }
            if(status.isNotBlank()) Text(status,color=muted)
            if(tracking) {
                if(guidance!=null) WalkPanel(guidance,accuracy,pace)
                else if(status.isBlank()) Text("GPS konumu bekleniyor…",color=ink)
            } else if(result!=null && selected!=null) {
                val origin=label(start) ?: "Başlangıç"
                val target=label(end) ?: "Hedef"
                Text(if(sample) "Yakutiye → Çifte Minareli" else "$origin → $target",fontWeight=FontWeight.Bold,fontSize=19.sp,color=ink)

                if(page==0) Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Choice("En kısa",result.short,!smart || !riskAvailable,pace) { smart=false; overlay="report" }
                    if(riskAvailable) Choice("Dengeli",result.balanced,smart,pace) { smart=true; overlay="report" }
                }
                if(simulation) {
                    Text(mode.note,color=muted,fontSize=13.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState())) {
                        OutlinedButton({showScenario=true}) { Text("Senaryo seç") }
                        TextButton({simulation=false}) { Text("Simülasyonu kapat") }
                    }
                }
                if(!riskAvailable) {
                    if (!safety.forecastLoading) Text("Buzlanma verisi yok. Yalnızca mesafe hesaplandı.",color=muted,fontSize=13.sp)
                    if(!tracking) OutlinedButton({simulation=true;smart=true}) { Text("Örnek risklerle simülasyonu aç") }
                }
                else if((result.short.streets+result.balanced.streets).any { it.risk==null }) Text("Eksik risk puanları en yüksek değerle hesaplandı.")
                else if(result.same) Text("İki seçenek aynı yolu izliyor.",color=muted)
                if(riskAvailable) Text(result.explanation,color=muted,fontSize=13.sp)
                if(!tracking) result.comparison(pace)?.let {
                    Text(it,Modifier.fillMaxWidth().background(frost,round).padding(12.dp),color=ink,fontSize=14.sp)
                }
                if(page==1 && !tracking) {
                    OutlinedButton({overlay="report"},Modifier.fillMaxWidth()){Text("Rota analizi • Derse yetiş / Varış")}
                    Text("${if(smart && riskAvailable) "Dengeli" else "En kısa"}  ·  ${selected.minutes(pace)} dk  ·  ${selected.meters.toInt()} m",color=blue,fontWeight=FontWeight.Bold)
                    if(sample) Text("Hassasiyet ${value.toInt()}/5. Mavi çizgi seçili yolu gösterir. Bu puanlar gerçek buzlanma ölçümü değildir.",color=muted)
                    else {
                        Text(if(plan.cached) "Erzurum • Kayıtlı yol ağı" else "OpenStreetMap • Yaya ağı",color=blue)
                        val da=start!!.distance(selected.points.first()).toInt()
                        val db=end!!.distance(selected.points.last()).toInt()
                        Text("Yola uzaklık A $da m · B $db m. Mesafeye dahil değil. Rota güvenlik garantisi vermez.",fontSize=13.sp,color=muted)
                    }
                    selected.summary().takeIf { it.isNotBlank() }?.let { Text(it,color=ink) }
                }

            } else if(calculating || (sample && network==null)) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if(network!=null) Text("Bağlantı bulunamadı. Yola yakın farklı noktalar seç.")
            else Text(if(start==null) "Nereden başlayacaksın?" else if(end==null) "Nereye yürüyorsun?" else "Yaya rotası",fontWeight=FontWeight.Bold,color=ink,fontSize=20.sp)
            if(!sample && !busy && (start==null || end==null)) {
                Button({picker=0},Modifier.fillMaxWidth(),shape=round) { Text("Adres veya yer ara") }
                Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    listOf("Kampüs","Favoriler","Sonlar").forEachIndexed { i,title ->
                        OutlinedButton({picker=i+1}) { Text(title) }
                    }
                }
                Text("Haritadan da bir nokta seçebilirsin.",color=muted,fontSize=13.sp)
            }
            if(!sample && !tracking && start!=null && network==null) {
                val point=end ?: start!!
                val favorite=book.favorites.find { it.second==point }
                val label=label(point) ?: String.format(java.util.Locale.US,"%.5f, %.5f",point.lat,point.lon)
                TextButton({book.toggle(label to point)}) { Text(if(favorite==null) "☆  Favorilere ekle · $label" else "★  Favorilerden çıkar · $label") }
            }
            if(!sample && start!=null && end!=null && network==null) Text(
                if(inErzurum(start!!) && inErzurum(end!!)) "Erzurum • Rota cihazda hesaplanır. Tahmin için başlangıç Open-Meteo’ya gönderilir."
                else "Kayıtlı alan dışında sorgu sınırları Overpass servisine gönderilir.",style=MaterialTheme.typography.bodySmall)
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(!sample && !tracking) Row(Modifier.horizontalScroll(rememberScrollState())) {
                val a=start; val b=end
                if(a!=null && b!=null && network==null) Button(enabled=!busy,onClick={
                    if(a.distance(b)<10) status="En az 10 m uzaklıkta hedef seç."
                    else if(a.distance(b)>2000) status="En fazla 2 km uzaklıkta hedef seç."
                    else {
                        busy=true; status="Yaya yolları alınıyor…"
                        job=scope.launch {
                            try {
                                val local=inErzurum(a) && inErzurum(b)
                                network=withContext(Dispatchers.IO) {
                                    if(local) saved.value.scored(feed) else roads(a,b,feed)
                                }
                                plan.cached=local
                                status=""
                            } catch(e:CancellationException) { throw e }
                            catch(e:Exception) {
                                status=when(e) {
                                    is java.net.SocketTimeoutException -> "Sorgu zaman aşımına uğradı. Tekrar dene."
                                    is ServiceError -> "Yol servisi yanıt vermedi (${e.code}). Biraz sonra tekrar dene."
                                    else -> "Yollar alınamadı. Bağlantını kontrol edip tekrar dene."
                                }
                            }
                            finally { if(isActive) busy=false }
                        }
                    }
                }) { Text("Rota bul") }
                if(a!=null && b!=null) TextButton(onClick={reset();start=a;end=null}) { Text("Hedefi değiştir") }
                TextButton(onClick={reset(); start=null; end=null}) { Text("Temizle") }
            }
            }
        }
        if(page!=2 && (tracking || selected!=null)) {
                Button(onClick={
                    if(tracking) { tracking=false; here=null; status=""; page=0 }
                    else if(page==0) page=1
                    else if(sample) page=2
                    else trackPermission.launch(arrayOf(ACCESS_FINE_LOCATION,ACCESS_COARSE_LOCATION))
                },modifier=Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=6.dp).heightIn(min=54.dp),shape=round) {
                    Mark(if(page==1 && sample) Symbol.Tune else Symbol.Walk,MaterialTheme.colorScheme.onPrimary,20)
                    Spacer(Modifier.width(9.dp))
                    Text(when { tracking -> "Takibi bitir"; page==0 -> "Rota detayları"; sample -> "Hassasiyeti ayarla"; else -> "Yürüyüşü başlat" },fontWeight=FontWeight.Bold,fontSize=17.sp)
                    Spacer(Modifier.weight(1f));Mark(Symbol.Arrow,MaterialTheme.colorScheme.onPrimary,19)
                }
        }
        HorizontalDivider(color=frost)
        if(!tracking) MenuBar(page) { page=it }
        else Spacer(Modifier.navigationBarsPadding())
    }
}
