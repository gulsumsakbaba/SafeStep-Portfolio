package com.safestep.app

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.catch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun Instant.localTime() = atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("dd.MM HH:mm"))

private fun Point.label() = "%.5f · %.5f".format(latitude, longitude)

// Tek dinleyici hem harita hem liste için oturuma bağlı bildirimleri sağlar.
class ReportState {
    var items by mutableStateOf<List<Hazard>?>(null)
    var failed by mutableStateOf(false)
    var retry by mutableIntStateOf(0)
}

@Composable
fun rememberReports(model: SafeStepModel): ReportState {
    val state = remember(model.email, model.profileReady) { ReportState() }
    LaunchedEffect(state, state.retry) {
        if (!model.profileReady) return@LaunchedEffect
        state.failed = false
        checkNotNull(model.reports).latest().catch {
            state.items = null
            state.failed = true
        }.collect { state.items = it }
    }
    return state
}

// Her işlem haritanın kendi alt penceresinde açılır. Kapatınca rota korunur.
@Composable
fun SafetySheet(title: String, model: SafeStepModel, close: () -> Unit, content: @Composable () -> Unit) {
    com.safestep.routes.Sheet(title, close) {
        if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        key(model.email) { content() }
    }
}

@Composable
fun LocationPanel(model: SafeStepModel, origin: Point?) {
    val permission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.any { it }) model.locate()
        else model.error = "Konum izni verilmedi. Ayarlardan izin verebilirsiniz."
    }
    Text("Seçtiğiniz konum hava tahmini için Open-Meteo’ya gönderilir.")
    if (origin != null) {
        OutlinedButton({ model.forecast(origin, manual = true) },
            enabled = !model.busy && !model.forecastLoading) {
            Text(if (model.forecastLoading) "Rota tahmini alınıyor…" else "Rota başlangıcını kullan")
        }
        model.forecastError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
    Button(onClick = {
        permission.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.ACCESS_FINE_LOCATION))
    }, enabled = !model.busy) {
        Text(if (model.point == null) "Konumumu kullan" else "Konumu yenile")
    }
    model.point?.let { Text(model.fixLabel + " · " + it.label()) }
    model.result?.let { result ->
        Text("Tahmin · " + result.point.label())
        val weather = result.weather
        val risk = result.risk
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${risk.level.label} · ${risk.score}/100", style = MaterialTheme.typography.headlineMedium)
                Text("${weather.celsius} °C   •   ${weather.rainMm} mm   •   %${weather.humidity} nem")
                Text(risk.reasons.joinToString("  ·  "))
                Text(weather.historyLabel())
                Text("Open-Meteo · ${weather.time.localTime()}", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text("Tahmini puan yol yüzeyini ölçmez. Düşük riskte de dikkatli olun.")
    }
}

@Composable
fun AccountPanel(model: SafeStepModel) {
    if (model.reports == null) {
        Text("Bu sürümde Firebase yapılandırılmadığı için hesap ve bildirimler kullanılamıyor. Harita ve hava tahminini kullanabilirsiniz.")
        return
    }
    if (model.email != null) {
        Text(model.email.orEmpty(), style = MaterialTheme.typography.titleLarge)
        if (model.profileReady) Text("Profil Firestore ile eşitlendi.")
        else Button(onClick = { model.sync() }, enabled = !model.busy) { Text("Profili eşitle") }
        OutlinedButton(onClick = model::logout, enabled = !model.busy) { Text("Çıkış yap") }
        return
    }
}

@Composable
fun ReportList(model: SafeStepModel, state: ReportState, locate: () -> Unit, show: (Point) -> Unit) {
    if (!model.profileReady) {
        AccountPanel(model)
        return
    }
    val reports = state.items
    var editing by remember { mutableStateOf<Hazard?>(null) }
    var adding by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Hazard?>(null) }
    LazyColumn(Modifier.heightIn(max = 420.dp), contentPadding = PaddingValues(4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Son 100 tehlike bildirimi", style = MaterialTheme.typography.titleLarge)
            TextButton(onClick = locate, enabled = !model.busy) {
                Text(if (model.precise) "Konumu yenile" else "Bildirim için hassas konum al")
            }
            Button(onClick = { adding = true }, enabled = model.precise && !model.busy) {
                Text("Tehlike bildir")
            }
            when {
                state.failed -> TextButton(onClick = { state.retry++ }) { Text("Liste alınamadı · Tekrar dene") }
                reports == null -> CircularProgressIndicator()
                reports.isNullOrEmpty() -> Text("Henüz bildirim yok.")
            }
        }
        items(reports.orEmpty(), key = { it.id }) { item ->
            OutlinedCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(item.description, style = MaterialTheme.typography.titleMedium)
                    TextButton({ show(item.point) }) { Text("Haritada göster · " + item.point.label()) }
                    Text(item.createdAt.localTime())
                    if (item.mine) Row {
                        TextButton(onClick = { editing = item }, enabled = !model.busy) { Text("Düzenle") }
                        TextButton(onClick = { removing = item }, enabled = !model.busy) { Text("Sil") }
                    }
                }
            }
        }
    }
    if (adding || editing != null) {
        var text by remember { mutableStateOf(editing?.description.orEmpty()) }
        val close = { adding = false; editing = null }
        AlertDialog(onDismissRequest = { if (!model.busy) close() },
            title = { Text(if (adding) "Tehlike bildir" else "Bildirimi düzenle") },
            text = {
                Column {
                    if (adding) Text("${model.point?.label()} konumu ve açıklama tüm üyelere görünür.")
                    OutlinedTextField(text, { if (it.length <= 200) text = it },
                        label = { Text("Örn. Kaldırım buzlu") }, enabled = !model.busy)
                    model.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            },
            confirmButton = {
                Button(onClick = { model.save(editing?.id, text, close) },
                    enabled = !model.busy && text.isNotBlank()) { Text(if (model.busy) "Kaydediliyor…" else "Kaydet") }
            },
            dismissButton = { TextButton(onClick = close, enabled = !model.busy) { Text("Vazgeç") } })
    }
    removing?.let { item ->
        AlertDialog(onDismissRequest = { removing = null }, title = { Text("Bildirim silinsin mi?") },
            text = { Text(item.description) },
            confirmButton = { TextButton(onClick = { model.delete(item.id); removing = null }) { Text("Sil") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Vazgeç") } })
    }
}
