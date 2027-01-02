import java.security.KeyStore

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
// La firma llega por variables de entorno. Nunca se guarda en el repositorio.
val archivoFirma = System.getenv("FIRMA_ARCHIVO")?.let(::File)?.takeIf { it.isFile }
val claveFirma: String? = System.getenv("FIRMA_CLAVE")

// La limpieza de fotos y el cifrado de la bóveda son los mismos de la Galería, ya probados allí. Se toman de su código para no tener dos copias.
val deLaGaleria = tasks.register<Sync>("deLaGaleria") {
    from("../galeria/src/main/java") {
        listOf("LectorExif", "LimpiadorMetadatos", "BorradorUbicacion", "RastroVideo", "Heif", "Cifrado").forEach { include("dev/ktools/galeria/$it.kt") }
    }
    into(layout.buildDirectory.dir("deLaGaleria"))
}
tasks.named("preBuild") { dependsOn(deLaGaleria) }

android {
    namespace = "dev.ktools.archivos"
    compileSdk = 36
    defaultConfig {
        // Provisional: cámbialo antes de publicar, después ya no se puede.
        applicationId = "io.github.bolkan009.alkoba.archivos"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "2.1.1"
        // La de :red, para saber si la extensión que viene dentro es más nueva que la instalada.
        buildConfigField("long", "VERSION_RED", "3L")
        // Los teléfonos de hoy (64 y 32 bits) y los Android virtuales. Cada uno añade más de 1 MB.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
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
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    sourceSets["main"].java.srcDir(layout.buildDirectory.dir("deLaGaleria"))
    buildFeatures {
        compose = true
        aidl = true
        buildConfig = true
    }
    // Comprimida, la biblioteca nativa pesa menos de la mitad en la descarga.
    packaging { jniLibs { useLegacyPackaging = true } }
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
    // R8 deja solo los que se usan.
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("net.lingala.zip4j:zip4j:2.11.5")
    implementation("org.tukaani:xz:1.10") // solo para el índice comprimido de los 7z con contraseña
    // La que se entrega se compila antes con nativo/libarchive.sh, porque lleva correcciones de seguridad que aún no están publicadas. Sin
    // ella, para compilar en casa sin complicaciones, sirve la publicada. El workflow comprueba cuál va dentro del APK.
    val libarchive = file("libs/libarchive.aar")
    if (libarchive.isFile) implementation(files(libarchive))
    else implementation("me.zhanghai.android.libarchive:library:1.1.7") { exclude(group = "androidx.annotation") }
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
}

// libarchive declara que hay que compilar con Android 37 solo porque así se empaquetó: no usa nada de esa versión. Quitar esto al
// subir compileSdk.
tasks.configureEach { if (name.startsWith("check") && name.endsWith("AarMetadata")) enabled = false }
