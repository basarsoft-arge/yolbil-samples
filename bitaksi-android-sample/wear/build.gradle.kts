plugins { id("com.android.application") }

android {
    namespace = "com.basarsoft.connectedyolbil.wear"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.basarsoft.connectedyolbil.wear"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
        ndk { abiFilters += "armeabi-v7a" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    packaging { jniLibs { pickFirsts += "lib/**/*.so" } }
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/mapAssets"))
}

// Use the phone's map style without packaging its unrelated assets.
val prepareMapAssets by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/assets")) { include("bluegray_mobil.zip") }
    into(layout.buildDirectory.dir("generated/mapAssets"))
}
tasks.named("preBuild").configure { dependsOn(prepareMapAssets) }

dependencies {
    implementation("com.basarsoft.yolbil:yolbil-mobile-sdk:3.0.09")
    // 4.0.19 keeps armeabi-v7a OpenSSL dependencies on the packaged .so names.
    implementation("us.inavi.libs:licensemanager:4.0.19")
    implementation("us.inavi.libs:sensormanager:4.0.17")
}
