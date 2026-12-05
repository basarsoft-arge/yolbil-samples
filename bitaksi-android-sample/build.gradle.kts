// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.kotlin.android) apply false
}
apply(plugin = "com.basarsoft.gradle.basarArtifactory")

buildscript {
    val agpVersion by extra { "8.9.1" } // AGP'nin Gradle 8.x ile uyumlu sürümü

    repositories {
        google()
        mavenCentral()

    }
    dependencies {
        classpath("com.android.tools.build:gradle:$agpVersion")
        classpath("com.basarsoft.gradle:artifactory-all:4.3.1")
        classpath("com.google.gms:google-services:4.4.2")
        classpath("com.google.firebase:firebase-crashlytics-gradle:3.0.6")
    }
}
allprojects {
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") } // Added JitPack repository
        // SDK ara sürümleri (ör. 3.0.13-rc.1) yalnız Artifactory "gradle-dev" deposundadır; kararlı
        // depoda görünmezler, IDE kimseye güncelleme önermez. Bu depo yalnız SDK grubu için açılır.
        // Kimlik: ~/.gradle/gradle.properties içindeki mavenUser / mavenPassword.
        maven {
            url = uri("https://artifactory.basarsoft.com.tr/artifactory/gradle-dev")
            credentials {
                username = providers.gradleProperty("mavenUser").orNull
                password = providers.gradleProperty("mavenPassword").orNull
            }
            content { includeGroup("com.basarsoft.yolbil") }
        }
        // Yerel deneme: ./gradlew :app:assembleDebug -PyolbilLocalMaven=<mobile-sdk>/dist/maven
        providers.gradleProperty("yolbilLocalMaven").orNull?.let { maven { url = uri(it) } }

    }
}

tasks.register<Delete>("clean") {
    delete(rootProject.buildDir)
}
