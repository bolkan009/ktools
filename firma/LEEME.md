# Firma

La firma demuestra que una actualización es tuya. Se crea una sola vez, en tu computadora con Windows.

1. Abre **PowerShell** desde el menú Inicio.
2. Pega esta línea y pulsa Enter:

   ```powershell
   irm https://raw.githubusercontent.com/bolkan009/ktools/archivos/firma/crear-firma.ps1 | iex
   ```

3. Sigue los dos pasos que aparecen. Copian la firma cifrada y su clave para que las pegues en los secretos de GitHub.
4. Copia la carpeta `Documentos/Alkoba-firma` a una USB. **Si la pierdes, no podrás actualizar la app.**

No subas esa carpeta a ningún lado ni la compartas por chat.

## Publicar una versión

1. Sube `versionCode` y `versionName` en `galeria/build.gradle.kts`.
2. Crea una etiqueta con el mismo número, por ejemplo `v0.3.0`. GitHub compila, firma, revisa que no haya permiso
   de internet y publica el APK en *Releases*.
