import java.security.KeyStore

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// La firma llega por variables de entorno. Nunca se guarda en el repositorio.
val archivoFirma = System.getenv("FIRMA_ARCHIVO")?.let(::File)?.takeIf { it.isFile }
val claveFirma: String? = System.getenv("FIRMA_CLAVE")

android {
    namespace = "dev.ktools.archivos"
    compileSdk = 35
    defaultConfig {
        // Provisional: cámbialo antes de publicar, después ya no se puede.
        applicationId = "dev.ktools.archivos"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }
    signingConfigs {
        if (archivoFirma != null && claveFirma != null) {
            create("propia") {
                storeFile = archivoFirma
                storeType = "PKCS12"
                storePassword = claveFirma
                keyPassword = claveFirma
                keyAlias = KeyStore.getInstance("PKCS12").run {
                    archivoFirma.inputStream().use { load(it, claveFirma.toCharArray()) }
                    aliases().nextElement()
                }
            }
        }
    }
    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("propia")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
    buildFeatures { compose = true }
    // No incrusta en el APK la lista de dependencias cifrada para Google.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(project(":core"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
