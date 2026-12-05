# yolbil-samples
yolbil mobile sdk examples

## BiTaksi — servicesopt V2 + apiKey örnekleri (dal `bitaksi-servicesopt`)

Yolbil Mobile SDK **3.0.13-rc.1** ile rota, navigasyon ve rota ilerlemesini `servicesopt` V2 uçlarına apiKey ile bağlayan iki örnek:

| Klasör | Platform |
|---|---|
| [`bitaksi-android-sample`](bitaksi-android-sample) | Android (Kotlin, Gradle) |
| [`bitaksi-ios-sample`](bitaksi-ios-sample) | iOS (Swift, SPM) |

Kısa kullanım:

```text
builder.setApiKey(apiKey)            // varsayılan (Yerli Navigasyon yolları, camelCase)
// alternatif: builder.useServicesOptV2(apiKey) + builder.setRequestFieldNaming("snake_case")
base URL: https://servicesopt.basarsoft.com.tr
```

- iOS SDK: https://github.com/basarsoft-arge/yn-pod-repo (dal `bitaksi-rc`)
- Android SDK: `com.basarsoft.yolbil:yolbil-mobile-sdk:3.0.13-rc.1`
- Doküman: https://mobil.basarsoft.com.tr/yolbil-docs/

Örneklerdeki anahtar ve hesap bilgileri yer tutucudur (`YOUR_...`); kurulum adımları her klasörün README'sinde.
