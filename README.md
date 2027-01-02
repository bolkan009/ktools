# Alkoba

*Antes, Ktools.*

**Herramientas básicas para Android que no te espían.** Sin internet, sin anuncios, sin telemetría y de código
abierto. La primera es la **Galería**.

| Fotos | Editor | Privacidad | Temas |
|---|---|---|---|
| ![Fotos por día](docs/capturas/fotos.jpg) | ![Recortar y ajustar una foto](docs/capturas/editor.jpg) | ![Fotos con ubicación](docs/capturas/privacidad.jpg) | ![Ajustes de apariencia](docs/capturas/temas.jpg) |

*Capturas de un Android virtual con imágenes inventadas.*

**[Descargar Alkoba Galería](../../releases)** (sin cuenta de GitHub)

## Alkoba Galería 1.1

- **Campo de puntos:** cada punto es una foto. Pellizca para ir de los álbumes a los años, los meses, los días y la foto
- **Gestos:** mantén una foto y lánzala a un álbum, a Compartir, a Favoritos, al bolsillo o al muro. Cada gesto tiene su botón
- **Muro:** las fotos esperan ahí y nada se borra hasta que lo revisas. Un toque con dos dedos deshace lo último
- **Imán:** mantén una foto hasta cerrar el círculo y se acercan las del mismo momento, para moverlas o compartirlas juntas. Junta dos dedos y jala más
- **Elegir varias:** mantén una foto y suelta pronto; luego toca otras o desliza de lado
- **Como lista:** la vista de siempre, con selección de varias fotos y orden por nombre o tamaño, sigue en *Más → Ver como lista*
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
- **Temas:** oscuro, claro o automático. *Alkoba, edición K*, la misma app de temas de Alkoba Archivos, añade los demás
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

- **No declara el permiso `INTERNET`.** Cada compilación revisa el APK y falla si alguna librería lo agrega.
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
