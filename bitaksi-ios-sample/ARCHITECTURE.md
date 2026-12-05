# Yolbil Navigasyon - MVVM Architecture

## 📁 Proje Yapısı

```
Yolbil Navigasyon/
├── Models/                    # Data models ve entities
│   ├── AppError.swift        # Hata tanımları
│   └── MapConfiguration.swift # Harita konfigürasyonu
│
├── Views/                    # UI katmanı (View)
│   ├── CarPlay/             # CarPlay özel view'lar
│   │   ├── CarPlayMapViewController.swift
│   │   ├── CarPlaySearchViewController.swift
│   │   └── CarPlaySceneDelegate.swift
│   └── YBMapViewRepresentable.swift
│
├── ViewModels/              # Business logic ve state management
│   ├── CarPlayMapViewModel.swift
│   └── CarPlaySearchViewModel.swift
│
├── Services/                # Data services ve API handling
│   ├── LocationManager.swift
│   ├── MapService.swift
│   ├── NavigationService.swift
│   ├── RoutingService.swift
│   └── SearchService.swift
│
├── Utilities/               # Helper classes ve constants
│   ├── Constants.swift
│   └── ModernMarkerIcon.swift
│
└── ContentView.swift        # Ana SwiftUI view
```

## 🏗️ MVVM Pattern Implementation

### Models
- **AppError**: Merkezi hata yönetimi tanımları
- **MapConfiguration**: Harita görüntüleme ayarları
- **NavigationState**: Navigasyon durumu enum'u (Equatable)

### Views
- **CarPlayMapViewController**: CarPlay harita görüntüleme (UIViewController)
  - Sadece UI işlemlerini yönetir
  - Business logic'i ViewModel'e delegate eder
  - CPMapTemplateDelegate implementasyonu
  
- **CarPlaySearchViewController**: CarPlay arama arayüzü
  - CPSearchTemplateDelegate implementasyonu
  - ViewModel'e search işlemlerini delegate eder
  
- **CarPlaySceneDelegate**: CarPlay scene lifecycle yönetimi
  - Template ve button yönetimi
  - ViewController'ları koordine eder

### ViewModels
- **CarPlayMapViewModel**: CarPlay harita ve navigasyon state yönetimi
  - `@Published` properties ile reactive state management
  - MapService, LocationManager, NavigationService koordinasyonu
  - Navigation komutlarını CarPlay'e aktarma
  - Marker ve blue dot yönetimi
  
- **CarPlaySearchViewModel**: CarPlay arama state yönetimi
  - Search işlemlerini SearchService'e delegate etme
  - Search result'ları CPListItem'lere dönüştürme
  - Debounce ve error handling

### Services
- **MapService**: Harita oluşturma, konfigürasyon ve layer yönetimi
- **LocationManager**: GPS konum güncellemeleri ve tracking
- **NavigationService**: Rota hesaplama ve turn-by-turn navigasyon
- **SearchService**: Adres arama ve geocoding
- **RoutingService**: Rota hesaplama servisi

## 🔄 Data Flow

1. **View** → **ViewModel**: Kullanıcı etkileşimleri ViewModel metodlarını tetikler
2. **ViewModel** → **Service**: Business logic uygun servislere delegate edilir
3. **Service** → **Model**: Servisler data modelleriyle çalışır
4. **Model** → **ViewModel**: Data değişiklikleri @Published properties üzerinden yayılır
5. **ViewModel** → **View**: UI otomatik olarak SwiftUI binding'leri ile güncellenir

## 🎯 Key Benefits

1. **Separation of Concerns**: Her component'in tek bir sorumluluğu var
2. **Testability**: Services ve ViewModels kolayca unit test edilebilir
3. **Reusability**: Component'ler farklı yerlerde tekrar kullanılabilir
4. **Maintainability**: Net yapı kodun anlaşılmasını ve değiştirilmesini kolaylaştırır
5. **Scalability**: Yeni özellikler eklemek mevcut kodu etkilemez

## 🚀 Özellikler

- ✅ CarPlay entegrasyonu
- ✅ Harita görüntüleme ve kontrolleri
- ✅ GPS konum takibi ve blue dot
- ✅ Adres arama ve geocoding
- ✅ Rota hesaplama ve navigasyon
- ✅ Turn-by-turn yönlendirme
- ✅ Marker yönetimi
- ✅ Loading states ve error handling

## 📱 CarPlay Özellikleri

- **Map Template**: Harita görüntüleme ve pan/zoom kontrolleri
- **Search Template**: Adres arama ve sonuç gösterimi
- **Navigation Session**: Turn-by-turn navigasyon ve yönlendirme komutları
- **Map Buttons**: Zoom, center, pan toggle butonları
- **Maneuvers**: Yönlendirme komutları ve mesafe bilgileri

## 🏛️ Architectural Patterns

- **MVVM**: Ana mimari pattern
- **Dependency Injection**: Servisler ViewModel'lere inject edilir
- **Observer Pattern**: Combine framework ile reactive programming
- **Repository Pattern**: Servisler data repository görevi görür
- **Factory Pattern**: Servis metodları kompleks objeler oluşturur

Bu mimari, Yolbil Mobile SDK ile kompleks iOS uygulamaları geliştirmek için temiz, test edilebilir ve ölçeklenebilir bir temel sağlar.

