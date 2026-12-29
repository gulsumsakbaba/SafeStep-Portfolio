# SafeStep | Risk-aware pedestrian navigation

**An Android research and course-project prototype for walking during icy winter conditions in Erzurum, Türkiye.**

SafeStep compares a short walking route with a risk-aware alternative. Instead of optimizing distance alone, it adjusts road costs using weather-based icing indicators, OpenStreetMap road characteristics, recent community hazard reports and a user-selected sensitivity.

> The risk scores are heuristic indicators, not measured probabilities or a guarantee that a route is safe. Simulated risk values are explicitly labeled and must not be used for real-world safety decisions.

## Highlights

| Feature | Implementation |
| --- | --- |
| Route planning | Weighted Dijkstra over an OpenStreetMap pedestrian graph; Haversine segment distances |
| Personalized routing | Walking profiles, risk sensitivity and winter mode; bounded detours and alternative-route comparison |
| Risk estimation | Open-Meteo temperature, precipitation, humidity and recent weather; OSM surface, stairs, slope, bridge and shade tags; timestamped hazard reports |
| Navigation | Foreground GPS tracking, remaining distance and estimated walking time, route-deviation detection, visual and optional voice/vibration alerts |
| Mobile experience | Campus-place search, favorites, recent destinations, accessibility settings and local walking statistics |
| Data | Firebase Authentication and Firestore hazard reports; SQLite and SharedPreferences for local preferences |

## App gallery

Real Android screenshots in the demo mode. All displayed example risk scores are simulated.

| Route comparison | Route overview |
| :---: | :---: |
| <img src="docs/screenshots/route-comparison.png" width="230" alt="SafeStep demo map with shortest and risk-aware route cards" /> | <img src="docs/screenshots/route-details.png" width="230" alt="SafeStep demo route overview and distance-risk tradeoff" /> |
| Walking profile and sensitivity | Voice and accessibility settings |
| <img src="docs/screenshots/walking-profile.png" width="230" alt="Walking profiles and risk sensitivity slider" /> | <img src="docs/screenshots/accessibility.png" width="230" alt="Voice guidance, theme, text size and contrast preferences" /> |

In the screenshots, winter mode and the older-adult walking profile increase the estimated walking times (18 vs. 21 minutes). The alternative is 132 m longer and has an 80-point lower **example** risk score. These are not field-measured results.

## How the route is calculated

```mermaid
flowchart LR
    A[Map and destination selection] --> B[OSM pedestrian graph]
    C[Open-Meteo weather] --> D[Heuristic segment risk]
    E[OSM road characteristics] --> D
    F[Recent community reports] --> D
    B --> G[Weighted Dijkstra]
    D --> G
    H[User sensitivity and walking profile] --> G
    G --> I[Shortest path]
    G --> J[Risk-aware alternative]
    I --> K[Compare distance, time and risk]
    J --> K
```

For a segment of length `L`:

```text
cost = L × (1 + sensitivity × (risk + local penalty + report penalty))
```

Unknown risk is treated conservatively; recent hazard reports add a penalty. Alternative paths are evaluated within a bounded extra walking distance. The app explicitly reports when there is no distinct useful alternative.

### Reproducible demo

The included Erzurum sample network provides a deterministic classroom demonstration between Yakutiye Medresesi and Çifte Minareli Medrese.

| Simulated example | Distance | Estimated duration | Example risk score |
| --- | ---: | ---: | ---: |
| Shortest route | 773 m | 11 min | 90/100 |
| Risk-aware alternative | 905 m | 13 min | 10/100 |

These example scores are synthetic; they illustrate the cost trade-off rather than field-measured safety or a validated reduction in risk. To reproduce: open the sample planner, use Standard profile with winter mode off, and set the sensitivity to 2. The table is documented in the [original Turkish demonstration guide](docs/DEVELOPMENT_TR.md).

## Tech stack

- Kotlin, Jetpack Compose, Material 3, Android SDK 35 (minimum API 26), JDK 17
- osmdroid, OpenStreetMap, Overpass API, Open-Meteo
- Firebase Authentication, Cloud Firestore, Google Play Services Location
- SQLite, SharedPreferences, Kotlin coroutines
- JUnit, Robolectric and Android instrumentation test sources

## Build and run

1. Open the project in Android Studio with Gradle JDK 17, Android SDK 35 and Build Tools 35.0.0.
2. Sync Gradle and launch the `app` configuration on an Android emulator or device.
3. Continue as a guest to explore map and route planning without Firebase credentials.

To enable authentication and community hazard reports, configure your own Firebase project and place its `google-services.json` in `app/` locally. Review the included Firestore rules before deploying to an isolated test project. Never commit service-account keys, signing keys or local credentials.

```bash
./gradlew assembleDebug testDebugUnitTest assembleDebugAndroidTest
```

On Windows use `gradlew.bat` with the same tasks. The instrumentation APK build does not execute tests on a connected device; live Firebase integrations require a separate test setup.

## Tests and validation

This source snapshot contains 90 `@Test` JVM test cases across 15 test source files, covering weighted routing, bounded alternatives, expired risk readings, simulated scenarios, navigation, session handling and other behaviors. Android instrumentation test sources are separate. Before publication, the Android CI run on 29 December 2026 completed successfully: debug APK, JVM unit-test task, and instrumentation-test APK build, without live Firebase credentials. Current [Android CI runs](https://github.com/gulsumsakbaba/SafeStep-Portfolio/actions/workflows/android-ci.yml) are available in this repository. Running on an actual device is required to validate GPS accuracy, map visuals, voice alerts and field performance.

## Team and contributions

SafeStep is a two-person undergraduate mobile programming project.

- **Gülsüm Akbaba:** map, GPS, graph-based route calculation, personalized route optimization, route visualization and navigation features.
- **Nida:** weather-based risk estimation, Firebase authentication, user management and community hazard reporting.
- Shared: combining routing and risk modules, integration and testing.

## Data attribution and limitations

The bundled road and place data come from © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright) under ODbL 1.0. The bundled data cover part of Erzurum, not the entire city or country. Weather-based road risk weights have not been validated against field ice measurements. Live routing and map tiles can be affected by connection, API and mapping-data limitations.

**Türkçe:** SafeStep, Erzurum'da buzlanma riski ve kullanıcının hassasiyetine göre en kısa yaya rotasıyla risk ağırlıklı alternatifini karşılaştıran bir Android prototipidir. Gerçek buzlanma ölçümü veya güvenlik garantisi vermez.

[Detaylı Türkçe geliştirme ve sunum rehberi](docs/DEVELOPMENT_TR.md)
