package com.safestep.app

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager.PERMISSION_GRANTED
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.gms.location.*
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.*
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import java.time.Instant

// Oturum ve konum istekleri ekran döndüğünde yeniden başlatılmaz.
class SafeStepModel internal constructor(
    application: Application,
    private val accounts: AuthRepository?,
    val reports: HazardRepository?,
    private val weather: RiskRepository = OpenMeteo()
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, FirebaseApp.initializeApp(application))

    private constructor(application: Application, firebase: FirebaseApp?) : this(
        application,
        firebase?.let { Accounts(FirebaseAuth.getInstance(it), FirebaseFirestore.getInstance(it)) },
        firebase?.let { FirestoreHazards(FirebaseFirestore.getInstance(it), FirebaseAuth.getInstance(it)) }
    )

    // Misafir seçimi yalnızca bu uygulama oturumu boyunca geçerlidir.
    var guest by mutableStateOf(false)
        private set
    val canLogin get() = accounts != null
    val showPlanner get() = guest || email != null

    fun continueAsGuest() {
        if (email != null) return
        error = null
        guest = true
    }

    var email by mutableStateOf(accounts?.email)
        private set
    var profileReady by mutableStateOf(false)
        private set
    var result by mutableStateOf<RiskAtPoint?>(null)
        private set
    var point by mutableStateOf<Point?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var fixLabel by mutableStateOf("")
        private set
    var precise by mutableStateOf(false)
        private set
    private var locatedAt = Instant.EPOCH

    init {
        if (email != null) sync()
    }

    private fun perform(message: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                withTimeout(30000) { block() }
            } catch (_: TimeoutCancellationException) {
                error = "Süre doldu. Bağlantıyı ve işlem sonucunu kontrol edin."
            } catch (e: CancellationException) {
                throw e
            } catch (_: FirebaseAuthUserCollisionException) {
                error = "Bu e-posta zaten kayıtlı."
            } catch (_: FirebaseAuthWeakPasswordException) {
                error = "Daha güçlü bir şifre seçin."
            } catch (_: FirebaseAuthInvalidCredentialsException) {
                error = "E-posta veya şifre hatalı."
            } catch (_: Exception) {
                error = message
            } finally {
                busy = false
            }
        }
    }

    fun login(address: String, password: String, register: Boolean) =
        perform("Oturum açılamadı. Hesap bilgilerini ve interneti kontrol edin.") {
            val account = checkNotNull(accounts)
            account.authenticate(address, password, register)
            email = checkNotNull(account.email)
            guest = false
            syncAccount(account)
        }

    private suspend fun syncAccount(account: AuthRepository) {
        try {
            account.syncProfile()
            profileReady = true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "Profil kaydedilemedi. Firestore erişimini kontrol edin."
        }
    }

    fun sync() = perform("Profil alınamadı.") { syncAccount(checkNotNull(accounts)) }

    fun logout() {
        accounts?.logout()
        guest = false
        email = null
        profileReady = false
        precise = false
        point = null
        result = null
        error = null
    }

    // GPS sorguları rota başlangıcının tahminini değiştirmez.
    var routeForecast by mutableStateOf<RiskAtPoint?>(null)
        private set
    var forecastLoading by mutableStateOf(false)
        private set
    var forecastError by mutableStateOf<String?>(null)
        private set
    private var requestedOrigin: Point? = null
    private var forecastJob: Job? = null

    fun forecast(origin: Point, manual: Boolean = false) {
        val now = Instant.now()
        if (manual) error = null
        val cached = routeForecast
        if (cached?.point == origin && cached.weather.time.plusSeconds(3600).isAfter(now)) {
            if (manual) result = cached
            return
        }
        if (requestedOrigin == origin && forecastLoading) return
        forecastJob?.cancel()
        requestedOrigin = origin
        routeForecast = null
        forecastError = null
        forecastLoading = true
        if (manual) result = null
        forecastJob = viewModelScope.launch {
            try {
                val data = weather.current(origin)
                ensureActive()
                val time = data.weather.time
                check(!time.isAfter(Instant.now()) && time.plusSeconds(3600).isAfter(Instant.now())) {
                    "Open-Meteo tahmini güncel değil"
                }
                routeForecast = data
                if (manual) result = data
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ensureActive()
                android.util.Log.e("SafeStepWeather", "Rota tahmini alınamadı", e)
                forecastError = "Hava tahmini alınamadı. Bağlantınızı kontrol edin."
            } finally {
                if (isActive) forecastLoading = false
            }
        }
    }

    fun locate() = perform("Konum alınamadı. Konum hizmetlerini ve izinleri kontrol edin.") {
        val app = getApplication<Application>()
        precise = false
        point = null
        result = null
        val fine = app.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PERMISSION_GRANTED
        check(fine || app.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PERMISSION_GRANTED)
        val location = checkNotNull(findPosition(app))
        fixLabel = location.description()
        val here = Point(location.latitude, location.longitude)
        point = here
        locatedAt = Instant.now().minusMillis(location.ageMs())
        precise = fine && location.usable(false)
        // Hava servisi kesilse bile kullanıcı tehlike bildirebilir.
        try {
            result = weather.current(here)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.e("SafeStepWeather", "Konum tahmini alınamadı", e)
            error = "Hava verisi alınamadı. Konumu yenileyerek tekrar deneyin."
        }
    }

    fun save(id: String?, text: String, done: () -> Unit) =
        perform("Bildirim kaydedilemedi. Bağlantıyı ve yetkinizi kontrol edin.") {
            check(profileReady && email != null)
            val repo = checkNotNull(reports)
            if (id != null) repo.edit(id, text)
            else {
                if (!precise || locatedAt.plusSeconds(120).isBefore(Instant.now())) {
                    error = "Bildirim için hassas konumunuzu yenileyin."
                    return@perform
                }
                repo.add(checkNotNull(point), text)
            }
            done()
        }

    fun delete(id: String) = perform("Bildirim silinemedi. Tekrar deneyin.") {
        check(profileReady && email != null)
        checkNotNull(reports).delete(id)
    }
}
