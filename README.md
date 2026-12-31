# Alkoba

*Antes, Ktools.*

**Herramientas básicas para Android que no te espían.** Sin internet, sin anuncios, sin telemetría y de código
abierto. Ya están la **Galería** y **Archivos**. Si quieres ver tu PC o tu NAS, hay un complemento aparte: **Red**.

| Fotos | Editor | Privacidad | Temas |
|---|---|---|---|
| ![Fotos por día](docs/capturas/fotos.jpg) | ![Recortar y ajustar una foto](docs/capturas/editor.jpg) | ![Fotos con ubicación](docs/capturas/privacidad.jpg) | ![Ajustes de apariencia](docs/capturas/temas.jpg) |

*Capturas de un Android virtual con imágenes inventadas.*

## Archivos 1.0

Un explorador de archivos que no puede enviar nada a ningún lado y que cuida de no perder nada.

- **Nada se sobrescribe ni se borra sin red:** tiene papelera propia (7, 30 o 90 días, o sin caducidad), con *Deshacer*.
  Lo que se reemplaza también va a la papelera
- **Copias comprobadas:** cada copia se vuelve a leer y se compara su huella SHA-256. Al mover entre memorias, el original
  solo se borra si coinciden
- **Mapa del espacio:** todo en rectángulos a escala; toca una carpeta para entrar en ella
- **Comparar carpetas:** qué falta en cada una y qué no es igual, leyendo el contenido y no solo la fecha, y copiar lo que falta
- **Espacio:** qué ocupa cada tipo y cada carpeta, archivos grandes, duplicados idénticos y carpetas vacías
- Pestañas, y dos paneles en tabletas y en horizontal
- **Dos estilos:** el Original, de puntos, y el Clásico, con los iconos y barras de siempre en Android y los colores de tu fondo de
  pantalla (Android 12 o posterior). Aparte se eligen el tema y la letra: Puntos, la de tu teléfono o Roboto. Hay un tema de alto contraste
- Asa para recorrer carpetas largas y tirar hacia abajo para actualizar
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
- **PC o NAS:** con la extensión Alkoba Red, que se activa desde la propia app y no añade otro icono. Archivos sigue sin permiso de internet
- Tarjeta SD y USB en Android 11 o posterior; en versiones anteriores Android puede no dejar escribir en ellas

**Lo que no hace:** no crea RAR ni 7z, no abre los RAR sólidos del formato antiguo (RAR4) y no conecta por sí misma con nubes ni con la red local, porque
eso exigiría el permiso de internet.

Permisos: acceso a todos los archivos (su función), notificaciones y servicio en primer plano (avance de copias largas),
huella (bloqueo opcional), vibración (sentir el peso de lo que arrastras) e instalar APK (solo abre el instalador de Android, que
siempre pregunta; también sirve para activar la extensión Red, que viene dentro).

## Red 1.0

El complemento que conecta Archivos con tu PC, tu NAS o un servidor. Es la única app de Alkoba con permiso de internet, y no pide ningún otro.

- Carpetas de Windows y NAS (SMB 2 y 3), SSH (SFTP) y WebDAV
- Solo se conecta a los servidores que añadas. Las contraseñas se guardan cifradas con una llave que no sale del teléfono
- Comprueba que el servidor es el de siempre: en SSH, y en WebDAV con certificado propio, enseña su huella y avisa si cambia
- Un archivo que ya existía solo se reemplaza cuando el nuevo ha llegado entero
- También funciona desde el selector de archivos de Android, para abrir o guardar en el NAS desde otras apps

## Alkoba Galería 1.0

**[Descargar Alkoba Galería](../../releases)** (sin cuenta de GitHub)

- **Buscar el texto de tus fotos:** escribe `factura` y encuentra capturas, recibos y documentos que lo digan. Se lee dentro
  del teléfono y hay que activarlo. También puedes leer y copiar el texto de una sola foto
- **Buscar por lo que se ve:** escribe `perro en la playa` y salen las fotos parecidas. Necesita un
  [paquete opcional de 147 MB](../../releases/tag/paquete-descripcion-1) que descargas con tu navegador. No reconoce caras
- **A tu gusto desde el principio:** al instalar eliges el estilo Original o el Clásico, parecido a las apps de siempre, y
  la letra: Puntos, la de tu teléfono o Roboto. Se puede cambiar en Ajustes
- Fotos y videos por día y por álbum, con la fecha en que se tomaron aunque los hayas copiado de otro teléfono
- **Qué revela este archivo:** muestra si una foto o video lleva tu ubicación, y también la cámara y la fecha.
  Si no se puede comprobar, lo dice en vez de darte falsa tranquilidad
- **Privacidad:** revisa toda tu galería, dice cuántas fotos y videos llevan tu ubicación y la borra de los
  originales. Solo cambia esos bytes: la imagen queda idéntica, con su fecha y su cámara
- Comparte fotos sin ubicación ni datos ocultos
- **Bóveda:** cifra fotos y videos con una contraseña en la carpeta que elijas. Sigue ahí si desinstalas la app, y
  copiar esa carpeta es tu copia de seguridad
- **Editor:** recorta, gira, refleja y ajusta brillo, contraste y color. Guarda una copia, nunca toca el original
- **Limpieza rápida:** repasa un mes deslizando, a la izquierda para borrar y a la derecha para conservar. Se puede
  deshacer, nada se borra hasta que lo confirmas y recuerda lo que ya revisaste
- **Prestar teléfono:** enseña solo las fotos que elijas. Para salir hace falta tu huella, rostro o PIN
- **Tapar** caras, placas o datos con negro sólido en una copia, y enderezar fotos torcidas
- **Fotos en movimiento:** reproduce el video que llevan dentro (formato de Google y Samsung; Huawei, sin comprobar)
- **Orden:** mover fotos entre álbumes, crear y ocultar álbumes, etiquetas y copias exactas repetidas
- Leer códigos QR de una foto, presentación y fondo de pantalla
- Otras apps pueden abrir fotos con la Galería o pedirle una, que se entrega sin ubicación ni datos ocultos
- Bloqueo con huella, rostro o PIN, que también la oculta en las apps recientes
- **Temas:** Puntos, Medianoche, Bosque, Arena, Lila, Cerezo, Clásico o los colores de tu teléfono (Android 12+), en claro u
  oscuro, con negro puro opcional
- Favoritos, con su propio álbum. En Ajustes puedes guardar un archivo con favoritos, etiquetas y tema para
  recuperarlos si reinstalas
- Gestos: pellizca para cambiar cuántas fotos caben por fila, desliza hacia abajo para cerrar una foto y arrastra el
  asa lateral para saltar entre meses
- Búsqueda por nombre, álbum, etiqueta, tipo y fecha: `viaje julio 2021`
- Filtro de solo favoritos, también dentro de cada álbum
- **Informe de fallos** que se queda en tu teléfono, sin nombres de archivos. Tú decides si lo compartes
- Papelera en Android 11 o posterior. En versiones anteriores el borrado es definitivo, y la app lo avisa
- Funciona sin servicios de Google, desde Android 8

## Privacidad que puedes comprobar

- **Ni Galería ni Archivos declaran el permiso `INTERNET`.** Solo lo tiene Red, que es opcional y va aparte. Cada compilación revisa el APK y falla si alguna librería lo agrega.
- Las fotos JPEG y PNG se limpian sin perder calidad. Los demás formatos, como HEIC y WebP, se convierten a JPEG.
- Los videos MP4, MOV y 3GP se comparten sin ubicación, y los GIF sin comentarios ni datos ocultos. Un video puede
  conservar otros datos, como la fecha. Si algo no se puede limpiar, la app avisa antes de compartirlo.
- El bloqueo impide abrir la app, pero **no cifra tus fotos**: otras apps con permiso pueden seguir leyéndolas. Ocultar
  un álbum tampoco las protege. Para eso está la bóveda.
- **Prestar teléfono** protege mejor si aceptas fijar la app cuando Android lo pida. Sin eso, la otra persona puede salir
  a la pantalla de inicio y abrir otras apps.
- La bóveda usa AES-256-GCM y PBKDF2 con 600 000 vueltas. **Si olvidas la contraseña, nadie puede recuperar las
  fotos.** Antes de ofrecerte borrar el original, comprueba que la copia cifrada se puede leer. Nadie externo ha
  auditado este código todavía: guarda otra copia de lo que no puedas perder.
- Permiso de ubicación de fotos (`ACCESS_MEDIA_LOCATION`): solo se pide en la pestaña
  Privacidad o si tocas *Comprobar* en los detalles.
- Borrar la ubicación de los originales funciona con JPEG, HEIC, AVIF, MP4 y MOV. En las fotos en movimiento avisa de que no revisa el video interno.
- Guarda en el teléfono únicamente tus ajustes, favoritos y etiquetas, qué fotos decidiste conservar, los últimos cierres inesperados, un índice de fechas y si cada archivo tiene ubicación (nunca cuál).
- Si activas la búsqueda de texto, también guarda lo que leyó en cada foto. Queda en el espacio privado de la app, **sin
  cifrar por la app**, e incluye los álbumes ocultos, que no salen en los resultados. Se borra al apagarla.
- Con el paquete opcional guarda, de la misma forma, 768 números que resumen cada foto. Al quitarlo se borran.
- La app no descarga el paquete: abre el enlace en tu navegador, y solo acepta un archivo idéntico al publicado.
- Dependencias: AndroidX, Jetpack Compose, las corrutinas de Kotlin y ZXing (Apache 2.0) para leer QR,
  ONNX Runtime (MIT) para ejecutar los modelos y dos modelos de PaddleOCR (Apache 2.0) para leer texto. El paquete
  opcional lleva SigLIP 2 de Google (Apache 2.0). ONNX Runtime se
  queda en la 1.22: las versiones más nuevas para Android piden internet e incluyen telemetría.
- Archivos usa además zip4j, libarchive y XZ para los archivos comprimidos, y la API de Shizuku. Red usa smbj, JSch y OkHttp.

## Probar

Descarga el APK desde [Releases](../../releases). Desde la 1.0 todas llevan la misma firma y se instalan encima de la
anterior. Las que se llamaban Ktools (hasta la 0.12) son otra app para el teléfono: guarda *Ajustes → Copia de ajustes* en la
vieja, restáurala en la nueva y desinstala la vieja. Tus fotos y tu bóveda no se borran.

Cada cambio en la app se prueba solo en Android 10, 12 y 15 virtuales.

## Más

[Hoja de ruta](docs/HOJA_DE_RUTA.md) · [Qué aprendimos de otras galerías](docs/APRENDIZAJES.md) ·
[Avisar de un error](../../issues/new/choose)

**Compilar en tu computadora:** abre esta carpeta en Android Studio y pulsa Run.

## Licencia

Código: GPLv3 (`LICENSE`). Fuentes Doto y Roboto: SIL OFL 1.1 (carpeta `licencias`). Modelos de PaddleOCR: Apache 2.0.
Se preparan con `modelos/preparar_texto.py`.
