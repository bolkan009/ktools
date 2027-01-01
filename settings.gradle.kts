pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "Ktools"
include(":core", ":galeria")

// Una edición de mentira, con un tema inventado, para probar cómo se encuentra la de verdad.
include(":edicion-prueba")
project(":edicion-prueba").projectDir = file("pruebas/edicion")
