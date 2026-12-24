#!/bin/bash
# Compila la biblioteca que abre RAR, 7z y TAR a partir de su código, y la deja en archivos/libs/libarchive.aar.
#
# La última publicada (1.1.7) lleva libarchive 3.8.8. Este commit del mismo autor lleva la 3.8.12, con las correcciones de seguridad que han
# salido desde entonces. Cuando publique una versión igual o más nueva, basta con pedirla en archivos/build.gradle.kts y borrar esta carpeta.
set -euo pipefail
COMMIT=fd29f8bb5dc25adc3ecacc23f345bb9a1ecd3107
DESTINO=$(cd "$(dirname "$0")/.." && pwd)/archivos/libs
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
cd "$T"
git init -q . && git remote add origin https://github.com/zhanghai/libarchive-android.git
git fetch -q --depth 1 origin "$COMMIT" && git checkout -q FETCH_HEAD
[ "$(git rev-parse HEAD)" = "$COMMIT" ]
git submodule -q update --init --depth 1 # cada una, en el commit exacto que fija el de arriba
bash ./gradlew :library:assembleRelease --no-daemon
mkdir -p "$DESTINO"
cp library/build/outputs/aar/library-release.aar "$DESTINO/libarchive.aar"
ls -l "$DESTINO"
