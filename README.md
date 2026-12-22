# Ktools

Herramientas básicas para Android, sin telemetría y de código abierto. La primera es la **Galería**.

## Galería 0.1

- Fotos y videos por fecha, y por álbum
- Visor con zoom y reproductor de video
- Selección múltiple, compartir y borrar
- Papelera en Android 11 o posterior. En versiones anteriores el borrado es definitivo y la app lo avisa
- Funciona sin servicios de Google, desde Android 8

## Privacidad

- **No declara el permiso `INTERNET`.** La compilación automática falla si alguna librería lo agrega.
- Sin anuncios, analítica ni reportes de errores.
- Las fotos JPEG y PNG se comparten sin EXIF, GPS, XMP ni comentarios, y sin perder calidad.
  Los demás formatos (HEIC, WebP) se convierten a JPEG.
- **Los videos y GIF se comparten sin limpiar.** La app avisa antes de hacerlo.
- Dependencias: solo AndroidX, Jetpack Compose y las corrutinas de Kotlin.

Lo que no puede hacer: impedir que otras apps con permiso (Google Fotos, la galería del fabricante) lean las
mismas fotos.

## Compilar

**En Android Studio:** abre esta carpeta y pulsa Run.

**En GitHub:** sube el contenido de esta carpeta, incluida `.github`, a un repositorio. En *Actions*, abre la
última ejecución y descarga `ktools-galeria-apk`. Es un APK de prueba: cada compilación lleva una firma distinta,
así que para actualizar hay que desinstalar la anterior. Tus fotos no se borran al desinstalar.

## Estructura

- `core`: tema y tipografía compartidos por todas las apps
- `galeria`: la app

## Pendiente

Bloqueo biométrico, bóveda cifrada, limpieza de videos, GIF animados, búsqueda local.

Antes de publicar: cambia `applicationId` en `galeria/build.gradle.kts` (después ya no se puede) y crea una clave
de firma propia.

## Licencia

Código: GPLv3 (`LICENSE`). Fuente Doto: SIL OFL 1.1 (`licencias/Doto-OFL.txt`).
