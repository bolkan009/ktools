# Ktools

**Herramientas básicas para Android que no te espían.** Sin internet, sin anuncios, sin telemetría y de código
abierto. La primera es la **Galería**.

| Fotos | Qué revela | Video | Buscar |
|---|---|---|---|
| ![Fotos por día](docs/capturas/fotos.jpg) | ![Datos que revela una foto](docs/capturas/detalles.jpg) | ![Reproductor de video](docs/capturas/video.jpg) | ![Búsqueda](docs/capturas/buscar.jpg) |

*Capturas de un Android virtual con imágenes inventadas.*

## Galería 0.2

- Fotos y videos por día y por álbum, con la fecha en que se tomaron aunque los hayas copiado de otro teléfono
- **Qué revela este archivo:** muestra si una foto o video lleva tu ubicación, y también la cámara y la fecha.
  Si no se puede comprobar, lo dice en vez de darte falsa tranquilidad
- Comparte fotos sin ubicación ni datos ocultos
- Bloqueo con huella, rostro o PIN, que también la oculta en las apps recientes
- Búsqueda por nombre, álbum, tipo y fecha: `viaje julio 2021`
- Papelera en Android 11 o posterior. En versiones anteriores el borrado es definitivo, y la app lo avisa
- Funciona sin servicios de Google, desde Android 8

## Privacidad que puedes comprobar

- **No declara el permiso `INTERNET`.** Cada compilación revisa el APK y falla si alguna librería lo agrega.
- Las fotos JPEG y PNG se limpian sin perder calidad. Los demás formatos, como HEIC y WebP, se convierten a JPEG.
- **Los videos y GIF se comparten sin limpiar.** La app avisa antes de hacerlo.
- El bloqueo impide abrir la app, pero **no cifra tus fotos**: otras apps con permiso pueden seguir leyéndolas.
- Permiso de ubicación de fotos (`ACCESS_MEDIA_LOCATION`): solo se pide si tocas *Comprobar* en los detalles.
- Guarda en el teléfono únicamente tus ajustes y un índice de fechas.
- Dependencias: solo AndroidX, Jetpack Compose y las corrutinas de Kotlin.

## Probar

En [Actions](../../actions/workflows/compilar.yml), abre la última ejecución correcta y descarga `ktools-galeria-apk`
(hay que iniciar sesión en GitHub). Es un APK de prueba: cada compilación lleva una firma distinta, así que hay que
desinstalar la anterior. Tus fotos no se borran.

Cada cambio en la app se prueba solo en Android 10, 12 y 15 virtuales.

## Más

[Hoja de ruta](docs/HOJA_DE_RUTA.md) · [Qué aprendimos de otras galerías](docs/APRENDIZAJES.md) ·
[Avisar de un error](../../issues/new/choose)

**Compilar en tu computadora:** abre esta carpeta en Android Studio y pulsa Run.

## Licencia

Código: GPLv3 (`LICENSE`). Fuente Doto: SIL OFL 1.1 (`licencias/Doto-OFL.txt`).
