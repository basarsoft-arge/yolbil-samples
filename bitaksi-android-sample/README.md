# Yolbil Navigasyon — Android örnek (BiTaksi, servicesopt V2 + apiKey)

Yolbil Mobile SDK **3.0.13-rc.1** ile rota, navigasyon ve rota ilerlemesini `servicesopt` V2 uçlarına
**apiKey** ile bağlayan örnek uygulama.

## Gereksinimler

- Android Studio (Ladybug veya üstü), JDK 17
- Basarsoft Artifactory erişimi (SDK ara sürümü `gradle-dev` deposundadır)
- servicesopt apiKey

## Kurulum

1. `gradle.properties` (ya da `~/.gradle/gradle.properties`) içine Artifactory bilgilerinizi yazın:

   ```properties
   mavenUser=ARTIFACTORY_KULLANICI
   mavenPassword=ARTIFACTORY_SIFRE
   ```

2. `app/src/main/java/com/basarsoft/connectedyolbil/constants/BaseSettings.kt` içinde yer tutucuları doldurun:

   | Sabit | Açıklama |
   |---|---|
   | `API_KEY` | servicesopt apiKey (`YOUR_SERVICESOPT_API_KEY`) |
   | `ACCOUNT_ID`, `APP_CODE` | Harita/arama servis hesabı |
   | `TILE_ACCOUNT_ID`, `TILE_APP_CODE` | Raster harita karoları |
   | `VECTOR_TILE_ACCOUNT_ID`, `VECTOR_TILE_APP_CODE` | Vektör harita karoları |
   | `LIVE_TRAFFIC_ACC_ID`, `LIVE_TRAFFIC_APP_CODE` | Canlı trafik |

3. `app/google-services.json` yer tutucudur. Firebase kullanacaksanız kendi dosyanızla değiştirin.
4. Derleyin: `./gradlew :app:assembleDebug`

## SDK bağımlılığı

```kotlin
// build.gradle.kts → repositories
maven {
    url = uri("https://artifactory.basarsoft.com.tr/artifactory/gradle-dev")
    credentials {
        username = providers.gradleProperty("mavenUser").orNull
        password = providers.gradleProperty("mavenPassword").orNull
    }
}
// app/build.gradle.kts
implementation("com.basarsoft.yolbil:yolbil-mobile-sdk:3.0.13-rc.1")
```

## servicesopt bağlantısı

Ayar tek yerde: `screens/map/navigation/ServicesOptV2Routing.kt`.

```kotlin
builder.setApiKey(apiKey)                   // varsayılan: Yerli Navigasyon yolları, camelCase, yalnız apiKey
// base URL: https://servicesopt.basarsoft.com.tr
```

`BaseSettings.SERVICESOPT_MODE` iki yöntemden birini seçer:

- `API_KEY_ONLY` (varsayılan): Yerli Navigasyon yolları (`/route-service/api/route`, `/detail`, `/progress`), camelCase, yalnız apiKey.
- `V2_PATHS`: `/api/v2/Basar/BasarRouting`, `/RouteDetail`, `/RouteProgress`, snake_case + apiKey (`useServicesOptV2(apiKey)` + `setRequestFieldNaming("snake_case")`).

## Doküman

https://mobil.basarsoft.com.tr/yolbil-docs/
