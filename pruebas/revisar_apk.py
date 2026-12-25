"""Falla si un APK pide permisos nuevos, abre puertas nuevas a otras apps o lleva opciones inseguras.
Uso: revisar_apk.py app.apk [--depuracion]"""
import glob, os, re, subprocess, sys

APP, CODIGO = "io.github.bolkan009.alkoba.galeria", "dev.ktools.galeria"
P = "android.permission."
# Cualquier permiso que no esté aquí detiene la compilación, también si lo añade una biblioteca.
PERMISOS = {P + p for p in (
    "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_VISUAL_USER_SELECTED", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE",
    "ACCESS_MEDIA_LOCATION", "USE_BIOMETRIC")} | {f"{APP}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"}
# Lo que otras apps pueden abrir. El último solo lo puede llamar el sistema, y se comprueba.
EXPORTADOS = {f"{CODIGO}.MainActivity": None, f"{CODIGO}.VerActivity": None, f"{CODIGO}.ElegirActivity": None,
              "androidx.profileinstaller.ProfileInstallReceiver": P + "DUMP"}

apk, depuracion = sys.argv[1], "--depuracion" in sys.argv
aapt2 = sorted(glob.glob(os.environ["ANDROID_HOME"] + "/build-tools/*/aapt2"), key=lambda r: [int(n) for n in re.findall(r"\d+", r.split("/")[-2])])[-1]


def aapt(*a): return subprocess.run([aapt2, "dump", *a], capture_output=True, text=True, check=True).stdout


fallos = []
permisos = set(re.findall(r"uses-permission(?:-sdk-23)?: name='([^']+)'", aapt("permissions", apk)))
if not permisos: fallos.append("no pude leer los permisos")
if permisos - PERMISOS: fallos.append(f"permisos nuevos: {sorted(permisos - PERMISOS)}")

elementos = []
for linea in aapt("xmltree", "--file", "AndroidManifest.xml", apk).splitlines():
    if m := re.match(r"\s*E: ([\w-]+)", linea): elementos.append((m[1], {}))
    elif (m := re.match(r'\s*A: (?:\S*:)?(\w+)(?:\(0x\w+\))?=(?:"([^"]*)"|(\S+))', linea)) and elementos:
        elementos[-1][1][m[1]] = m[2] if m[2] is not None else m[3]
app = next(a for e, a in elementos if e == "application")
if app.get("allowBackup") != "false": fallos.append("permite copias de seguridad automáticas")
if "dataExtractionRules" not in app: fallos.append("sin reglas de copia entre teléfonos")
if (app.get("debuggable") == "true") != depuracion: fallos.append(f"debuggable={app.get('debuggable')}")
exportados = {a["name"]: a.get("permission") for e, a in elementos
              if e in ("activity", "activity-alias", "service", "receiver", "provider") and a.get("exported") == "true"}
if exportados != EXPORTADOS: fallos.append(f"componentes abiertos a otras apps: {exportados}")

print("permisos:", *sorted(permisos), sep="\n  ")
print("abiertos a otras apps:", *sorted(exportados), sep="\n  ")
for f in fallos: print(f"::error::{os.path.basename(apk)}: {f}")
sys.exit(bool(fallos))
