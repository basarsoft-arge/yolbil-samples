plugins {
    id("com.android.application")
    kotlin("android") version "2.1.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.0"
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
}

// BiTaksi: apiKey ile yetki ve uç adresi ayarları 3.0.13-rc.1 ile geldi (ara sürüm, gradle-dev deposu).
val yolbilSdkVersion = "3.0.13-rc.1"
val crashlyticsInternalEnabled = providers.gradleProperty("crashlyticsInternalEnabled")
    .map(String::toBoolean)
    .orElse(false)

android {
    namespace = "com.basarsoft.connectedyolbil"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.basarsoft.connectedyolbil"
        minSdk = 26
        targetSdk = 36
        versionCode = 116
        versionName = "2.0.27"
        buildConfigField("String", "SDK_VERSION", "\"$yolbilSdkVersion\"")
        buildConfigField("boolean", "CRASHLYTICS_ENABLED", "false")
        buildConfigField("String", "CRASHLYTICS_ENVIRONMENT", "\"debug\"")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }
    }


    packagingOptions {
        pickFirst("lib/**/*.so")
    }


    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
               getDefaultProguardFile("proguard-android-optimize.txt"),
               "proguard-rules.pro",

            )
            buildConfigField("boolean", "CRASHLYTICS_ENABLED", "true")
            buildConfigField("String", "CRASHLYTICS_ENVIRONMENT", "\"release\"")
            configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
                nativeSymbolUploadEnabled = true
                unstrippedNativeLibsDir = file("$buildDir/intermediates/merged_native_libs/release/out/lib")
            }
        }
        debug {
            buildConfigField("boolean", "CRASHLYTICS_ENABLED", "false")
            buildConfigField("String", "CRASHLYTICS_ENVIRONMENT", "\"debug\"")
            // nativeSymbolUpload: debug'da collection kapalı, symbol upload gerekmiyor.
        }
        create("internal") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "CRASHLYTICS_ENABLED", crashlyticsInternalEnabled.get().toString())
            buildConfigField("String", "CRASHLYTICS_ENVIRONMENT", "\"internal\"")
            configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
                nativeSymbolUploadEnabled = crashlyticsInternalEnabled.get()
                unstrippedNativeLibsDir = file("$buildDir/intermediates/merged_native_libs/internal/out/lib")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
    buildFeatures {
        compose = true
        dataBinding = true
        buildConfig = true

    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation (libs.retrofit)
    implementation (libs.converter.gson) // JSON dönüşümü için
    implementation("com.basarsoft.yolbil:yolbil-mobile-sdk:$yolbilSdkVersion")
    implementation(libs.androidx.material3)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.ui)
    implementation(libs.androidx.material)
    implementation("androidx.compose.material:material-icons-extended")
    implementation(libs.ui.tooling.preview)
    implementation(libs.play.services.location)
    implementation(libs.play.services.maps)
    implementation(libs.androidx.cardview)
    implementation(libs.material)
    implementation(libs.androidx.monitor)
    implementation(libs.androidx.monitor)
    implementation(libs.androidx.espresso.core)
    implementation(libs.androidx.runtime.livedata)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.places)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
    debugImplementation(libs.ui.tooling)
    implementation(libs.androidx.compose.ui.ui.tooling.preview)
    implementation(libs.awesomedialog)
    implementation(fileTree(mapOf("dir" to "libs", "include" to listOf("*.jar", "*.so"))))
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.lottie.compose)

    implementation("us.inavi.libs:licensemanager:4.0.21")
    implementation("us.inavi.libs:sensormanager:4.0.17")
    implementation ("androidx.camera:camera-camera2:1.5.0")
    implementation ("androidx.camera:camera-lifecycle:1.5.0")
    implementation ("androidx.camera:camera-view:1.5.0")
    implementation("com.google.firebase:firebase-crashlytics:20.0.2")
    implementation("com.google.firebase:firebase-crashlytics-ndk:20.0.2") // C++ destekli
    implementation("com.google.firebase:firebase-analytics:23.0.0")
    implementation("androidx.car.app:app:1.7.0")
    implementation("androidx.car.app:app-projected:1.7.0")


}
