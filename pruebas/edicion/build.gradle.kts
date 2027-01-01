plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
// Solo para las pruebas: nunca se publica. Se llama como la edición de verdad para que la galería la busque.
android {
    namespace = "dev.ktools.edicionprueba"
    compileSdk = 36
    defaultConfig { applicationId = "io.github.bolkan009.alkoba.edicionk"; minSdk = 26; targetSdk = 35; versionCode = 1; versionName = "prueba" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
