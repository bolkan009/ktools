# Qué aprendimos de otras galerías libres

Revisado el 22 de diciembre de 2026. Las estrellas son las de GitHub ese día. Solo tomamos ideas, no código.

| Proyecto | Estrellas | Licencia | Lo que hace bien | Lo que evitamos |
|---|---|---|---|---|
| [Aves](https://github.com/deckerst/aves) | 5,693 | BSD-3 | Ordena por la fecha real de la foto; explora metadatos | Edición incómoda, según usuarios |
| [Fossify Gallery](https://github.com/FossifyOrg/Gallery) | 4,061 | GPL-3.0 | Estable y simple | Diseño anticuado, según usuarios |
| [ReFra](https://github.com/IacobIonut01/ReFra) | 3,168 | Apache-2.0 | Diseño moderno, bóveda, búsqueda con IA local | Pide permisos de red; APK de unos 110 MB; errores, según usuarios |

Fuentes: [opiniones en Privacy Guides](https://discuss.privacyguides.net/t/android-photo-gallery-app/42154),
[ficha de ReFra en F-Droid](https://f-droid.org/en/packages/com.dot.gallery) y
[un caso de fechas mal ordenadas](https://community.e.foundation/t/i-found-a-gallery-app-that-organises-photos-by-exif-dates/77178).
Son pocas opiniones: orientan, no son una encuesta.

## Qué cambió por esto

- **Fechas reales** (de Aves): si Android no sabe cuándo se tomó una foto, se lee del archivo o de su nombre.
- **Búsqueda sin IA ni internet**: por nombre, álbum, tipo y fecha.
- **"Qué revela este archivo"**: la idea de los metadatos, pero enfocada en tu privacidad.
- **Menos es más**: ninguna función entra si obliga a pedir internet.

## Lo que piden sus usuarios (23 de diciembre de 2026)

Leímos los títulos y votos de las peticiones y errores en GitHub, ordenados por votos y por comentarios. Los números son
los 👍 de ese día. No leímos cada conversación completa, y quien vota en GitHub no representa a todo el mundo.

| Petición | Dónde | Qué hicimos |
|---|---|---|
| Nube y WebDAV | [Aves 65](https://github.com/deckerst/aves/issues/126) | No: obliga a pedir internet |
| Editor de fotos | [Aves 53](https://github.com/deckerst/aves/issues/17) | Hecho en la 0.6, ampliado en la 0.9 |
| JPEG XL | [Aves 50](https://github.com/deckerst/aves/issues/730) | Pendiente: Android no lo abre por sí mismo |
| Etiquetas | [Fossify 23](https://github.com/FossifyOrg/Gallery/issues/26) | Hecho en la 0.7 |
| Fotos en movimiento | [Fossify 21](https://github.com/FossifyOrg/Gallery/issues/59) | 0.9 |
| Collage | [Fossify 9](https://github.com/FossifyOrg/Gallery/issues/46), [Aves 5](https://github.com/deckerst/aves/issues/1254) | Siguiente |
| Texto sobre fotos | [Fossify 10](https://github.com/FossifyOrg/Gallery/issues/97) | Siguiente |
| Ver solo favoritos en una carpeta | [Fossify 10](https://github.com/FossifyOrg/Gallery/issues/230) | 0.9 |
| Miniaturas lentas | [Fossify 8](https://github.com/FossifyOrg/Gallery/issues/54) | 0.9: menos trabajo al dibujar y al volver a la app |
| Enderezar | [Fossify 7](https://github.com/FossifyOrg/Gallery/issues/249) | 0.9 |
| Volver a la foto que veías | [Fossify 6](https://github.com/FossifyOrg/Gallery/issues/53) | 0.9 |
| Cargar antes la foto siguiente | [Aves 5](https://github.com/deckerst/aves/issues/1413) | 0.9 |
| Tapar partes de una foto | [Fossify 3](https://github.com/FossifyOrg/Gallery/issues/293) | 0.9, con negro sólido |
| Cierre al quitar un permiso | [Fossify](https://github.com/FossifyOrg/Gallery/issues/1196) | 0.9: se conserva lo que ya se veía |

**Limpieza deslizando** viene de apps dedicadas a eso, como [CleanSweep](https://github.com/loopotto/CleanSweep).
**Prestar teléfono** es idea nuestra: no apareció en las listas que revisamos.
