package com.safestep.routes

import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import com.safestep.app.AuthRepository
import com.safestep.app.Hazard
import com.safestep.app.HazardRepository
import com.safestep.app.SafeStepModel
import com.safestep.app.RiskRepository
import com.safestep.app.RiskAtPoint
import com.safestep.app.Weather
import com.safestep.app.iceRisk
import java.time.Instant
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(shadows = [MapLabelPaint::class], sdk = [35], qualifiers = "w411dp-h891dp")
class NavigationTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun launcherOpensPlanner() {
        val app = ui.activity
        val launch = app.packageManager.getLaunchIntentForPackage(app.packageName)
        assertEquals(MainActivity::class.java.name, launch?.component?.className)
        enterAsGuest()
        ui.onNodeWithText("Harita").assertIsSelected()
        ui.onNodeWithText("Rotam").assertIsDisplayed()
        ui.onNodeWithText("Tercihler").assertIsDisplayed()
        ui.onNodeWithText("Konumum").assertIsDisplayed()
    }

    private fun enterAsGuest() {
        ui.onNodeWithText("Giriş yap").assertExists()
        inPanel("Misafir devam et")
        ui.onNodeWithText("Haritayı keşfet").performClick()
    }

    private fun openMap() {
        enterAsGuest()
        // Yerel Erzurum ağı arka planda çözümlendikten sonra kartlar oluşur.
        ui.waitUntil(15000) { ui.onAllNodesWithText("En kısa").fetchSemanticsNodes().isNotEmpty() }
    }

    private fun tap(label: String) = ui.onNodeWithText(label).assertIsDisplayed().performClick()
    private fun inPanel(label: String) = ui.onNodeWithText(label).performScrollTo().assertIsDisplayed().performClick()

    private val email = "user@example.org"
    private var registered: Boolean? = null

    private val requests = mutableListOf<com.safestep.app.Point>()
    private var failForecast = false
    private val weather = object : RiskRepository {
        override suspend fun current(point: com.safestep.app.Point): RiskAtPoint {
            requests.add(point)
            if (failForecast) throw java.io.IOException("Open-Meteo HTTP 503")
            val data = Weather(-6.0, 0.0, 70, Instant.now().minusSeconds(60))
            return RiskAtPoint(point, data, data.iceRisk())
        }
    }

    private fun startSession(existing: Boolean = false) {
        val auth = object : AuthRepository {
            override var email = if (existing) this@NavigationTest.email else null
            override suspend fun authenticate(email: String, password: String, register: Boolean) {
                check(password == "password")
                registered = register
                this.email = email
            }
            override suspend fun syncProfile() = Unit
            override fun logout() { email = null }
        }
        val reports = object : HazardRepository {
            override fun latest() = kotlinx.coroutines.flow.flowOf(emptyList<Hazard>())
            override suspend fun add(point: com.safestep.app.Point, description: String) = error("add")
            override suspend fun edit(id: String, description: String) = error("edit")
            override suspend fun delete(id: String) = error("delete")
        }
        val activity = ui.activity
        ui.runOnUiThread {
            val model = SafeStepModel(activity.application, auth, reports, weather)
            activity.setContent { activity.SessionContent(model) }
        }
    }

    private fun openAccount() {
        ui.onNodeWithContentDescription("Hesap menüsü").assertIsDisplayed().performClick()
    }

    private fun fillForm() {
        val fields = ui.onAllNodes(hasSetTextAction())
        fields[0].performScrollTo().performTextInput(email)
        fields[1].performScrollTo().performTextInput("password")
    }

    @Test @Config(qualifiers = "w320dp-h568dp-night")
    fun compactLoginAndPasswordVisibility() {
        ui.activity.getSharedPreferences("preferences", 0).edit().putBoolean("night", true).apply()
        startSession()
        inPanel("Hesabın yok mu? Kayıt ol")
        ui.onNodeWithText("Yeni hesap oluştur").assertExists()
        inPanel("Zaten hesabın var mı? Giriş yap")
        inPanel("Giriş yap")
        ui.onNodeWithText("Geçerli bir e-posta adresi gir.").assertExists()
        fillForm()
        ui.onNodeWithContentDescription("Şifreyi göster").performScrollTo().performClick()
        ui.onNodeWithContentDescription("Şifreyi gizle").performClick()
        inPanel("Giriş yap")
        ui.onNodeWithText("Haritayı keşfet").assertExists()
        assertEquals(false, registered)
    }

    @Test fun guestPanelOpensSharedLoginAndRegistration() {
        startSession()
        enterAsGuest()
        openAccount()
        ui.onNodeWithText("Misafir olarak kullanıyorsunuz").assertIsDisplayed()
        tap("Giriş yap")
        ui.onNodeWithText("Hoş geldin").assertExists()
        inPanel("Misafir devam et")
        openAccount()
        tap("Hesap oluştur")
        ui.onNodeWithText("Yeni hesap oluştur").assertExists()
        fillForm()
        inPanel("Hesap oluştur")
        ui.onNodeWithText(email).assertIsDisplayed()
        assertEquals(true, registered)
    }

    @Test fun restoredAccountOpensPreferencesAndSignsOut() {
        startSession(existing = true)
        ui.onNodeWithText("Giriş yap").assertDoesNotExist()
        tap("Haritayı keşfet")
        openAccount()
        ui.onNodeWithText(email).assertIsDisplayed()
        ui.onNodeWithText("Oturum açık • Profil eşitlendi").assertIsDisplayed()
        tap("Hesabım")
        ui.onNodeWithText(email).assertIsDisplayed()
        tap("Kapat")
        openAccount()
        ui.onNode(hasText("Tercihler") and hasAnyAncestor(isDialog())).performClick()
        ui.onNodeWithText("Yürüyüş tercihleri").assertIsDisplayed()
        openAccount()
        tap("Çıkış yap")
        ui.onNodeWithText("Hoş geldin").assertExists()
        ui.onNodeWithContentDescription("Hesap menüsü").assertDoesNotExist()
    }

    @Test fun routeComparisonAndArrivalPlanner() {
        openMap()
        inPanel("En kısa")
        ui.onNodeWithText("Rota analizi").assertIsDisplayed()
        tap("Kapat")
        inPanel("Dengeli")
        ui.onNodeWithText("Risk uyarısını dene").performScrollTo().assertIsDisplayed()
        tap("Kapat")
        tap("Rotam")
        inPanel("Rota analizi • Derse yetiş / Varış")
        ui.onNodeWithText("Ne zaman çıkmalıyım?").performScrollTo().assertIsDisplayed()
    }

    @Test fun placesAndFavorites() {
        openMap()
        tap("Rota planla")
        inPanel("Adres veya yer ara")
        ui.onNodeWithText("Erzurum’da ara").assertIsDisplayed()
        tap("Kapat")
        inPanel("Kampüs")
        ui.onNodeWithText("Atatürk Üniversitesi").assertIsDisplayed()
        tap("Kapat")
        inPanel("Favoriler")
        ui.onNodeWithText("Bir yerin yanındaki yıldıza dokunarak favorilere ekle.").assertIsDisplayed()
        tap("Kapat")
        inPanel("Kampüs")
        tap("Kütüphane")
        inPanel("Sonlar")
        ui.onNodeWithText("Kütüphane").assertIsDisplayed()
        tap("Geçmişi temizle")
        ui.onNodeWithText("Henüz yer seçmedin.").assertIsDisplayed()
    }

    private fun selectCampusRoute(target: String = "Mühendislik Fakültesi") {
        startSession()
        openMap()
        tap("Rota planla")
        inPanel("Kampüs")
        tap("Kütüphane")
        inPanel("Kampüs")
        assertEquals(0, requests.size)
        tap(target)
        ui.waitForIdle()
        assertEquals(listOf(campus.first().second.forForecast()), requests)
    }

    @Test fun weatherFailureAllowsRoutingAndRetry() {
        failForecast = true
        selectCampusRoute("Tıp Fakültesi")
        ui.onNodeWithText("Hava tahmini alınamadı.", substring = true).assertExists()
        inPanel("Rota bul")
        ui.waitUntil(15000) { ui.onAllNodesWithText("En kısa").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, requests.size)
        failForecast = false
        inPanel("Tahmini tekrar dene")
        ui.waitUntil(15000) { ui.onAllNodesWithText("Dengeli").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, requests.size)
        // Kayıtlı kampüs ağında kısa yol ile daha az riskli alternatif farklı.
        ui.onNodeWithText("risk puanı 1 puan daha düşük", substring = true).assertExists()
    }

    @Test fun campusRouteLeadsToWalkingControls() {
        selectCampusRoute()
        ui.onNodeWithText("Open-Meteo • Orta · 60/100", substring = true).assertExists()
        inPanel("Buzlanma riski")
        inPanel("Rota başlangıcını kullan")
        tap("Kapat")
        assertEquals(1, requests.size)
        inPanel("Rota bul")
        ui.waitUntil(15000) { ui.onAllNodesWithText("Rota detayları").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("İki seçenek aynı yolu izliyor.").assertExists()
        tap("Rota detayları")
        ui.onNodeWithText("Yürüyüşü başlat").assertIsDisplayed().assertIsEnabled()
    }

    @Test fun walkingPreferencesAndStats() {
        openMap()
        tap("Tercihler")
        inPanel("❄ Kış modu")
        ui.onNodeWithText("Kısa adımlar", substring = true).assertIsDisplayed()
        inPanel("Sesli yürüyüş asistanı")
        ui.onNodeWithText("Türkçe sesi dene").performScrollTo().assertIsDisplayed()
        inPanel("İstatistiklerim")
        ui.onNodeWithText("Yalnızca hedefe", substring = true).assertIsDisplayed()
        tap("Kapat")
        inPanel("Hesabım")
        ui.onNodeWithText("Giriş yap").assertExists()
        inPanel("Misafir devam et")
        inPanel("Haritaya dön")
        ui.onNodeWithText("Harita").assertIsSelected()
    }

    @Test fun mapActionsReturnToPlanner() {
        openMap()
        tap("Harita renkleri")
        ui.onNodeWithText("Rota kartındaki ortalama risk puanı").assertIsDisplayed()
        tap("Kapat")
        tap("SOS")
        ui.onNodeWithText("112 arama ekranını aç").assertIsDisplayed()
        tap("Kapat")
        inPanel("Buzlanma riski")
        ui.onNodeWithText("Konumumu kullan").assertIsDisplayed()
        tap("Kapat")
        ui.onNodeWithText("Bildirimler ·", substring = true).performScrollTo().performClick()
        ui.onNodeWithText("Tehlike bildirimleri").assertDoesNotExist()
        ui.onNodeWithText("Giriş yap").assertExists()
        inPanel("Misafir devam et")
        ui.onNodeWithText("Harita").assertIsSelected()
    }
}

// JVM grafiklerinde yazı yüksekliği sıfır döner. osmdroid etiketleri için yaklaşık ölçü sağla.
@org.robolectric.annotation.Implements(android.graphics.Paint::class)
class MapLabelPaint : org.robolectric.shadows.ShadowPaint() {
    @org.robolectric.annotation.Implementation
    fun ascent() = -12f

    @org.robolectric.annotation.Implementation
    fun descent() = 4f
}
