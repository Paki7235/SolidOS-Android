plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Numero di versione: lo dà la build su GitHub (una per ogni pubblicazione); in locale 1
val numeroVersione = (System.getenv("SOLIDOS_VERSIONE") ?: "1").toInt()

android {
    namespace = "it.solidos.home"
    compileSdk = 35

    defaultConfig {
        applicationId = "it.solidos.home"
        minSdk = 26
        targetSdk = 35
        versionCode = numeroVersione
        versionName = System.getenv("SOLIDOS_NOME_VERSIONE") ?: "sviluppo"
        // Solid ID (Supabase): indirizzo e chiave PUBBLICA, gli stessi del PC e del telefono Linux
        buildConfigField("String", "SOLIDID_URL", "\"https://pflgerwytzmergcwlxjc.supabase.co\"")
        buildConfigField("String", "SOLIDID_CHIAVE", "\"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6InBmbGdlcnd5dHptZXJnY3dseGpjIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTQ0OTY0ODksImV4cCI6MjExMDA3MjQ4OX0.ci_5UHElAFMh9pskCTfu0vawwmqHG3MJLxcMZP2qAJw\"")
        buildConfigField("String", "AGGIORNAMENTI", "\"https://github.com/Paki7235/SolidOS-Android/releases/latest/download/versione.json\"")
    }

    // Firma: la chiave di SolidOS (segreta, su GitHub). Android installa un aggiornamento solo
    // se è firmato con la stessa chiave della versione installata.
    signingConfigs {
        create("solidos") {
            val file = System.getenv("SOLIDOS_KEYSTORE")
            if (file != null) {
                storeFile = file(file)
                storePassword = System.getenv("SOLIDOS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("SOLIDOS_KEY_ALIAS") ?: "solidos"
                keyPassword = System.getenv("SOLIDOS_KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (System.getenv("SOLIDOS_KEYSTORE") != null) signingConfigs.getByName("solidos") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    lint { checkOnly += "NewApi"; abortOnError = false; checkDependencies = false }
    packaging { resources { excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/versions/**", "module-info.class") } }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")     // Isola dinamica (Compose dentro un servizio)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.google.zxing:core:3.5.3")       // codici a barre e QR del Wallet
    // Documenti: i file vecchi di Office (.doc .xls .ppt), letti con Apache POI
    implementation("com.squareup.okhttp3:okhttp:4.12.0")   // videochiamate: tempo reale del Solid ID
    implementation("androidx.exifinterface:exifinterface:1.3.7")   // Foto: il verso giusto delle foto
    // Fotocamera di SolidOS
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    implementation("androidx.camera:camera-video:1.3.4")
    implementation("org.apache.poi:poi:5.2.5")
    implementation("org.apache.poi:poi-scratchpad:5.2.5")
}
