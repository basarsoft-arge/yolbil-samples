# Yolbil Navigasyon — iOS örnek (BiTaksi, servicesopt V2 + apiKey)

Yolbil Mobile SDK **3.0.13-rc.1** ile rota, navigasyon ve rota ilerlemesini `servicesopt` V2 uçlarına
**apiKey** ile bağlayan örnek uygulama.

## Gereksinimler

- Xcode 16 veya üstü, iOS 15.1+
- servicesopt apiKey

## Kurulum

1. `Yolbil Navigasyon.xcodeproj` dosyasını açın. SDK paketi Swift Package Manager ile otomatik iner:
   `https://github.com/basarsoft-arge/yn-pod-repo` (dal `bitaksi-rc`).
2. `Yolbil Navigasyon/Utilities/Constants.swift` içinde yer tutucuları doldurun:

   | Sabit | Açıklama |
   |---|---|
   | `routingApiKey` | servicesopt apiKey (`YOUR_SERVICESOPT_API_KEY`) |
   | `appCode`, `accountId` | Harita/arama servis hesabı |
   | `liveTrafficAccId`, `liveTrafficAppCode` | Canlı trafik |

3. `Yolbil Navigasyon/GoogleService-Info.plist` yer tutucudur. Firebase kullanacaksanız kendi dosyanızla değiştirin.
4. Signing & Capabilities sekmesinde kendi Team'inizi seçin, çalıştırın.

## Kendi projenize SDK ekleme

Xcode → File → Add Package Dependencies → `https://github.com/basarsoft-arge/yn-pod-repo` → Dependency Rule: **Branch** `bitaksi-rc`.

## servicesopt bağlantısı

Ayar tek yerde: `Services/ServicesOptV2Routing.swift`.

```swift
builder?.setApiKey(apiKey)                 // varsayılan: Yerli Navigasyon yolları, camelCase, yalnız apiKey
// base URL: https://servicesopt.basarsoft.com.tr
```

`Constants.API.servicesOptMode` iki yöntemden birini seçer:

- `.apiKeyOnly` (varsayılan): Yerli Navigasyon yolları (`/route-service/api/route`, `/detail`, `/progress`), camelCase, yalnız apiKey.
- `.v2Paths`: `/api/v2/Basar/BasarRouting`, `/RouteDetail`, `/RouteProgress`, snake_case + apiKey (`useServicesOptV2(apiKey)` + `setRequestFieldNaming("snake_case")`).

## Doküman

https://mobil.basarsoft.com.tr/yolbil-docs/
