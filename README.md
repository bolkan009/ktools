# Ktools

**Herramientas básicas para Android que no te espían.** Sin internet, sin anuncios, sin telemetría y de código
abierto. La primera es la **Galería**.

| Fotos | Privacidad | Temas | Arena |
|---|---|---|---|
| ![Fotos por día](docs/capturas/fotos.jpg) | ![Fotos con ubicación](docs/capturas/privacidad.jpg) | ![Ajustes de apariencia](docs/capturas/temas.jpg) | ![Galería con el tema Arena](docs/capturas/arena.jpg) |

*Capturas de un Android virtual con imágenes inventadas.*

## Galería 0.5

- Fotos y videos por día y por álbum, con la fecha en que se tomaron aunque los hayas copiado de otro teléfono
- **Qué revela este archivo:** muestra si una foto o video lleva tu ubicación, y también la cámara y la fecha.
  Si no se puede comprobar, lo dice en vez de darte falsa tranquilidad
- **Privacidad:** revisa toda tu galería, dice cuántas fotos y videos llevan tu ubicación y la borra de los
  originales. Solo cambia esos bytes: la imagen queda idéntica, con su fecha y su cámara
- Comparte fotos sin ubicación ni datos ocultos
- Bloqueo con huella, rostro o PIN, que también la oculta en las apps recientes
- **Temas:** Puntos, Medianoche, Bosque, Arena, Lila, Cerezo o los colores de tu teléfono (Android 12+), en claro u
  oscuro, con negro puro opcional
- Favoritos, con su propio álbum. Se guardan solo en el teléfono y se pierden al desinstalar
- Gestos: pellizca para cambiar cuántas fotos caben por fila, desliza hacia abajo para cerrar una foto y arrastra el
  asa lateral para saltar entre meses
- Búsqueda por nombre, álbum, tipo y fecha: `viaje julio 2021`
- Papelera en Android 11 o posterior. En versiones anteriores el borrado es definitivo, y la app lo avisa
- Funciona sin servicios de Google, desde Android 8

## Privacidad que puedes comprobar

- **No declara el permiso `INTERNET`.** Cada compilación revisa el APK y falla si alguna librería lo agrega.
- Las fotos JPEG y PNG se limpian sin perder calidad. Los demás formatos, como HEIC y WebP, se convierten a JPEG.
- Los videos MP4, MOV y 3GP se comparten sin ubicación, y los GIF sin comentarios ni datos ocultos. Un video puede
  conservar otros datos, como la fecha. Si algo no se puede limpiar, la app avisa antes de compartirlo.
- El bloqueo impide abrir la app, pero **no cifra tus fotos**: otras apps con permiso pueden seguir leyéndolas.
- Permiso de ubicación de fotos (`ACCESS_MEDIA_LOCATION`): solo se pide en la pestaña
  Privacidad o si tocas *Comprobar* en los detalles.
- La limpieza funciona con JPEG, MP4 y MOV. En las fotos en movimiento avisa de que no revisa el video interno.
- Guarda en el teléfono únicamente tus ajustes, un índice de fechas y si cada archivo tiene ubicación (nunca cuál).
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
