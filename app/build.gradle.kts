import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// La clave vive fuera del repositorio: local.properties apunta a ella con firma=<ruta>/firma.properties
fun leer(f: File) = Properties().apply { if (f.isFile) f.inputStream().use { load(it) } }
val firma = leer(rootProject.file("local.properties")).getProperty("firma")?.let { leer(File(it)) }

android {
    namespace = "com.doctormovil.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.doctormovil.app"
        minSdk = 29
        targetSdk = 36
        versionCode = 5
        versionName = "1.4.0"
    }
    if (firma != null) signingConfigs.create("publica") {
        storeFile = File(firma.getProperty("archivo"))
        storePassword = firma.getProperty("clave")
        keyAlias = firma.getProperty("alias")
        keyPassword = firma.getProperty("clave")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("publica")
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.work:work-runtime:2.10.5")
    implementation("com.android.tools.build:apksig:8.13.0")
    testImplementation("org.json:json:20240303")
    testImplementation("junit:junit:4.13.2")
}
