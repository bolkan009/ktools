# Paquetes de temas

Un paquete es una app aparte que solo aporta aspecto: temas del campo de puntos, marcos dibujados y una carta. No contiene código que Alkoba ejecute. Si falta o no se entiende, la app sigue con su propio tema.

La app que lo lee tiene que comprobar antes el certificado con el que está firmado. `core/…/Paquete.kt` lee el contenido, pero no sabe de quién viene.

## Lo que ofrece

Un proveedor de solo lectura con estos archivos y ninguno más:

| Archivo | Obligatorio | Límite |
|---|---|---|
| `paquete.json` | sí | 256 KB |
| `marcos/<pieza>-<1 a 3>.png` | no | 2 MB y 2048 px por lado |
| `carta.txt` | no | 16 KB, UTF-8 |

Piezas: `tarjeta`, `ancho`, `boton`, `barra`, `circulo`, `flecha`, `firma`. Son blancas sobre transparente y las tiñe el tema. Las esquinas de 58 px no se estiran.

## paquete.json

```json
{
  "version": 1,
  "id": "mi_paquete",
  "temas": [{
    "id": "ejemplo",
    "nombre": { "es": "Ejemplo", "en": "Example" },
    "interfaz": {
      "fondo": "#101010", "tinta": "#ffffff", "sobreTinta": "#000000", "pieza": "#202020", "suave": "#aaaaaa",
      "media": "#bbbbbb", "claro": "#cccccc", "linea": "#777777", "rotulo": "#dddddd"
    },
    "muestra": ["#ffffff", "#aaaaaa", "#777777"],
    "base": 0.13,
    "canales": { "titulo": "#ffffff", "ac": "#aaaaaa", "ico": "#ffffff" }
  }]
}
```

Opcionales: `aurora` (true), `sombras` (dos colores, activan los fallos de imagen), `franja` (hasta 12 colores que se funden en títulos y botones) y `clasica` (9 colores para las pantallas clásicas, en el orden de `Tonos`).

### Canales

Obligatorios: `titulo`, `ac`, `ico`. Si falta otro, toma el del más parecido:

| Canal | Qué pinta | Si falta |
|---|---|---|
| `vivo` | El punto que piensa y acompaña | `ac` |
| `malla` | La trama de fondo y la onda | `ico` |
| `archivo` | Cada archivo | `ico` |
| `trama` | La imagen de un archivo abierto | `ico` |
| `bolsillo` | Los archivos que viajan contigo | `ico` |
| `choque` | Comparar dos archivos | `ac` |
| `estrella` | Los favoritos | `titulo` |
| `marea` | La regla de fechas | `ac` |
| `pc` | El punto del ordenador | `vivo` |
| `linea` | Los marcos | el color fijo `linea` |

### Colores

- **Fijo:** `"#rrggbb"`.
- **Rueda:** `{"rueda": {"x": 1, "y": 0.5, "t": -30, "fase": 60, "ondaT": 0, "desde": 0.05}}`. Son grados de tono por dp, por segundo y por paso de onda. `fase` y `ondaT` solo cuentan donde la onda es más fuerte que `desde`.
- **Reglas:** una lista en la que gana la primera que se cumple. El último elemento es el color por defecto: `[{"si": {"onda": {"menor": 0.1}}, "color": "#777777"}, "#ffffff"]`.

En `si` se puede usar `onda`, `fase`, `dy`, `lejos` (dy sin signo), `brillo`, `parte`, `azar` (con `ritmo`, cambios por segundo) y `tipo`. Todos menos `tipo` llevan `mayor`, `menor` o los dos. `onda`, `fase`, `dy` y `lejos` solo tienen valor en `malla`; `brillo`, en `trama`; `parte` y `tipo`, en `archivo`.
