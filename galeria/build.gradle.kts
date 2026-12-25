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
    namespace = "dev.ktools.galeria"
    compileSdk = 36
    defaultConfig {
        // Definitivo: si cambia, los teléfonos la tratan como otra app. Va con la cuenta de GitHub porque F-Droid rechaza dominios ajenos.
        // El código conserva el paquete dev.ktools.galeria, que nadie ve.
        applicationId = "io.github.bolkan009.alkoba.galeria"
        minSdk = 26
        targetSdk = 35
        versionCode = 13
        versionName = "1.0.0-rc1"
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
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "reglas.pro")
        }
    }
    buildFeatures { compose = true }
    // El motor de búsqueda es código nativo: un APK por tipo de procesador pesa un tercio. x86_64 es para los emuladores.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }
    packaging { jniLibs.useLegacyPackaging = true } // comprimido: la descarga pesa menos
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
    // Aplica al instalar la lista de código que conviene tener ya compilado (baseline-prof.txt).
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    // Lee códigos QR y de barras. Es Java puro y no pide permisos.
    implementation("com.google.zxing:core:3.5.3")
    // Ejecuta los modelos de búsqueda. No subir de versión sin revisar: las más nuevas añaden permiso de internet y telemetría.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    testImplementation("com.microsoft.onnxruntime:onnxruntime:1.22.0")
    testImplementation("junit:junit:4.13.2")
}
