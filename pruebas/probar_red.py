"""Conecta Alkoba Red a servidores de verdad (pruebas/servidores.sh), la usa desde Alkoba Archivos y comprueba el disco de los dos lados."""
import hashlib, os, re, shutil, tempfile, time
from manejar import *

PC, S = "10.0.2.2", "/tmp/servidores"  # así ve el emulador al ordenador
RED = "io.github.bolkan009.alkoba.red"


def suma(datos): return hashlib.sha256(datos).hexdigest()
def en_pc(ruta):
    try: return open(f"{S}/{ruta}", "rb").read()
    except OSError: return None


t = tempfile.mkdtemp(); FOTO = os.urandom(7_000_000)
open(f"{t}/grande.bin", "wb").write(FOTO)
os.makedirs(f"{t}/Viaje/día 1"); open(f"{t}/Viaje/día 1/ñandú.txt", "w").write("hola"); open(f"{t}/Viaje/vacio.txt", "w").close()
sh("settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global hide_error_dialogs 1")
sh("svc power stayon true; input keyevent 82")
sh(f"mkdir -p {SD}/Download {SD}/Documents"); 
# Recién arrancado, Android tarda en aceptar archivos en la memoria.
def subir():
    adb("push", f"{t}/grande.bin", f"{SD}/Download/"); adb("push", f"{t}/Viaje", f"{SD}/Download/")
    return hay("Download/grande.bin") and hay("Download/Viaje/día 1/ñandú.txt") and hay("Download/Viaje/vacio.txt")
esperar(subir, 90)
anotar("instalar Alkoba Archivos", "Success" in adb("install", "-r", "apk/alkoba-archivos.apk"))
en_espanol(APP)
sh("cmd uimode night yes"); adb("logcat", "-c"); dar_permiso()


def inicio():
    sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(3)
    if buscar(".*isn.t responding|.*no responde", 1): tocar("Wait|Esperar")


def campo(cual, texto):
    """Escribe en un campo, quitando lo que tuviera."""
    c = [n for n in nodos() if n.get("class") == "android.widget.EditText"]; x, y = centro(c[cual]); sh(f"input tap {x} {y}"); time.sleep(1.2)
    sh("input keyevent 123; input keyevent " + "67 " * 12); sh(f"input text '{texto}'"); time.sleep(.8)
    if "mInputShown=true" in sh("dumpsys input_method"): atras()


inicio(); bienvenida()
inicio(); hasta("PC o NAS")
anotar("sin Alkoba Red, explica qué falta", bool(buscar(".*extensión de Alkoba Archivos.*"))); foto("01-falta", 0)
sh(f"appops set {APP} REQUEST_INSTALL_PACKAGES allow"); tocar("Activar"); foto("01-instalar", 2)
tocar("(?i)instalar|install", espera=20)
puesta = lambda: "package:" in sh(f"pm path {RED}")
anotar("activar Alkoba Red desde la propia app", esperar(puesta, 40)); foto("01-activada", 2)
if not puesta(): adb("install", "-r", "apk/alkoba-red.apk")
anotar("Alkoba Red no tiene icono", RED not in sh("cmd package query-activities --brief -a android.intent.action.MAIN -c android.intent.category.LAUNCHER"))
if API >= 33: sh(f"cmd locale set-app-locales {RED} --locales es-ES")


def nueva(tipo, direccion, nombre, clave="clave1"):
    tocar("Nueva conexión")
    if tipo: tocar(tipo)
    campo(0, direccion); campo(1, "ana"); campo(2, clave)
    foto(f"02-formulario-{nombre}", 0); bajar(); campo(-1, nombre)
    tocar("Probar y guardar"); time.sleep(3)


# --- Carpetas de Windows ---
inicio(); hasta("PC o NAS"); anotar("se abre Alkoba Red", bool(buscar("Elige conexión", 15))); foto("02-elegir", 0)
nueva(None, f"{PC}:4450", "Samba", "mala")
anotar("contraseña mala: lo dice", bool(buscar("El usuario o la contraseña no son correctos.*", 20))); foto("03-clave-mala", 0)
sh("input swipe 500 700 500 1700 300"); sh("input swipe 500 700 500 1700 300"); campo(2, "clave1"); tocar("Probar y guardar"); time.sleep(4)
if len(nodos()) and not buscar("Samba", 3): foto("03-despues", 0)
anotar("la conexión se queda en Inicio", hasta("Samba")); foto("04-comparte", 2)
anotar("ver lo que comparte el servidor", bool(buscar("comun", 20)) and bool(buscar("lectura", 2)))
tocar("comun"); anotar("ver los archivos del servidor", bool(buscar(r"leeme\.txt", 20))); foto("05-comun", 0)


def ida_y_vuelta(nombre, camino, lado):
    ir(["Download"]); mantener(r"grande\.bin"); tocar("Viaje"); tocar("Copiar"); tocar("Inicio"); hasta(nombre)
    for c in camino: tocar(c)
    buscar(r"leeme\.txt", 20); tocar("Copiar aquí")
    bien = esperar(lambda: (en_pc(f"{lado}/grande.bin") or b"") == FOTO and en_pc(f"{lado}/Viaje/día 1/ñandú.txt") == b"hola" and en_pc(f"{lado}/Viaje/vacio.txt") == b"", 60)
    anotar(f"{nombre}: copiar del teléfono al servidor", bien, "" if bien else str(os.listdir(f"{S}/{lado}"))); foto(f"06-subido-{nombre}", 2)
    anotar(f"{nombre}: no quedan restos", not [f for _, _, fs in os.walk(f"{S}/{lado}") for f in fs if "alkparte" in f])
    tocar("Nueva carpeta"); escribir("Nueva1"); tocar("Crear", -1); anotar(f"{nombre}: crear carpeta", esperar(lambda: os.path.isdir(f"{S}/{lado}/Nueva1")))
    time.sleep(1); mantener("Nueva1"); tocar("Renombrar"); escribir("Otra1"); tocar("Renombrar", -1); anotar(f"{nombre}: renombrar", esperar(lambda: os.path.isdir(f"{S}/{lado}/Otra1")))
    buscar(r"Otra1"); mantener(r"grande\.bin"); tocar("Viaje"); tocar("Copiar"); tocar("Memoria interna", espera=3); hasta("Documents"); tocar("Crear"); tocar("Nueva carpeta"); escribir(nombre); tocar("Crear", -1); time.sleep(1)
    if not hay(f"Documents/{nombre}"): sh(f"mkdir -p {SD}/Documents/{nombre}")
    hasta(nombre); tocar("Copiar aquí")
    bien = esperar(lambda: hay(f"Documents/{nombre}/grande.bin") and hay(f"Documents/{nombre}/Viaje/vacio.txt"), 60)
    anotar(f"{nombre}: copiar del servidor al teléfono", bien and huella(f"Documents/{nombre}/grande.bin") == suma(FOTO) and leer(f"Documents/{nombre}/Viaje/día 1/ñandú.txt") == "hola")
    inicio(); hasta(nombre)
    for c in camino: tocar(c)
    buscar(r"leeme\.txt", 20); mantener("Viaje"); tocar("Borrar"); tocar("Borrar", -1); anotar(f"{nombre}: borrar", esperar(lambda: not os.path.exists(f"{S}/{lado}/Viaje")) and en_pc(f"{lado}/leeme.txt") is not None)


ida_y_vuelta("Samba", ["comun"], "comun")
inicio(); hasta("Samba"); tocar("lectura"); time.sleep(3); tocar("Nueva carpeta"); escribir("No"); tocar("Crear", -1); time.sleep(3); foto("07-solo-lectura", 0)
anotar("en una carpeta de solo lectura no se escribe", not os.path.exists(f"{S}/lectura/No"))

# --- SSH ---
inicio(); hasta("PC o NAS"); nueva("SSH", f"{PC}:2222", "Servidor")
anotar("SSH: pide confirmar el servidor", bool(buscar("¿Es tu servidor.", 20)) and bool(buscar("SHA256:.*", 2))); foto("08-huella", 0); tocar("Confiar"); time.sleep(4)
ida_y_vuelta("Servidor", [], "sftp")

# --- WebDAV ---
inicio(); hasta("PC o NAS"); nueva("WebDAV", f"http://{PC}:8080", "Nube"); time.sleep(3); foto("09-webdav", 0)
ida_y_vuelta("Nube", [], "dav")

# --- El servidor se apaga ---
os.system("sudo pkill -f 'addr :8080'"); time.sleep(2); inicio(); hasta("Nube")
anotar("servidor apagado: lo explica", bool(buscar("(No se pudo conectar|Could not connect).*", 40))); foto("10-apagado", 0)

# --- Nadie más puede pedir una conexión por la puerta de Alkoba Archivos ---
sh("input keyevent 3"); sh(f"am start -a {RED}.ELEGIR -p {RED}"); time.sleep(2)
anotar("otras apps no pueden pedir conexiones", not buscar("Elige conexión", 2))
sh(f"am start -W -n {RED}/dev.ktools.red.MainActivity"); time.sleep(2); foto("11-lista", 0)
anotar("la lista de conexiones", bool(buscar("Samba")) and bool(buscar("Servidor", 1)) and bool(buscar("Nube", 1)))
tocar("Más opciones"); tocar("Quitar"); tocar("Quitar", -1); time.sleep(1); anotar("quitar una conexión", len(buscar("Samba|Servidor|Nube")) == 2)
sh("cmd uimode night no"); time.sleep(2); foto("12-claro")
terminar()
