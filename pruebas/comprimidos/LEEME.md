RAR de prueba tomados del proyecto [libarchive](https://github.com/libarchive/libarchive/tree/v3.8.8/libarchive/test) (licencia BSD), con otro nombre:

- `antiguo.rar`: RAR 4 con carpetas y un enlace. `nuevo.rar`: RAR 5 con cuatro archivos.
- `partido.part1.rar` a `part4.rar`: un solo archivo repartido en cuatro partes.
- `con-clave.rar`: RAR 5 que cifra también los nombres. La contraseña es `password`.

Hechos aquí con RAR 7.00, RAR 5.50 y 7-Zip, con contraseña `clave123` y dentro `año.txt` (3000 líneas): `clave-partes.part*.rar` (RAR 5 en partes),
`clave-guardado.rar` (RAR 5 sin comprimir), `clave-antiguo.rar` (RAR 4) y `clave-nombres.7z`.
