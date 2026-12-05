# CarPlay Entegrasyonu

## Genel Bakış

Yolbil Navigasyon uygulaması artık CarPlay ekranında da Yolbil haritasını gösterebiliyor. Bu entegrasyon ile:
- Araç ekranında Yolbil vektör haritası görüntülenir
- Zoom, pan ve konum merkezleme kontrolleri CarPlay UI üzerinden çalışır
- iPhone ve CarPlay aynı MapService yapılandırmasını kullanır

## Mimari Bileşenler

```
Yolbil Navigasyon/
├── CarPlaySceneDelegate.swift      # CarPlay lifecycle + template yönetimi
├── CarPlayMapViewController.swift  # Yolbil haritasını CarPlay'de render eder
├── YBMapViewRepresentable.swift    # iPhone ana görünümündeki YBMapView
└── Config/AppInfo.plist            # CarPlay scene yapılandırması
```

### CarPlaySceneDelegate
- `CPTemplateApplicationSceneDelegate` implementasyonu
- `carWindow` üzerinden CarPlayMapViewController'ı bağlar
- `CPMapTemplate` kurar ve zoom/center butonlarını ekler
- Pan hareketlerini `CPMapTemplateDelegate` ile CarPlayMapViewController'a iletir

### CarPlayMapViewController
- `MapService` ile `YBMapView` oluşturur ve CarPlay ekranına yerleştirir
- Zoom in/out, pan, konuma merkezleme fonksiyonlarını expose eder
- Pan hızını mevcut zoom seviyesine göre dinamik ayarlar

### YBMapViewRepresentable
- SwiftUI tarafında iPhone ekranındaki temel Yolbil haritasını gösterir
- Uygulama açıldığında varsayılan koordinatlara odaklanır

## Kullanım

### Simulator
1. Xcode → I/O → External Displays → CarPlay menüsünü açın
2. Uygulamayı çalıştırın
3. CarPlay ekranında Yolbil haritası ve kontrol butonları görünür

### Gerçek Araç
1. iPhone'u CarPlay destekli araca bağlayın
2. CarPlay ana ekranından *Yolbil Navigasyon* uygulamasını açın
3. Harita otomatik olarak yüklenir; zoom ve pan butonlarını kullanabilirsiniz

## Yapılandırma Notları

- `Yolbil_Navigasyon.entitlements` içinde `com.apple.developer.carplay-maps` aktif
- `Config/AppInfo.plist` dosyasında `UISupportsCarPlay = true`
- Scene manifest'te `CPTemplateApplicationScene` için `CarPlaySceneDelegate` tanımlı

## Sorun Giderme

| Belirti | Kontrol | Çözüm |
|---------|---------|-------|
| CarPlay ekranı siyah | `templateApplicationScene.carWindow` değerini | Delegate içinde window'un rootViewController'ını ayarladığınızdan emin olun |
| Butonlar çalışmıyor | `CPMapTemplate.mapButtons` dizisi boş mu? | CarPlaySceneDelegate içinde butonları yeniden oluşturup template'e atayın |
| Pan hareketi yok | `CPMapTemplateDelegate` metodları tetikleniyor mu? | Delegate'i mapTemplate.mapDelegate olarak atadığınızdan emin olun |

## Gelecek İyileştirmeler

- CarPlay tarafında rota ve turn-by-turn gösterimi
- Trafik katmanlarını açıp kapatma
- Favori noktaları CarPlay'de listeleme

