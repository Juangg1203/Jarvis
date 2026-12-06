import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.juan.asistente"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.juan.asistente"
        minSdk = 26
        targetSdk = 34
        versionCode = (System.getenv("JUAN_VERSION_CODE") ?: "1").toInt()
        versionName = "1.1"
        // El Honor 8X (y casi todos los celulares desde 2017) son de 64 bits.
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        // Firma fija (guardada como secreto en GitHub) para que las actualizaciones
        // se instalen encima sin desinstalar. Si no hay secreto, se usa la de depuración.
        val ruta = System.getenv("JUAN_KEYSTORE")
        if (ruta != null && file(ruta).exists()) {
            create("juan") {
                storeFile = file(ruta)
                storePassword = System.getenv("JUAN_KEYSTORE_PASS")
                keyAlias = "juan"
                keyPassword = System.getenv("JUAN_KEYSTORE_PASS")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("juan") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

    lint { abortOnError = false; checkReleaseBuilds = false }
}

dependencies {
    implementation(project(":nucleo"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    // Reconocimiento de voz sin internet (Vosk) — gratis y local.
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    // IA pequeña dentro del teléfono para conversar (opcional, se descarga aparte).
    implementation("com.google.mediapipe:tasks-genai:0.10.24")
}
