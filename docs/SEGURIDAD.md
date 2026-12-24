# Seguridad de la Galería

Revisión propia contra [OWASP MASVS](https://mas.owasp.org/MASVS/), el estándar de referencia para apps móviles. Es una
lectura del código con pruebas automáticas, no una auditoría de una empresa externa ni una certificación.

| Grupo | Cómo se cumple |
| --- | --- |
| **Almacenamiento** | Los índices viven en el espacio privado de la app. Nada va a copias en la nube ni pasa a otro teléfono. La app no escribe registros, y el informe de fallos omite los mensajes porque pueden llevar nombres de archivos. |
| **Criptografía** | Solo la de Android: AES-256-GCM, HMAC-SHA256 y PBKDF2 con 600 000 vueltas. Cada archivo de la bóveda tiene sus propias claves, y cualquier cambio, corte o reordenamiento se detecta al abrirlo. |
| **Autenticación** | El bloqueo usa la huella, el rostro o el PIN del teléfono; la app nunca los ve. La bóveda se cierra al salir y rechaza contraseñas fáciles de adivinar. |
| **Red** | No hay: el APK no tiene permiso de internet, y la compilación falla si aparece. |
| **Plataforma** | Solo tres pantallas se abren desde otras apps, y ninguna da paso a la galería. Lo que se comparte es una copia limpia, con permiso de lectura solo para esa copia. Con el bloqueo o la bóveda, la pantalla no sale en capturas ni en Recientes. |
| **Código** | Las fotos y videos se tratan como datos ajenos: los lectores tienen límites y pruebas con archivos dañados y hostiles. Los modelos de búsqueda solo se aceptan si su huella SHA-256 es la publicada. |
| **Compilación** | Las acciones van fijadas a un commit, se comprueba la huella de Gradle y la firma se usa en un trabajo aparte que no ejecuta código de terceros. |
| **Privacidad** | Sin telemetría, cuentas, publicidad ni servicios de Google. La ubicación solo se lee si se pide, y se guarda si la hay, nunca cuál es. |
| **Resistencia a la manipulación** | No se aplica a propósito: ocultar el código o impedir teléfonos con *root* no tiene sentido en software libre. |

## Límites que conviene conocer

- El **bloqueo** protege la app, no las fotos: otra app con permiso para ver fotos las sigue viendo. Para eso está la bóveda.
- La **bóveda** es una carpeta normal. Quien la copie puede probar contraseñas sin límite, y otra app con acceso a los
  archivos podría borrarla. Por eso importan una contraseña larga y tener otra copia.
- Al guardar en la bóveda se borra el original, pero en teoría alguien con herramientas especializadas podría recuperar restos.
- El **texto leído** en las fotos se guarda sin cifrado propio, en el espacio privado de la app. Se borra al desactivar esa búsqueda.
- **Ocultar un álbum** solo lo quita de la vista; no lo protege.
- En Android 11 y anteriores, una app maliciosa con permiso para dibujar sobre otras podría tapar parte de la pantalla.
