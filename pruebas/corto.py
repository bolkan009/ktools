"""Maneja la app en un Android virtual, toma capturas y anota lo que falla."""
import io, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from PIL import Image, ImageChops, ImageStat

API, MEDIOS, SALIDA = int(sys.argv[1]), sys.argv[2], sys.argv[3]
APP = "dev.ktools.galeria"
os.makedirs(SALIDA, exist_ok=True)
notas, fallos = [], 0


def adb(*a, binario=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=120)
    return r.stdout if binario else (r.stdout + r.stderr).decode(errors="replace")


def sh(orden): return adb("shell", orden)


def foto(nombre, espera=1.5):
    time.sleep(espera)
    open(f"{SALIDA}/{nombre}.png", "wb").write(adb("exec-out", "screencap", "-p", binario=True))


def nodos():
    for _ in range(4):
        sh("rm -f /sdcard/v.xml; uiautomator dump /sdcard/v.xml")
        t = sh("cat /sdcard/v.xml")
        if "<hierarchy" in t:
            return list(ET.fromstring(t[t.index("<?xml") if "<?xml" in t else t.index("<hierarchy"):].strip()).iter("node"))
        time.sleep(1)
    return []


def buscar(patron, espera=10):
    limite = time.time() + espera
    while True:
        r = [n for n in nodos() if re.fullmatch(patron, n.get("text") or "", re.I)
             or re.fullmatch(patron, n.get("content-desc") or "", re.I)]
        if r or time.time() > limite:
            return r


def centro(n):
    a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
    return (a + c) // 2, (b + d) // 2


def tocar(patron, cual=0, espera=10):
    r = buscar(patron, espera)
    if not r or len(r) <= cual:
        return False
    x, y = centro(r[cual]); sh(f"input tap {x} {y}"); time.sleep(1.2)
    return True


def anotar(que, bien, extra=""):
    global fallos
    fallos += not bien
    notas.append(f"{'BIEN ' if bien else 'FALLA'} {que} {extra}".rstrip()); print(notas[-1], flush=True)


def centro_imagen(nombre):
    """Solo el centro de la pantalla, para que el reloj no cuente como movimiento."""
    im = Image.open(f"{SALIDA}/{nombre}.png").convert("RGB")
    return im.crop((0, int(im.height * .44), im.width, int(im.height * .56)))


def atras(): sh("input keyevent 4"); time.sleep(1.2)


FOTO, TODO = r"(Photo|Foto), .*", r"(Photo|Foto|Video), .*"
ancho, alto = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
sh("settings put global window_animation_scale 0; settings put global transition_animation_scale 0")
sh("svc power stayon true; input keyevent 82")
sh("settings put secure immersive_mode_confirmations confirmed")  # el aviso de pantalla completa tapa la app
sh("settings put global hide_error_dialogs 1")  # avisos de otras apps del emulador
tocar("Wait", espera=3)

adb("push", f"{MEDIOS}/DCIM/Camera", "/sdcard/DCIM/"); adb("push", f"{MEDIOS}/Pictures/Viaje", "/sdcard/Pictures/")
for f in sh("find /sdcard/DCIM/Camera /sdcard/Pictures/Viaje -type f").split():
    sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{f}")
time.sleep(5)
anotar("instalar", "Success" in adb("install", "-r", os.environ["APK"]))
if API >= 33:
    sh(f"cmd locale set-app-locales {APP} --locales es-MX")
sh("cmd uimode night yes"); adb("logcat", "-c")
sh(f"am start -W -n {APP}/.MainActivity"); foto("00-bienvenida", 4)
bienvenida = bool(buscar("Make it yours|Hazla a tu gusto", 15))
tocar("Classic|Clásico"); foto("00-bienvenida-clasica", 1); tocar("System|Del sistema"); foto("00-bienvenida-sistema", 1); tocar("Original"); tocar("Dots|Puntos")
anotar("bienvenida con estilo y letra", bienvenida and tocar("Continue|Continuar")); foto("01-permiso", 3)
anotar("pantalla de permiso", tocar("Allow access|Permitir acceso")); foto("02-dialogo-sistema")
anotar("aceptar permiso", tocar("Allow all|Allow|Permitir todo|Permitir"))
if API < 33: tocar("Allow|Permitir", espera=2)
total = len(buscar(TODO, 45)); foto("03-fotos", 4)
def buscar_fotos(texto):
    tocar("Search|Buscar"); sh(f"input text {texto}"); time.sleep(2); sh("input keyevent 111"); time.sleep(1)
def compartidas():
    return [f for f in sh(f"run-as {APP} find cache/compartir -type f").split() if f.startswith("cache/")]
def original(ruta): return adb("exec-out", "cat", ruta, binario=True)
def en_ajustes(patron):
    """Baja por la pantalla de ajustes hasta que se vea la opción."""
    for _ in range(8):
        r = buscar(patron, 1)
        print("PASO", patron[:12], [n.get("bounds") for n in r], [(n.get("text"), n.get("bounds")) for n in nodos() if n.get("text")][-4:], sh("dumpsys window | grep mCurrentFocus").strip(), flush=True)
        if r and centro(r[0])[1] < alto * .88: return tocar(patron, espera=1)  # más abajo lo taparían los botones de Android
        sh(f"input swipe {ancho//2} {int(alto*.75)} {ancho//2} {int(alto*.45)} 400"); time.sleep(1)
    return False
def pasar_temas(desde, hasta):
    r = buscar("Dots|Puntos|Forest|Bosque|Lilac|Lila", 3); y = centro(r[0])[1] if r else int(alto * .3)
    sh(f"input swipe {int(ancho*desde)} {y} {int(ancho*hasta)} {y} 300"); time.sleep(1)
def abrir_archivo(nombre, patron=FOTO):
    buscar_fotos(nombre); r = buscar(patron, 8)
    if not r:  # un emulador lento puede perder letras al escribir: segundo intento, con captura del primero
        foto(f"no-encontrada-{nombre}", 0); al_inicio(); buscar_fotos(nombre); r = buscar(patron, 8)
    if not r: return False
    cx, cy = centro(r[0]); sh(f"input tap {cx} {cy}"); time.sleep(2)
    return True
def menu(opcion): return tocar("More|Más") and tocar(opcion)
def al_inicio():
    sh(f"am start -n {APP}/.MainActivity"); time.sleep(1)
    for _ in range(5):
        n = {x.get("text") for x in nodos()} | {x.get("content-desc") for x in nodos()}
        if n & {"Albums", "Álbumes"} and n & {"Settings", "Ajustes"} and not n & {"Back", "Atrás"}: break
        atras()
    tocar("Photos|Fotos")
def escribir(campo, texto):
    tocar(campo); sh(f"input text {texto}"); time.sleep(1)
def archivos(patron): return [l for l in sh(f"find /sdcard/DCIM /sdcard/Pictures /sdcard/Documents -name '{patron}' 2>/dev/null").split() if l.startswith("/sdcard")]
# Buscar por lo que se ve, con el paquete opcional
def descripcion():
    al_inicio(); tocar("Settings|Ajustes"); time.sleep(1); return en_ajustes("Choose file|Elegir archivo")
def elegir_archivo(nombre):
    if tocar(nombre + ".*", espera=6): return True
    tocar("Show roots|Mostrar raíces"); tocar("Downloads|Descargas", -1); return tocar(nombre + ".*", espera=6)
sh("mkdir -p /sdcard/Download"); open("falso.zip", "wb").write(b"PK\x05\x06" + bytes(18)); adb("push", "falso.zip", "/sdcard/Download/otro-archivo.zip")
adb("push", f"{MEDIOS}/paquete.zip", "/sdcard/Download/ktools-buscar.zip")
for f in ("otro-archivo", "ktools-buscar"): sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/{f}.zip")
descripcion(); foto("41-paquete-elegir", 2)
anotar("rechaza un archivo que no es el paquete", elegir_archivo("otro-archivo") and bool(buscar("That file could not be used.*|No se pudo usar ese archivo.*", 15))); foto("41-paquete-rechazado")
descripcion(); elegido = elegir_archivo("ktools-buscar"); time.sleep(5); al_inicio(); tocar("Search|Buscar"); sh("input keyevent 111")
anotar("instala el paquete y lee las fotos", elegido and bool(buscar("(Done: you can now describe|Listo: ya puedes describir).*", 400))); foto("41-paquete-listo", 0)
def primera_es(texto, nombre):
    al_inicio(); buscar_fotos(texto); r = buscar(FOTO, 15); time.sleep(2); foto(f"41-describe-{nombre}", 0); r = buscar(FOTO, 2)
    if not r: return False
    cx, cy = centro(r[0]); sh(f"input tap {cx} {cy}"); time.sleep(2); tocar("What this file reveals|Qué revela este archivo"); return bool(buscar(f".*{nombre}.*", 5))
anotar("busca «recibo de compra» por lo que se ve", primera_es("recibo%sde%scompra", "NOTA_"))
anotar("busca «qr code» por lo que se ve", primera_es("qr%scode", "CODIGO"))
al_inicio(); tocar("Settings|Ajustes"); time.sleep(1); en_ajustes("Search by what you see|Buscar por lo que se ve"); foto("41-paquete-borrado", 2)
anotar("se puede quitar el paquete", bool(buscar("Choose file|Elegir archivo", 5)) and not sh(f"run-as {APP} ls files | grep descripcion").strip())
al_inicio(); buscar_fotos("qr%scode"); anotar("sin el paquete ya no busca por lo que se ve", not buscar(FOTO, 3))
sh("rm /sdcard/Download/ktools-buscar.zip /sdcard/Download/otro-archivo.zip")