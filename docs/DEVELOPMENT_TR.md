# SafeStep • Erzurum yaya rotaları

Gülsüm Akbaba’nın harita, konum ve rota modülü. Kotlin, Jetpack Compose, osmdroid ve OpenStreetMap kullanılır.

## Uygulamayı çalıştırma

Entegre uygulamanın başlatıcı adı **SafeStep Harita**, paket kimliği `com.safestep.routes`. Önceki risk uygulaması (`com.safestep.app`) aynı cihazda ayrı kalabilir. Android Studio’da **app** çalıştırma yapılandırmasında **Default Activity** seç. Yüklü entegre sürümü doğrudan açmak için:

    adb shell am start -W -n com.safestep.routes/.MainActivity

İlk tanıtımın ardından Harita, Rotam ve Tercihler görünür. Kampüs, Favoriler ve Sonlar için Rota planla’yı seç. Buzlanma riski ve Bildirimler harita ve rota panellerinde, Hesabım ise Tercihler altında açılır. Kapat düğmesi mevcut rotaya veya tercihlere döner.

`NavigationTest` gerçek MainActivity ve yerel Erzurum verileriyle Compose gezinmesini Robolectric üzerinde sınar. İlk çalıştırmada Android 15 test kitaplığı Maven Central’dan indirilir. Harita etiketi yazı ölçüleri JVM için yaklaşık değerlerle temsil edilir. Bu testler canlı GPS, ses çıkışı veya harita döşemelerinin görsel doğruluğunu ölçmez.


Android Studio’da SafeStep klasörünü aç. Gradle JDK 17, Android SDK 35 ve Build Tools 35.0.0 kullan. Minimum Android 8.0. Gradle eşitlemesinin ardından app modülünü çalıştır. Windows terminalinde aynı kurulumla doğrulama komutu aşağıdadır.

    .\gradlew.bat assembleDebug test assembleDebugAndroidTest

## Ders sunumu

1. Açılışta Erzurum’daki Yakutiye Medresesi ile Çifte Minareli Medrese yakınları arasında örnek rota görünür. Açık mavi çizgi seçili rotadır. Kırmızı bant test puanı en az 70 olan kesimleri gösterir.
2. Tercihler sekmesinde kış modunu kapat ve Standart profili seç. Ardından hassasiyeti 0 yap ve haritaya dön. İki seçenek aynı 773 m yolu izler. 2’ye getir. En kısa seçeneği 773 m ve 11 dakika, Dengeli seçeneği 905 m ve 13 dakika gösterir. Test puanları sırasıyla 90 ve 10’dur. Bunlar gözlem veya olasılık değildir. Simülasyonda en kısa yolun kenarlarına 0,90, diğerlerine 0,06 atanır. Hassasiyet cihazda saklanır.
3. Rota planla’ya dokun. Haritadan iki nokta seç veya Adres veya yer ara düğmesini kullan. Yakutiye Medresesi, Çifte Minareli Medrese, Erzurum Kalesi ve Ulu Cami kısayolları yakın yol düğümlerini gösterir. Bina girişleri doğrulanmadı.
4. Konumum, tek seferlik başlangıç noktası alır. İzin yoksa haritadan seçim yapılabilir. Hedefi değiştir başlangıcı korur. Rotayı göster tüm güzergâhı ekrana sığdırır.
5. Normal planlamada test puanları devre dışıdır. Buzlanma riski bölümünden tahmin alabilir, oturum açtıktan sonra da tehlike bildirimlerini görebilirsin.

## Hesaplama ve kapsam

Network.kt, yol düğümlerini OSM kimlikleriyle ayırır ve iki uç için aynı bağlantılı bileşende en fazla 100 m mesafedeki düğümleri arar. Mesafeler Haversine ile hesaplanır. Ağırlıklı Dijkstra her yol parçası için metre × (1 + hassasiyet × risk ağırlığı) maliyetini toplar. Risk ortalaması mesafeye göre ağırlıklıdır. Hassasiyet 0–5, standart profil dakikada 75 metre kullanır.

Seçim aralığı kuş uçuşu 10 m–2 km. Mesafe ve süre yakın yol düğümleri arasındadır. İki uçtaki yaklaşma mesafeleri ayrıca gösterilir. Normal rotada Rotam → Yürüyüşü başlat ile ön planda GPS takibi açılır. Konumu rota çizgisine yansıtarak kalan mesafeyi hesaplar. Takip uygulamadan çıkınca durur. Kavşaklarda konum belirsiz olabilir. Sesli dönüş komutları yoktur. Rota sapması takibi aşağıda açıklanır. Yolların erişilebilirliği, geçişler, güncel engeller ve güvenlik garanti edilmez.

## Harita ve veri

© OpenStreetMap katkıcıları, ODbL 1.0. https://www.openstreetmap.org/copyright

app/src/main/assets/erzurum.json, Overpass API üzerinden alınan 2.489 yol kaydını içerir. Veri zamanı 19 Aralık 2026 17.41 UTC. Kayıtlı alan 39.888–39.922 kuzey ve 41.220–41.296 doğu aralığıdır. İl genelini kapsamaz. Yol türleri ve erişim filtreleri Roads.kt içindedir. Bu alan içinde rota hesabı cihazda yapılır. Harita görselleri için internet veya önbellek gerekir. Alan dışında sorgu sınırları Overpass API’ye gönderilir. Servis gecikebilir ya da yanıt vermeyebilir. Konum geçmişi kaydedilmez.

## Nida ile entegrasyon

Planning.kt içindeki RiskFeed.read, OSM segment kimliklerini toplu olarak alır. Bir kimlik, yol kimliği ve küçükten büyüğe iki düğüm kimliğinin iki noktayla ayrılmasıyla oluşur. Örnek biçim 123:45:67. Her Reading kaydı segmentId, score (0–1), measuredAt ve expiresAt (UTC epoch milisaniye) taşır. Gelecekteki, geçersiz veya süresi dolmuş puanlar kullanılmaz. Bilinmeyen risk dengeli hesapta ihtiyatlı biçimde 1 kabul edilir. Tümü eksik olduğunda yalnızca kısa rota gösterilir.

Gerçek rotada iki uç seçildiğinde uygulama başlangıç koordinatını otomatik olarak Open-Meteo’ya gönderir. GPS izni gerekmez. Aynı başlangıç için bir saatten yeni tahmin tekrar kullanılır. **Buzlanma riski** panelinden ayrıca cihaz konumunu seçersen bu koordinat da gönderilir. Cihaz konumundan alınan tahmin rota tahminini değiştirmez. Tahmin alınamazsa yerel veriler ve bildirimler kullanılmaya devam eder.

Open-Meteo saatlik verilerinden yalnızca tahmin anından önceki üç saat kullanılır. En fazla 2 °C’de önceki yağış 8 puan ekler. Şu anda sıcaklık en fazla 0 °C ve önceki saatlerde sıfırın üzerindeyse 7 puan, ayrıca gece ve yağış varsa 5 puan daha eklenir. Toplam 100 ile sınırlıdır. Bunlar eğitim amaçlı sezgisel ağırlıklardır. Saatlik kapsam panelde gösterilir.

Harita ve hava paneli konum için Google konum hizmetini ve sistem sağlayıcılarını birlikte dener. 25 saniye içinde güncel konum alınamazsa en fazla 60 saniyelik, doğruluk değeri en fazla 75 m olan bir kayıt kullanılabilir. Konumun alındığı andaki yaşı ve belirsizliği gösterilir. Yürüyüşte 15 saniye içinde GPS yenilenmezse işaretçi ve risk uyarısı kaldırılır.

Başlangıcın 4 km çevresindeki kesimler için bölgesel hava puanı W ve yerel puan L, 0–1 aralığında birleştirilir. Kesim puanı `W + (1 − W) × L` olur. Yerel puan, varsa güncel kesim ölçümüne kalan pay oranında hava koşullarına göre ayarlanmış yol katsayısını ekler. W pozitifse bu katsayı min(1, OSM katsayısı × (1 + W)), aksi halde sıfırdır. Veri eksikliği puanı düşürmez. Bu deneysel modelin ağırlıkları saha verisiyle doğrulanmamıştır. Hava riski pozitifken yol türü, yüzey ve köprü etiketlerinin en yüksek katsayısı kullanılır. Kaldırım ve geçit bilgileri yol türünü ayrıntılandırır. Varsa eğim için en fazla 0,32 ve gölge için en fazla 0,15 eklenir. Katsayı 0,90 ile sınırlıdır. Eksik etiketler ek katsayı üretmez. Rota analizi eksik eğim, gölge ve kaplama bilgisini gösterir. Örneğin yaya yolu için 0,04, servis yolu için 0,22 ve merdiven için 0,55 kullanılır. Bunlar ölçülmüş buzlanma olasılıkları değil, uygulama varsayımlarıdır. Kartta mesafeye göre ağırlıklı ortalama gösterilir. Yeşil 35 altını, turuncu 35–69 aralığını, kırmızı 70 ve üzerini gösterir. Dengeli rota maliyetinde yerel farkları korumak için kesim puanına `W × L` eklenir. Bu ek ağırlık kart puanına girmez.

Son 100 bildirim haritada gösterilir. Kırmızı ünlem son 24 saat içindeki kaydı, gri nokta eski kaydı gösterir. Güncel bildirime 30 m içindeki kesimin yerel puanı 1, kartta kullanılan kesim puanı 100 olur. Dengeli rota maliyetinde bu kesime ayrıca 0,5 risk ağırlığı eklenir. Böylece bilinmeyen kesimlerle aynı maliyete sahip olmaz. Aynı kesimde birden fazla bildirim cezayı katlamaz. Süre ve uzaklık sınırları uygulama varsayımlarıdır. Demo ağı kendi örnek puanlarını kullanır.

### Firebase kurulumu

- Android uygulama kimliği `com.safestep.routes`. Firebase projesinde bu istemciyi kaydet. E-posta/şifre sağlayıcısını ve Firestore’u etkinleştir. Uyumlu `app/google-services.json` dosyasını yalnızca yerelde tut. Dosya yoksa harita ve tahmin çalışır, hesap ve bildirimler devre dışı kalır.
- `firebase.json` içindeki `firestore.rules` kurallarını hedef projede inceleyip yayımla. Profil e-postasını yalnızca sahibi okuyabilir. Bildirim konumu, açıklaması, zamanı ve sahip kimliği oturum açmış kullanıcılara açıktır. Yalnızca sahip açıklamayı güncelleyebilir veya kaydı silebilir.
- Tercihler → Hesabım ile kayıt ol veya giriş yap. Harita → Buzlanma riski üzerinden hassas konum alıp iki dakika içinde Bildirimler → Tehlike bildir ile kayıt ekle. Bildirim listesinden haritaya dön, düzenle veya sil. Harita ve rota aynı Firestore akışını kullanır.
- Cihaz testleri için yapılandırılmış izole bir Firebase test projesi ve oturum açılmamış cihaz kullan. `assembleDebugAndroidTest` yalnızca APK üretir. `connectedDebugAndroidTest` canlı sunucu erişimini de sınar.

## Kontroller

NetworkTest, PlanningTest, ExtrasTest, WalkTest, ProfileTest, JourneyTest, SimulationTest ve GuidanceTest toplam 53 birim testi içerir. Android 17 emülatöründe örnek rota, hassasiyet 0 ve 2, kısa ve dengeli seçim, kısayollar ile normal rota ve eksik risk mesajı doğrulandı. Ayrı Robolectric testinde sentetik Erzurum konumu başlangıca aktarıldı. Redmi Note 9 Pro üzerinde konum alma ve manuel titreşim denendi. Otomatik uyarı ve kapsama dışı servis saha testi bekliyor.



## Kampüs, yer dizini ve rota yenileme

Rota planla ekranında Kampüs, Favoriler veya Sonlar sekmesine gir. Atatürk Üniversitesi ve çevresi için yatay kaydırılabilen kategori düğmeleri vardır. Noktalar yaklaşık yol konumlarıdır. Kütüphane ile Mühendislik Fakültesi arasındaki kısa yol emülatörde 464 m çıktı.

Adresler için OpenStreetMap API verileri Erzurum merkez ve kampüs çevresindeki iki dikdörtgenden alındı. adresler.json içindeki 479 kayıt ODbL kapsamında OpenStreetMap katkıcılarına aittir. Konumlar yaklaşık merkezlerdir. Aynı adlı yerler tek kayıt halinde gösterilir. Tüm kapı numaralarını kapsamaz. Türkçe karakter kullanmadan arayabilirsin. Favoriler ve listeden seçilen son 10 yer cihazdaki uygulama verilerine kaydedilir. GPS izi kaydedilmez. Sonlar sekmesi geçmişi temizler.

Takipte art arda iki GPS ölçümü en fazla 25 m belirsizlikle mevcut rotadan 35 m üzerinde sapma gösterdiğinde, eldeki ağdan aynı hedefe yeni yol hesaplanır. İlk yol düğümü 40 m içinde değilse eski rota korunur. En sık 20 saniyede bir yenilenir. Gerçek telefonda değerlendirilmelidir.

Ek kontrollerde sanal Android ortamında internet bağlantısı ve konum izni yokken örnek ağın yüklenmesi ile yedi kampüs bağlantısı doğrulandı. Çevrimdışı harita görselleri garanti edilmez.


## Kişisel yürüyüş ayarları ve favoriler

Tercihler ekranı dört hız ve hassasiyet seçeneği sunar. Hassasiyet ayrıca değiştirilebilir. Profil ve son ayar cihazda kalır. Süre, profilin hızına göre yukarı yuvarlanır. Profil merdiven veya eğim kontrolü sağlamaz. İki farklı rotanın kesim puanları tam olduğunda dakika ve puan farkları görünür. Harita renkleri düğmesi bantların ve puanların anlamlarını açar.

Favoriler SQLite veritabanına ilk açılışta aktarılır. Rota planla → Favoriler → Düzenle ile konuma Ev, Okul, İş veya özel bir ad verilebilir. Yıldız ile ekleme ve kaldırma yapılır. Son aramalar ayrı bir geçmiş olarak SharedPreferences içinde tutulur.


## Kış sürümü • demo akışı

1. İlk tanıtımda veya Tercihler altında Kış modunu aç. Temel ayar korunur. Etkin hassasiyet bir kademe artar ve 4–5 aralığında kalır. Yürüme hızı varsayımı %20 düşer. Bunlar model varsayımlarıdır. Hava durumu ölçülmez.
2. En kısa veya Dengeli kartına dokun. Analiz her OSM kesiminin uzunluğunu düşük (0–0,35 hariç), orta (0,35–0,70 hariç), yüksek (0,70–1 dahil) veya bilinmeyen gruba ekler. Paydada bilinmeyenler dahil toplam yol uzunluğu kullanılır. Özet puanı ve yüksek riskli yol yüzdesi farklı değerlerdir.
3. Derse yetiş veya Varış planla ile 24 saatlik saat seç. Çıkış, hedef saatten tahmini yürüyüş süresi çıkarılarak hesaplanır. Ders için ayrıca 5 dakika ayrılır. Kış süresi iki kez eklenmez. Bu işlem alarm kurmaz.
4. Demo raporunda Risk uyarısını dene, temsili bir 50 m uyarısı ve harita vurgusu gösterir. Tercihlerden Türkçe ses açılabilir. Gerçek takipte yol üzerindeki konumdan itibaren 50 m içinde yüksek riskli kesim aranır. En fazla 25 m belirsizlik ve rotadan en fazla 30 m uzaklık gerekir. Ardışık yüksek riskli kesimler bir bölge sayılır. Her bölge için bir kez titreşim istenir. Titreşim ve Türkçe ses cihaza bağlıdır. Normal rotalarda veri sağlayıcı bağlanmadan gerçek buzlanma uyarısı verilmez.
5. Rota planla → Kampüs bölümünde fakülteleri, kütüphaneyi, yemekhaneleri, yurt çevresini, hastaneyi, durakları, kapıları ve spor tesislerini incele. Kaynak OpenStreetMap verisidir. İsimsiz duraklar numaralandırılmıştır. Bazı noktalar kampüs dışındadır ve tüm noktalar arasında bağlantılı yaya yolu bulunmayabilir. Kapılar ve bina girişleri sahada doğrulanmadı.
6. Tercihler → İstatistiklerim. En az 8 m ölçülen hareketten sonra, kalan mesafe 15 m altına ve hedefe uzaklık 20 m altına inince yürüyüş tamamlanır. GPS mesafesi tahminidir. walks.db yalnızca metre, saniye ve tercih kaydeder. Elle durdurulan takip ve demo sayılmaz. Silme onay gerektirir.
7. SOS ekranında telefon numarası cihazda saklanabilir. 112 ve kişi düğmeleri arama ekranını açar. Kullanıcı isterse anlık konumu alır, bağlantıyı görür ve paylaşım uygulamasını seçer. Kesin veya yaklaşık koordinat ve doğruluk değeri paylaşılır. Otomatik arama, mesaj veya sürekli konum paylaşımı yoktur.
8. Koyu tema, yüksek kontrast, büyük yazı ve ses seçenekleri cihazda saklanır. Konum ve titreşim donanımı ile ses dilini gerçek cihazda ayrıca kontrol et.

## Geliştirme notları

Journey.kt rota analizi, süre, yürüyüş ölçümü ve SQLite istatistiklerini içerir. Assist.kt tema, acil durum ve ses desteğini sağlar. Yerel geliştirme anahtarı gerekiyorsa local.properties içinde safestep.debugKeystore yolunu tanımlayabilirsin. Aksi durumda Android’in varsayılan test imzası kullanılır. Anahtar dosyalarını depoya ekleme.
## Güzergâh karşılaştırması

En kısa yol ve risk maliyetiyle bulunan yola ek olarak, daha önce görülen kesimlere geçici ek maliyet vererek üç arama daha yapılır. Tekrarlanan güzergâhlar bir kez sayılır. En kısa yolun %25’i kadar ek mesafe kabul edilir. Bu ek pay en az 100 m, en fazla 350 m’dir. Uygun adaylar geçici ek maliyet olmadan yeniden puanlanır. Aynı yolun çıkması mümkündür. Arama bütün olası yolları tüketmez.

Rota analizi hava puanını, bilinen kesimlerin en düşük ve en yüksek puanlarını, yakın bildirim sayısını ve inceleme sonucunu gösterir. Yüzdeler sınıfın toplam yol uzunluğundaki payını belirtir.

## Kendi konumunla simülasyon

Tercihler → Simülasyon modu ile aç veya normal rota sonucunda Örnek risklerle simülasyonu aç düğmesine dokun. Sarı şerit göründüğünde GPS konumu ve yol geometrisi gerçek, risk puanları tamamen kurgusaldır. Mod ilk kurulumda kapalıdır. Seçimin bu cihazda saklanır. Uygulama yeniden açıldığında örnek rota ayrı olarak gösterilir. Kış modu ayrı bir ayardır.

Tercihler → Sunum senaryoları ile bir senaryo seç. Haritada Senaryo seç düğmesiyle değiştir. Puanlar eğitim amaçlı sabit örneklerdir. Örnek olay en kısa yolun başlangıcından 45 m sonra başlar, sonraki 120 m ile kesişen yol parçalarını kapsar. Kısa rotalarda her iki mesafe de toplamın %35’iyle sınırlanır.

| Senaryo | Olay bölgesi | Kısa yolun kalanı | Diğer yollar |
| --- | ---: | ---: | ---: |
| Örnek riskler | 90 | 42 | 8 |
| Yoğun kar yağışı | 95 | 78 | 56 |
| Gece buzlanması | 94 | 64 | 41 |
| Yağmur sonrası donma | 100 | 86 | 68 |
| Güneşli kış günü | 45 | 22 | 12 |
| Buzlu yol bildirimi | 100 | 29 | 29 |

Sanal bildirim yalnızca yerel rota hesabında kullanılır ve Firestore’a gönderilmez. Alternatif yol yoksa iki kart aynı yolu gösterebilir. GPS ile yeniden hesaplamada aynı senaryo korunur. Mod kapatıldığında asıl veriye dönülür. Simülasyon yürüyüşleri istatistiklere yazılmaz.

Test için En kısa kartını seç, analizi kapat, Rota detayları → Yürüyüşü başlat adımlarını izle. GPS konumu rota çizgisine yeterince yakınsa 50 m içindeki örnek risk için uyarı beklenir. Gerçek bir yürüyüşte bu puanlara göre güvenlik kararı verme.


Yürüyüş ekranı GPS belirsizliğini, rotaya uzaklığı ve sonraki yüksek riskli kesime güzergâh boyunca kalan mesafeyi gösterir. Konum yeterince güvenilir değilse mesafenin yerine uyarının bekleme nedeni gösterilir. Uyarı eşiği 50 m, kabul edilen GPS belirsizliği en çok 25 m, rotaya uzaklık en çok 30 m’dir. Otomatik titreşim için telefonun titreşim desteği gerekir.
