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
sh(f"am start -W -n {APP}/.MainActivity"); foto("01-permiso", 4)
anotar("pantalla de permiso", tocar("Allow access|Permitir acceso")); foto("02-dialogo-sistema")
anotar("aceptar permiso", tocar("Allow all|Allow|Permitir todo|Permitir"))
if API < 33: tocar("Allow|Permitir", espera=2)
total = len(buscar(TODO, 45)); foto("03-fotos", 4)
anotar("cuadrícula con fotos", total > 5, f"({total} visibles)")

anotar("agrupa por varios días", len(buscar("Yesterday|Ayer", 3)) == 1)
anotar("abrir foto", tocar(FOTO)); foto("04-visor", 3)
x, y = ancho // 2, alto // 2
sh(f"input tap {x} {y} & sleep 0.08; input tap {x} {y}"); foto("05-zoom", 2)
sh(f"input tap {x} {y} & sleep 0.08; input tap {x} {y}"); time.sleep(1.5)
sh(f"input swipe {int(ancho*.85)} {y} {int(ancho*.1)} {y} 200"); foto("06-siguiente", 3)
if not buscar("Back|Atrás", 3): sh(f"input tap {x} {y}"); time.sleep(1)

sh(f"am start -n {APP}/.MainActivity"); time.sleep(1)
for _ in range(4):
    if buscar("Albums|Álbumes", 2): break
    atras(); sh(f"am start -n {APP}/.MainActivity"); time.sleep(1)

videos = [n for n in buscar(TODO) if (n.get("content-desc") or "").startswith("Video")]
if videos:
    cx, cy = centro(videos[0]); sh(f"input tap {cx} {cy}"); time.sleep(2)
    anotar("reproducir video", tocar("Play|Reproducir"))
    foto("08-video-a", 2); foto("09-video-b", 1.5)
    a, b = centro_imagen("08-video-a"), centro_imagen("09-video-b")
    anotar("el video se ve", max(ImageStat.Stat(a).stddev) > 20)
    anotar("el video avanza", ImageChops.difference(a, b).getbbox() is not None)
    sh(f"input tap {ancho // 2} {alto // 3}"); foto("10-video-pausa-a", 1); foto("10-video-pausa-b", 1)
    anotar("el video se pausa", ImageChops.difference(centro_imagen("10-video-pausa-a"),
                                                       centro_imagen("10-video-pausa-b")).getbbox() is None)
    atras()
else: anotar("encontrar el video", False)

anotar("abrir álbumes", tocar("Albums|Álbumes")); foto("11-albumes", 3)
anotar("abrir álbum Viaje", tocar("Viaje")); foto("11-album-abierto", 3); atras()
tocar("Photos|Fotos")

r = buscar(FOTO)
if len(r) > 3:
    (ax, ay), (bx, by) = centro(r[1]), centro(r[2])
    sh(f"input swipe {ax} {ay} {ax} {ay} 900"); time.sleep(1); sh(f"input tap {bx} {by}"); foto("12-seleccion")
    anotar("seleccionar dos", bool(buscar("2", 3)))
    anotar("tocar borrar", tocar("Delete|Borrar")); foto("13-confirmar", 2)
    anotar("confirmar borrado", tocar("Allow|Permitir|Move to trash|Delete|Borrar")); time.sleep(3)
    if API >= 30:
        anotar("abrir papelera", tocar("Trash|Papelera")); foto("14-papelera", 3)
        n = len(buscar(TODO)); anotar("papelera con 2 fotos", n == 2, f"({n})")
        q = buscar(TODO)
        if q:
            cx, cy = centro(q[0]); sh(f"input swipe {cx} {cy} {cx} {cy} 900"); time.sleep(1)
            anotar("tocar restaurar", tocar("Restore|Restaurar"))
            anotar("confirmar restaurar", tocar("Allow|Permitir")); time.sleep(3); foto("15-restaurada")
            n = len(buscar(TODO)); anotar("queda 1 en la papelera", n == 1, f"({n})")
        tocar("Photos|Fotos")
    else:
        foto("14-despues-de-borrar", 2)

def buscar_fotos(texto):
    tocar("Search|Buscar"); sh(f"input text {texto}"); time.sleep(2); sh("input keyevent 111"); time.sleep(1)


buscar_fotos("trasladada"); foto("17-busqueda")
r = buscar(FOTO, 5)
anotar("fecha real de una foto copiada", [n.get("content-desc", "")[-10:] for n in r] == ["2021-07-15"], str([n.get("content-desc") for n in r]))
if r:
    x1, y1 = centro(r[0]); sh(f"input tap {x1} {y1}"); time.sleep(2)
    anotar("abrir detalles", tocar("What this file reveals|Qué revela este archivo"))
    if tocar("Check|Comprobar", espera=3): tocar("Allow|Permitir", espera=3)
    foto("18-detalles", 2)
    if buscar("…", 1):  # se quedó leyendo: guarda qué hace cada hilo
        adb("root"); time.sleep(4); adb("wait-for-device")
        open(f"{SALIDA}/hilos.txt", "w").write(sh(f"debuggerd -j $(pidof {APP})") + "\n=== LOG\n" + adb("logcat", "-d", "-t", "400"))
    anotar("detalles avisan de la ubicación", bool(buscar(r"19\.41\d\d, -99\.13\d\d", 6)))
    tocar("Close|Cerrar")
    anotar("compartir abre el menú del sistema", tocar("Share|Compartir")); foto("07-compartir", 3)
    limpias = sh(f"run-as {APP} find cache/compartir -type f").split()
    limpias = [f for f in limpias if f.startswith("cache/")]
    anotar("se creó copia para compartir", bool(limpias), str(limpias))
    if limpias:
        datos = adb("exec-out", "run-as", APP, "cat", limpias[0], binario=True)
        open(f"{SALIDA}/{os.path.basename(limpias[0])}", "wb").write(datos)
        e = Image.open(io.BytesIO(datos)).getexif()
        anotar("copia sin ubicación ni datos de cámara", len(datos) > 5000 and not e.get_ifd(0x8825) and not e.get(0x10F) and b"SECRETA" not in datos,
               f"({len(datos)} bytes)")
    sh(f"am start -n {APP}/.MainActivity"); time.sleep(2); atras()
    if not buscar("Search|Buscar", 2) and not buscar("trasladada", 2): atras()
tocar("Back|Atrás", espera=3)
buscar_fotos("VID_001"); r = buscar("Video, .*", 5)
if r:
    x1, y1 = centro(r[0]); sh(f"input tap {x1} {y1}"); time.sleep(2)
    tocar("What this file reveals|Qué revela este archivo")
    if tocar("Check|Comprobar", espera=2): tocar("Allow|Permitir", espera=3)
    foto("18-detalles-video", 2)
    anotar("detalles avisan de la ubicación de un video", bool(buscar(r".*19\.41.*99\.13.*|.*may contain.*|.*podría contenerla.*", 6)))
    tocar("Close|Cerrar"); atras()
else: anotar("buscar el video", False)
tocar("Back|Atrás", espera=3)
def compartidas():
    return [f for f in sh(f"run-as {APP} find cache/compartir -type f").split() if f.startswith("cache/")]


for texto, patron, extension in (("VID_001", "Video, .*", ".mp4"), ("MOVIDO", FOTO, ".gif")):
    buscar_fotos(texto); r = buscar(patron, 8)
    if not r:
        anotar(f"buscar {texto}", False); continue
    x1, y1 = centro(r[0]); sh(f"input tap {x1} {y1}"); time.sleep(2)
    anotar(f"compartir {extension}", tocar("Share|Compartir")); foto(f"18-compartir{extension}", 4)
    copias = [f for f in compartidas() if f.endswith(extension)]
    if copias:
        copia = adb("exec-out", "run-as", APP, "cat", copias[0], binario=True)
        ruta = next(f for f in sh("find /sdcard/DCIM/Camera /sdcard/Pictures/Viaje -type f").split() if texto in f)
        fuente = adb("exec-out", "cat", ruta, binario=True)
        if extension == ".mp4":
            anotar("video compartido sin ubicación", b"loci" in fuente and b"loci" not in copia and len(copia) == len(fuente), f"({len(copia)} bytes)")
        else:
            c = Image.open(io.BytesIO(copia))
            anotar("GIF compartido sin comentarios y con movimiento", b"SECRETO" in fuente and b"SECRETO" not in copia and c.n_frames == Image.open(io.BytesIO(fuente)).n_frames)
    else: anotar(f"copia limpia de {extension}", False)
    sh(f"am start -n {APP}/.MainActivity"); time.sleep(2)
    for _ in range(3):
        if buscar("Settings|Ajustes", 1): break
        atras()
buscar_fotos("WA0007"); r = buscar(FOTO, 5)
anotar("fecha tomada del nombre de WhatsApp", [n.get("content-desc", "")[-10:] for n in r] == ["2022-03-10"])
tocar("Back|Atrás", espera=3)

# Revisión de privacidad: borrar ubicaciones de los originales sin tocar nada más
def original(ruta): return adb("exec-out", "cat", ruta, binario=True)
T, V = "/sdcard/DCIM/Camera/TRASLADADA.jpg", "/sdcard/DCIM/Camera/VID_001.mp4"
antes, video_antes = original(T), original(V)
anotar("abrir Privacidad", tocar("Privacy|Privacidad")); foto("21-privacidad")
if not tocar("Check my gallery|Revisar mi galería", espera=3):
    tocar("Allow access|Permitir acceso", espera=2); tocar("Allow|Permitir", espera=3)
    tocar("Check my gallery|Revisar mi galería", espera=3)
hallado = buscar(r"\d+ (files reveal|archivos revelan).*", 25); foto("22-hallazgo")
cuantos = int(hallado[0].get("text").split()[0]) if hallado else 0
anotar("encuentra las fotos con ubicación", cuantos >= 25, f"({cuantos})")
tocar("Erase all locations|Borrar todas las ubicaciones"); foto("23-confirmar-limpieza")
anotar("confirmar limpieza", tocar("Clean|Limpiar"))
if API >= 30: anotar("permiso de Android para modificar", tocar("Allow|Permitir"))
fin = bool(buscar("No locations found|No encontré ubicaciones", 60)); foto("24-limpia")
anotar("no queda ninguna ubicación", fin)
despues, video_despues = original(T), original(V)
a, d = Image.open(io.BytesIO(antes)), Image.open(io.BytesIO(despues))
anotar("el original ya no tiene GPS", bool(a.getexif().get_ifd(0x8825)) and not d.getexif().get_ifd(0x8825))
anotar("fecha y cámara intactas", d.getexif().get(0x10F) == a.getexif().get(0x10F) and
       d.getexif().get_ifd(0x8769).get(0x9003) == a.getexif().get_ifd(0x8769).get(0x9003))
anotar("imagen idéntica y mismo tamaño", ImageChops.difference(a.convert("RGB"), d.convert("RGB")).getbbox() is None and len(antes) == len(despues))
anotar("video limpio y del mismo tamaño", b"loci" in video_antes and b"loci" not in video_despues and len(video_antes) == len(video_despues))
notas.append("fecha del archivo tras limpiar: " + sh(f"stat -c %y {T}").strip())
tocar("Photos|Fotos")
buscar_fotos("trasladada"); r = buscar(FOTO, 5)
anotar("conserva su día tras limpiar", [n.get("content-desc", "")[-10:] for n in r] == ["2021-07-15"])
tocar("Back|Atrás", espera=3)

# Favoritos
tocar("Photos|Fotos"); r = buscar(FOTO)
if r:
    x1, y1 = centro(r[0]); sh(f"input tap {x1} {y1}"); time.sleep(2)
    anotar("marcar favorito", tocar("Add to favorites|Agregar a favoritos") and bool(buscar("Remove from favorites|Quitar de favoritos", 4)))
    foto("33-favorito"); atras()
    sh(f"am force-stop {APP}"); sh(f"am start -W -n {APP}/.MainActivity"); time.sleep(3)
    tocar("Albums|Álbumes"); foto("34-album-favoritos", 2)
    anotar("álbum Favoritos tras reabrir", tocar("Favorites|Favoritos") and len(buscar(TODO)) == 1)
    foto("35-favoritos"); atras()

# Gestos y apariencia
tocar("Photos|Fotos")
if tocar(FOTO):
    sh(f"input swipe {ancho//2} {alto//3} {ancho//2} {int(alto*.75)} 250"); time.sleep(1.5)
    anotar("deslizar hacia abajo cierra la foto", bool(buscar("Settings|Ajustes", 4)))
    if not buscar("Settings|Ajustes", 1): atras()
buscar_fotos("MOVIDO")
foto("25-buscar-gif", 0)
if not tocar(FOTO, espera=10): anotar("encontrar el GIF", False)
else:
    anotar("el teclado se cierra al abrir una foto", "mInputShown=true" not in sh("dumpsys input_method"))
    colores = []
    for n in range(4):
        foto(f"26-gif-{n}", 0.35); colores.append(centro_imagen(f"26-gif-{n}").resize((1, 1)).getpixel((0, 0)))
    anotar("el GIF se mueve", len(set(colores)) > 1, str(colores)); atras()
    for n in range(1, 4): os.remove(f"{SALIDA}/26-gif-{n}.png")
tocar("Back|Atrás", espera=3)
antes_n = len(buscar(TODO))
tocar("Settings|Ajustes"); foto("27-apariencia"); tocar("5"); tocar("Back|Atrás")
foto("28-cinco-por-fila"); n = len(buscar(TODO)); anotar("más fotos por fila", n > antes_n, f"({antes_n} -> {n})")
tocar("Settings|Ajustes"); tocar("3"); tocar("Back|Atrás")
for _ in range(3): sh(f"input swipe {ancho//2} {int(alto*.3)} {ancho//2} {int(alto*.8)} 100")  # al principio
time.sleep(2)
asa_y = .17 if API >= 35 else .145
sh(f"input swipe {ancho - 25} {int(alto*asa_y)} {ancho - 25} {int(alto*.8)} 2500 & sleep 2.6; screencap -p /data/local/tmp/d.png")
open(f"{SALIDA}/29-deslizador.png", "wb").write(adb("exec-out", "cat", "/data/local/tmp/d.png", binario=True))
time.sleep(2)
anotar("el asa lleva a fechas antiguas", not buscar("Today|Hoy|Yesterday|Ayer", 2))
for tema, modo in (("Midnight|Medianoche", "Dark|Oscuro"), ("Forest|Bosque", "Light|Claro"), ("Sand|Arena", "Light|Claro"),
                   ("Lilac|Lila", "Dark|Oscuro"), ("Cherry|Cerezo", "Light|Claro"), ("From phone|Del teléfono", "Dark|Oscuro")):
    nombre = tema.split("|")[1].split()[-1].lower()
    tocar("Settings|Ajustes")
    if not buscar(tema, 1): sh(f"input swipe {int(ancho*.9)} {int(alto*.22)} {int(ancho*.1)} {int(alto*.22)} 300"); time.sleep(1)
    if tocar(tema, espera=2):
        anotar(f"tema {nombre}", tocar(modo)); foto(f"30-ajustes-{nombre}", 1); tocar("Back|Atrás"); foto(f"31-tema-{nombre}", 1.5)
    else: tocar("Back|Atrás")
sh(f"am force-stop {APP}"); sh(f"am start -W -n {APP}/.MainActivity"); time.sleep(3); foto("32-tema-recordado")
tocar("Settings|Ajustes"); sh(f"input swipe {int(ancho*.1)} {int(alto*.22)} {int(ancho*.95)} {int(alto*.22)} 300"); time.sleep(1)
anotar("volver al tema original", tocar("Dots|Puntos") and tocar("Automatic|Automático")); tocar("Back|Atrás")

print(sh("locksettings set-pin 1234"))
def pin(): time.sleep(3); sh("input text 1234"); time.sleep(1); sh("input keyevent 66"); time.sleep(3)
tocar("Settings|Ajustes"); foto("19-ajustes")
anotar("tocar el bloqueo", tocar("Lock the gallery|Bloquear la galería", -1)); pin()
tocar("Back|Atrás", espera=5)
sh("input keyevent 3"); time.sleep(2); sh(f"am start -n {APP}/.MainActivity"); time.sleep(4)
anotar("al volver no enseña las fotos", not buscar(TODO, 2))
captura = adb("exec-out", "screencap", "-p", binario=True)
try:
    zona = Image.open(io.BytesIO(captura)).convert("L").crop((0, 200, ancho, 500))
    anotar("no aparece en capturas", max(zona.getdata()) < 40)
except OSError:
    anotar("no aparece en capturas", True, "(Android rechazó la captura)")
pin()
if not buscar(TODO, 4):  # el emulador a veces va lento
    tocar("Unlock|Desbloquear", espera=3); pin()
anotar("el PIN la abre", len(buscar(TODO, 8)) > 3)
tocar("Settings|Ajustes"); tocar("Lock the gallery|Bloquear la galería", -1); pin(); tocar("Back|Atrás", espera=5)
sh("input keyevent 3"); time.sleep(2); sh(f"am start -n {APP}/.MainActivity"); time.sleep(4)
anotar("se puede quitar el bloqueo", len(buscar(TODO, 8)) > 3)
sh("locksettings clear --old 1234")
sh("cmd uimode night no"); foto("20-claro", 4)
if os.environ.get("APK_FINAL"):  # la versión optimizada que recibirá la gente
    adb("uninstall", APP); anotar("instalar versión final", "Success" in adb("install", os.environ["APK_FINAL"]))
    for p in ("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"):
        sh(f"pm grant {APP} android.permission.{p}")
    sh(f"am start -W -n {APP}/.MainActivity"); time.sleep(4)
    anotar("la versión final muestra fotos", len(buscar(TODO, 15)) > 5)
    anotar("la versión final abre una foto", tocar(FOTO) and bool(buscar("Share|Compartir", 5))); foto("25-final"); atras()
errores = adb("logcat", "-d", "-b", "crash")
anotar("sin cierres inesperados", APP not in errores and bool(sh(f"pidof {APP}").strip()))
notas.append("\n" + "\n".join(l for l in sh(f"dumpsys meminfo {APP}").splitlines() if "TOTAL" in l)[:300])
if APP in errores: notas.append(errores[:6000])
open(f"{SALIDA}/resultado.txt", "w").write(f"Android API {API}\n" + "\n".join(notas) + "\n")
sys.exit(1 if fallos else 0)
