import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.google.devtools.ksp")
}

// URL et clé Supabase INTÉGRÉES à l'application, lues dans local.properties (à la racine du projet) à la compilation :
//   supabase.url=https://xxxxxxxx.supabase.co
//   supabase.anonKey=sb_publishable_...
// L'application ne permet pas de les modifier : pour changer de projet Supabase, modifier ce fichier puis recompiler.
val proprietesLocales = Properties().apply {
    val fichier = rootProject.file("local.properties")
    if (fichier.isFile) fichier.inputStream().use { load(it) }
}
fun texteBuildConfig(cle: String): String =
    "\"" + (proprietesLocales.getProperty(cle) ?: "").trim().replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.pps.parapente"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.pps.parapente"
        minSdk = 26
        targetSdk = 34
        versionCode = 13
        versionName = "1.3"
        buildConfigField("String", "SUPABASE_URL", texteBuildConfig("supabase.url"))
        buildConfigField("String", "SUPABASE_CLE", texteBuildConfig("supabase.anonKey"))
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
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.core:core-ktx:1.13.1")

    // Base de données locale (SQLite via Room) : fonctionne sans internet
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Moteur de formules mathématiques (même bibliothèque que la version PC)
    implementation("net.objecthunter:exp4j:0.4.8")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
}
