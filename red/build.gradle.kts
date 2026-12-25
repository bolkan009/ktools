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
    namespace = "dev.ktools.red"
    compileSdk = 36
    defaultConfig {
        applicationId = "io.github.bolkan009.alkoba.red"
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "1.0"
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
    buildFeatures { compose = true }
    packaging { resources { excludes += listOf("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA", "META-INF/*.txt", "META-INF/*.md", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/INDEX.LIST", "META-INF/versions/**", "META-INF/maven/**", "org/bouncycastle/pqc/**", "DebugProbesKt.bin") } }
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
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Carpetas de Windows y NAS, y la lista de las que comparte cada servidor.
    implementation("com.hierynomus:smbj:0.15.0")
    implementation("com.rapid7.client:dcerpc:0.12.13")
    implementation("com.github.mwiede:jsch:2.28.10") // SFTP
    implementation("com.squareup.okhttp3:okhttp:4.12.0") // WebDAV
    // Versiones con correcciones de seguridad de lo que traen las de arriba.
    constraints {
        implementation("org.apache.commons:commons-lang3:3.18.0")
        implementation("commons-io:commons-io:2.14.0")
        implementation("com.google.guava:guava:33.7.2-android")
    }
    testImplementation("junit:junit:4.13.2")
}
