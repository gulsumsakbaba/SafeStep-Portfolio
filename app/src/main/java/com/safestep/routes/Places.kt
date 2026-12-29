package com.safestep.routes

import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import org.json.JSONArray

typealias Place = Pair<String,Point>
val campus=listOf(
    "Kütüphane" to Point(39.9010092,41.2457257,7062872839L),
    "Mühendislik Fakültesi" to Point(39.9009743,41.2432258,7062828710L),
    "Rektörlük" to Point(39.901516,41.2478848,7062899191L),
    "Tıp Fakültesi" to Point(39.8990437,41.2416988,7066077996L),
    "Öğrenci İşleri" to Point(39.8970688,41.2446484,13594780976L),
    "Edebiyat Fakültesi" to Point(39.899253,41.2459865,7066078015L),
    "İlahiyat Fakültesi" to Point(39.9000325,41.2478033,7066078025L),
    "Mediko Yemekhane" to Point(39.8976971,41.2463912,13594723583L)
)
val campusGroups by lazy { linkedMapOf(
    "Fakülteler" to campus.filter { "Fakültesi" in it.first },
    "Kütüphaneler" to listOf(campus[0],"Çalışma Salonu" to Point(39.8973731,41.2450318,13594747666L)),
    "Yemekhaneler" to listOf(campus[7],"Kız Yurtları Merkezi Yemekhane" to Point(39.894737,41.2488268,13594778549L)),
    "Yurtlar" to listOf("Kız yurtları • yemekhane çevresi" to Point(39.894737,41.2488268,13594778549L),
        "Ankara Kız Öğrenci Yurdu • kampüs dışı" to Point(39.9061011,41.2804421,2231776556L)),
    "Hastaneler" to listOf("Araştırma Hastanesi çevresi" to Point(39.8967554,41.2417014,4917430935L)),
    "Otobüs durakları" to listOf("Durak 1 • kampüs dışı, doğu" to Point(39.9063266,41.2656487),
        "Durak 2 • kampüs dışı, doğu" to Point(39.9069545,41.2655234)),
    "Girişler" to listOf("Doğu kapısı çevresi" to Point(39.9056871,41.256182,4627976649L),
        "Güneybatı kapısı çevresi" to Point(39.8950587,41.2352845,13593146012L)),
    "Spor tesisleri" to listOf("BESYO • tenis ve basketbol çevresi" to Point(39.8991157,41.255154,13595161952L)),
    "İdari" to listOf(campus[2],campus[4])
) }
val campusDirectory by lazy { (campus+campusGroups.values.flatten()).distinctBy { it.first } }
fun String.foldName()=lowercase(java.util.Locale.forLanguageTag("tr")).map {
    when(it) { 'ı'->'i';'ş'->'s';'ğ'->'g';'ü'->'u';'ö'->'o';'ç'->'c';else->it }
}.joinToString("").trim()
fun searchPlaces(list:List<Place>,query:String):List<Place> {
    val terms=query.foldName().split(" ").filter { it.isNotBlank() }
    if(terms.isEmpty()) return list
    return list.filter { item ->
        val full=(item.first+if(item in campusDirectory) " Atatürk Üniversitesi kampüs" else "").foldName()
        terms.all { it in full }
    }.sortedByDescending { it.first.foldName().startsWith(terms.first()) }
}
fun decodePlaces(raw:String):List<Place> {
    val rows=JSONArray(raw)
    return List(rows.length()) { i ->
        val row=rows.getJSONArray(i)
        row.getString(0) to Point(row.getDouble(1),row.getDouble(2),if(row.length()>3) row.getLong(3) else null)
    }
}
fun rememberPlace(list:List<Place>,p:Place)= (listOf(p)+list.filterNot { it.second==p.second }).take(10)
class PlaceBook private constructor(context:android.content.Context) {
    companion object {
        private var shared:PlaceBook?=null
        @Synchronized fun instance(context:android.content.Context)=shared ?: PlaceBook(context.applicationContext).also { shared=it }
    }
    private val prefs=context.getSharedPreferences("preferences",0)
    private val db=FavoriteDb(context)
    private val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
    var favorites by mutableStateOf(emptyList<Place>())
        private set
    var error by mutableStateOf<String?>(null)
    private val writes=Mutex()
    init { refresh {} }
    private fun refresh(change:()->Unit) {
        scope.launch { writes.withLock {
            try {
                favorites=withContext(Dispatchers.IO) { change(); db.list() }
                if(prefs.contains("favorites")) prefs.edit().remove("favorites").apply()
            } catch(e:android.database.SQLException) {
                error="Favorilere erişilemedi. Tekrar dene."
            } }
        }
    }
    fun rename(item:Place,name:String) = refresh { db.rename(item.second,name) }
    var recent by mutableStateOf(decodePlaces(prefs.getString("recent","[]")!!))
    private fun save(key:String,items:List<Place>) {
        val rows=JSONArray()
        for((name,p) in items) {
            val row=JSONArray().put(name).put(p.lat).put(p.lon)
            p.osmId?.let {row.put(it)}
            rows.put(row)
        }
        prefs.edit().putString(key,rows.toString()).apply()
    }
    fun toggle(item:Place) {
        val remove=favorites.any { it.second==item.second }
        refresh { if(remove) db.remove(item.second) else db.add(item) }
    }
    fun visit(item:Place) { recent=rememberPlace(recent,item);save("recent",recent) }
    fun clear() { recent=emptyList();save("recent",recent) }
}

@Composable fun PlacePicker(initial:Int,book:PlaceBook,all:List<Place>,close:()->Unit,pick:(Place)->Unit) {
    var tab by remember { mutableIntStateOf(initial) }
    var query by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<Place?>(null) }
    var group by remember { mutableStateOf("Hepsi") }
    val source=when(tab) { 1->campusGroups[group] ?: campusDirectory;2->book.favorites;3->book.recent;else->all }
    val hits=remember(source,query) { searchPlaces(source,query) }
    val keyboard=androidx.compose.ui.platform.LocalFocusManager.current
    androidx.compose.ui.window.Dialog(onDismissRequest=close,properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)) {
        editing?.let { item ->
            var name by remember(item) { mutableStateOf(item.first) }
            val duplicate=book.favorites.any { it.second!=item.second && it.first.foldName()==name.foldName() }
            AlertDialog(onDismissRequest={editing=null},title={Text("Favoriyi düzenle")},text={
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(name,{if(it.length<=60) name=it},singleLine=true,label={Text("Konum adı")},isError=duplicate)
                    if(duplicate) Text("Bu ad zaten kullanılıyor.",color=MaterialTheme.colorScheme.error)
                    Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        listOf("Ev","Okul","İş").forEach { tag -> AssistChip(onClick={name=tag},label={Text(tag)}) }
                    }
                }
            },confirmButton={TextButton({book.rename(item,name);editing=null;query=""},enabled=name.isNotBlank() && name.trim().length<=60 && !duplicate){Text("Kaydet")}},
              dismissButton={TextButton({editing=null}){Text("Vazgeç")}})
        }
        Surface(shape=round,color=paper,modifier=Modifier.imePadding().fillMaxWidth(.96f).fillMaxHeight(.85f)) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text(if(tab==1) "Atatürk Üniversitesi" else "Erzurum’da ara",Modifier.weight(1f),fontWeight=FontWeight.Bold,fontSize=18.sp,color=ink)
                    TextButton(close){Text("Kapat")}
                }
                OutlinedTextField(query,{query=it},singleLine=true,modifier=Modifier.fillMaxWidth(),shape=round,placeholder={Text("Cadde, sokak, kurum veya yer")})
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    listOf("Tümü","Kampüs","Favoriler","Sonlar").forEachIndexed { i,title ->
                        TextButton(onClick={keyboard.clearFocus();tab=i;query=""},contentPadding=PaddingValues(horizontal=5.dp)) {
                            Text(title,fontSize=13.sp,color=if(i==tab) blue else muted,fontWeight=if(i==tab) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
                if(tab==1) {
                    Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                        (listOf("Hepsi")+campusGroups.keys).forEach { key ->
                            FilterChip(group==key,{group=key;query="";keyboard.clearFocus()},{Text(key)})
                        }
                    }
                    Text("Yaklaşık noktalar • Giriş ve geçiş uygunluğunu yerinde kontrol et.",fontSize=12.sp,color=muted)
                }
                if(tab==3 && source.isNotEmpty()) TextButton({book.clear()}) {Text("Geçmişi temizle")}
                if(hits.isEmpty()) Text(when {
                    query.isNotEmpty()->"Eşleşme yok. Haritadan da nokta seçebilirsin."
                    tab==2->"Bir yerin yanındaki yıldıza dokunarak favorilere ekle."
                    else->"Henüz yer seçmedin."
                },color=muted)
                key(tab,query,group) {
                    LazyColumn(Modifier.weight(1f)) {
                        items(hits) { item ->
                            Row(if(tab==2) Modifier.padding(vertical=4.dp).background(frost,round).padding(horizontal=8.dp) else Modifier,verticalAlignment=Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).clickable { book.visit(item);pick(item) }.padding(vertical=12.dp)) {
                                    Text(item.first,color=ink,fontWeight=FontWeight.SemiBold)
                                    Text(if(tab==2) all.find { it.second==item.second }?.first ?: "Kayıtlı konum" else if(tab==1) "Erzurum • Kampüs ve çevresi" else "Erzurum",color=muted,fontSize=12.sp)
                                }
                                val starred=book.favorites.any { it.second==item.second }
                                if(tab==2) TextButton({editing=item}) { Text("Düzenle") }
                                IconButton({book.toggle(item)}) { Text(if(starred) "★" else "☆",fontSize=26.sp,color=if(starred) Color(0xffad6400) else blue) }
                            }
                            HorizontalDivider(color=frost)
                        }
                    }
                }
            }
        }
    }
}

