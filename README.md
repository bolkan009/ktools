# Alkoba

**No eres el producto.** *Antes, Ktools.*

**Herramientas básicas para Android que no te espían.** Sin internet, sin anuncios, sin telemetría y de código
abierto. Ya están la **Galería** y **Archivos**. Si quieres ver tu PC o tu NAS, hay un complemento aparte: **Red**.

| Fotos | Privacidad | Temas | Arena |
|---|---|---|---|
| ![Fotos por día](docs/capturas/fotos.jpg) | ![Fotos con ubicación](docs/capturas/privacidad.jpg) | ![Ajustes de apariencia](docs/capturas/temas.jpg) | ![Galería con el tema Arena](docs/capturas/arena.jpg) |

*Capturas de un Android virtual con imágenes inventadas.*

## Archivos 0.4

Un explorador de archivos que no puede enviar nada a ningún lado y que cuida de no perder nada.

- **Nada se sobrescribe ni se borra sin red:** tiene papelera propia (7, 30 o 90 días, o sin caducidad), con *Deshacer*.
  Lo que se reemplaza también va a la papelera
- **Copias comprobadas:** cada copia se vuelve a leer y se compara su huella SHA-256. Al mover entre memorias, el original
  solo se borra si coinciden
- **Mapa del espacio:** todo en rectángulos a escala; toca una carpeta para entrar en ella
- **Comparar carpetas:** qué falta en cada una y qué no es igual, leyendo el contenido y no solo la fecha, y copiar lo que falta
- **Espacio:** qué ocupa cada tipo y cada carpeta, archivos grandes, duplicados idénticos y carpetas vacías
- Pestañas, y dos paneles en tabletas y en horizontal
- Búsqueda que muestra resultados según aparecen, con comodines y filtros de fecha, tamaño y tipo
- ZIP: crear, también con contraseña (AES-256), extraer y mirar dentro sin descomprimir
- RAR y 7z, también con contraseña, y TAR: mirar dentro y extraer. Rechaza los que intentan escribir fuera de su carpeta
- Cifrado de archivos con contraseña (AES-256-GCM), renombrar varios a la vez, favoritos, editor de texto y bloqueo con huella
- **Carpetas cifradas:** lo que mueves dentro se cifra, nombres incluidos, se comprueba y el original se quita. Para ver un
  archivo no se escribe descifrado en ningún sitio, y la carpeta se cierra sola al minuto de salir. El original se borra de forma
  normal: con herramientas de recuperación aún podrían quedar restos en la memoria
- **Datos ocultos de las fotos:** muestra dónde y con qué se tomó. Al compartir, envía una copia sin la ubicación; si no puede
  asegurarlo, avisa antes
- **Otras apps:** abre carpetas de las apps que las ofrecen a Android, como Nextcloud o Termux, y trae archivos sueltos de las demás
- **`Android/data` y `Android/obb`:** opcional y apagado de serie. Necesita [Shizuku](https://shizuku.rikka.app), porque Android cierra esas carpetas
- **PC o NAS:** con el complemento Alkoba Red. Archivos sigue sin permiso de internet
- Tarjeta SD y USB en Android 11 o posterior; en versiones anteriores Android puede no dejar escribir en ellas

**Lo que no hace:** no crea RAR ni 7z, no abre los RAR sólidos del formato antiguo (RAR4) y no conecta por sí misma con nubes ni con la red local, porque
eso exigiría el permiso de internet.

Permisos: acceso a todos los archivos (su función), notificaciones y servicio en primer plano (avance de copias largas),
huella (bloqueo opcional) e instalar APK (solo abre el instalador de Android, que siempre pregunta).

## Red 0.1

El complemento que conecta Archivos con tu PC, tu NAS o un servidor. Es la única app de Alkoba con permiso de internet, y no pide ningún otro.

- Carpetas de Windows y NAS (SMB 2 y 3), SSH (SFTP) y WebDAV
- Solo se conecta a los servidores que añadas. Las contraseñas se guardan cifradas con una llave que no sale del teléfono
- Comprueba que el servidor es el de siempre: en SSH, y en WebDAV con certificado propio, enseña su huella y avisa si cambia
- Un archivo que ya existía solo se reemplaza cuando el nuevo ha llegado entero
- También funciona desde el selector de archivos de Android, para abrir o guardar en el NAS desde otras apps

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

- **Ni Galería ni Archivos declaran el permiso `INTERNET`.** Solo lo tiene Red, que es opcional y va aparte. Cada compilación revisa el APK y falla si alguna librería lo agrega.
- Las fotos JPEG y PNG se limpian sin perder calidad. Los demás formatos, como HEIC y WebP, se convierten a JPEG.
- Los videos MP4, MOV y 3GP se comparten sin ubicación, y los GIF sin comentarios ni datos ocultos. Un video puede
  conservar otros datos, como la fecha. Si algo no se puede limpiar, la app avisa antes de compartirlo.
- El bloqueo impide abrir la app, pero **no cifra tus fotos**: otras apps con permiso pueden seguir leyéndolas.
- Permiso de ubicación de fotos (`ACCESS_MEDIA_LOCATION`): solo se pide en la pestaña
  Privacidad o si tocas *Comprobar* en los detalles.
- La limpieza funciona con JPEG, MP4 y MOV. En las fotos en movimiento avisa de que no revisa el video interno.
- Guarda en el teléfono únicamente tus ajustes, un índice de fechas y si cada archivo tiene ubicación (nunca cuál).
- Dependencias: solo AndroidX, Jetpack Compose y las corrutinas de Kotlin. Archivos usa además zip4j, libarchive y XZ para los
  archivos comprimidos, y la API de Shizuku. Red usa smbj, JSch y OkHttp.

## Probar

En [Actions](../../actions/workflows/compilar.yml), abre la última ejecución correcta y descarga `alkoba-galeria-apk`
(hay que iniciar sesión en GitHub). Es un APK de prueba: cada compilación lleva una firma distinta, así que hay que
desinstalar la anterior. Tus fotos no se borran.

Cada cambio en la app se prueba solo en Android 10, 12 y 15 virtuales.

## Más

[Hoja de ruta](docs/HOJA_DE_RUTA.md) · [Qué aprendimos de otras galerías](docs/APRENDIZAJES.md) ·
[Avisar de un error](../../issues/new/choose)

**Compilar en tu computadora:** abre esta carpeta en Android Studio y pulsa Run.

## Licencia

Código: GPLv3 (`LICENSE`). Fuente Doto: SIL OFL 1.1 (`licencias/Doto-OFL.txt`).
