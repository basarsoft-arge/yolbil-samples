# iOS Simulation Mode Notes

Bu doküman, iOS tarafında developer mode ve navigation simulation için eklenen davranis degisikliklerini ve dogrudan etkilenen dosyalari ozetler.

## Amac

Android `connected` tarafindaki davranisa yakin bir model kuruldu:

- Developer mode acildiginda ham GPS akisi blue dot'u geri almamali.
- Simulation basladiginda gercek GPS callback'leri navigation akisini bozmamali.
- Mock konumun tek sahibi SDK `GPSLocationSource` olmali.
- Route recalculation sirasinda `sendMockLocation` akisi pause edilip yeni route ile resume edilmeli.

## Dogrudan Etkilenen Dosyalar

### `Yolbil Navigasyon/Services/LocationManager.swift`

Bu dosyada location source ayrimi yapildi.

- `realGPSLocationSource`: Gercek cihaz GPS kaynagi
- `mockGPSLocationSource`: Developer mode ve simulation icin ayrilmis mock kaynak
- `gpsLocationSource`: O anda aktif olan kaynaga isaret eder

Eklenen temel state'ler:

- `simulationMode`
- `usesMockGPSSource`

Eklenen temel metodlar:

- `setSimulationMode(_:)`
- `setUsesMockGPSSource(_:)`
- `setCurrentLocationSilently(_:)`

Davranis:

- `didUpdateLocations` icinde `simulationMode == true` ise gercek `CoreLocation` callback'i islenmez.
- Developer mode veya simulation aktifken aktif source `mockGPSLocationSource` olur.
- Gercek source bu modlarda blue dot veya navigation bundle'a veri tasimaz.

### `Yolbil Navigasyon/ViewModels/BaseMapViewModel.swift`

Bu dosyada blue dot source yonetimi icin yardimci ekleme yapildi.

Eklenen/degisen noktalar:

- `updateBlueDot(...)` icinde `locationSnapProxy` aktifken manuel blue dot update engellenir.
- `rebindBlueDotToCurrentLocationSource()` eklendi.

Davranis:

- Navigation sirasinda snap proxy blue dot'un tek sahibi olur.
- Navigation disinda aktif GPS source degistiginde blue dot layer yeni source'a yeniden baglanir.

### `Yolbil Navigasyon/ViewModels/PhoneMapViewModel.swift`

Asil simulation akisi bu dosyada tutulur.

Eklenen temel state'ler:

- `isSimulationRunning`
- `simulationTask`
- `simulationBaseSpeedKmh`
- `simulationSpeedMultiplier`
- `simulationStepDelayMillis`
- `simulationPausedForRecalculation`
- `shouldResumeSimulationAfterRecalculation`

Eklenen temel metodlar:

- `simulateRoute(...)`
- `stopSimulation()`
- `accelerateSimulation()`
- `decelerateSimulation()`
- `startSimulationTask(...)`
- `pauseSimulationForRecalculationIfNeeded()`
- `resumeSimulationAfterRecalculationIfNeeded()`
- `handleNavigationLocationUpdate(...)`

Davranis:

- Simulation baslangicinda:
  - `locationManager.setSimulationMode(true)`
  - `locationManager.setUsesMockGPSSource(true)`
  - `CoreLocation` callback akisi kapatilir
  - route points yeniden orneklenir
  - blue dot/camera ilk focus'u uygulanir
- Simulation step sirasinda:
  - `sendMockLocation(...)` aktif source'a gider
  - `currentLocation` yalnizca sessiz olarak guncellenir
  - camera ve heading ayri helper ile guncellenir
- Navigation recalculation sirasinda:
  - simulation task pause edilir
  - yeni route points geldikten sonra yeni route ile resume edilir
- Simulation bitisinde:
  - `simulationMode` kapatilir
  - developer mode acik degilse aktif source tekrar gercek GPS source olur

### `Yolbil Navigasyon/Views/NavigationPanelView.swift`

Developer mode aktifken navigation panel uzerine simulation kontrolleri eklendi.

Eklenen UI:

- `Simulasyon / Durdur`
- `GAZ`
- `FREN`

Bu kontroller sadece `developerModeEnabled == true` iken gorunur.

## Calisma Modeli

### 1. Developer mode

Developer mode acildiginda:

- Gercek `CoreLocation` kapanir
- Aktif SDK source mock source'a gecer
- Blue dot yeni source'a yeniden baglanir

Sonuc:

- Haritaya tiklanan mock konum blue dot'u tasir
- Gercek GPS blue dot'u geri alamaz

### 2. Navigation simulation

Simulation baslatildiginda:

- Navigation route points alinir
- Step araligina gore route yeniden orneklenir
- Mock source'a `sendMockLocation(...)` ile konum verilir
- Navigation camera snap proxy uzerinden ilerler

### 3. Route recalculation

Simulation sirasinda rota yeniden hesaplanirsa:

- Mock feed gecici olarak durdurulur
- Yeni route points alinir
- Simulation yeni route ile devam eder

Bu kisim, iOS SDK tarafinda `sendMockLocation` ile recalculation'in ayni anda calismasindan kaynakli native crash riskini azaltmak icin eklendi.

## Bilinen Sinirlar

- Mevcut navigation bundle, olusturuldugu anda hangi `GPSLocationSource` verildiyse onu kullanir.
- Bu nedenle source degisiminin en temiz hali navigation baslamadan once developer mode/simulation kararinin verilmesidir.
- iOS SDK tarafinda `sendMockLocation` native implementasyon oldugu icin thread davranisi Android ile birebir ayni degildir.

## Bu Is Kapsaminda Degisen Davranis Ozet

- Ham GPS ile mock GPS artik ayni source degil.
- Simulation sirasinda gercek `didUpdateLocations` callback'i navigation akisini beslemez.
- Blue dot, developer mode acildiginda gercek konuma geri donmez.
- Simulation sirasinda route recalculation feed'i bozarsa task pause/resume edilir.
