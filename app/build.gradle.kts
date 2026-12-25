plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.painkke.rodae"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.painkke.rodae"
        minSdk = 26
        targetSdk = 34
        versionCode = 35
        versionName = "0.15.0"
    }

    // Chave fixa: todo APK gerado pelo GitHub Actions sai com a mesma assinatura,
    // então as versões novas instalam por cima das antigas sem perder os dados.
    signingConfigs {
        getByName("debug") {
            storeFile = file("rodae-debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    // Leitura de texto das fotos no próprio celular (sem internet)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Avisos diários de manutenção, mesmo com o app fechado
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    // Mapa do OpenStreetMap (gratuito, guarda o mapa já visto para usar sem sinal)
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    // Corrige a rotação das fotos da câmera
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    testImplementation("junit:junit:4.13.2")
    // O leitor de JSON do Android não funciona fora do celular: só para os testes, não entra no app
    testImplementation("org.json:json:20240303")
}
