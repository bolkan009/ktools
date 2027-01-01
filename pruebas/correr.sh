#!/bin/bash
# Las dos pruebas, una tras otra: primero el campo de puntos, que empieza con la app recién instalada.
api=$1; salida=capturas/api$api; mal=0
if [ "$SOLO" != visor ]; then venv/bin/python pruebas/probar_puntos.py "$api" "$salida-puntos" || mal=1; adb uninstall io.github.bolkan009.alkoba.galeria > /dev/null 2>&1; fi
if [ "$SOLO" != puntos ]; then venv/bin/python pruebas/probar.py "$api" medios "$salida" || mal=1; fi
exit $mal
