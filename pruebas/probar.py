"""Maneja la app en un Android virtual, toma capturas y anota lo que falla."""
import io, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from PIL import Image, ImageChops, ImageStat

API, MEDIOS, SALIDA = int(sys.argv[1]), sys.argv[2], sys.argv[3]
APP, CODIGO = "io.github.bolkan009.alkoba.galeria", "dev.ktools.galeria"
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
sh(f"am start -W -n {APP}/{CODIGO}.MainActivity"); foto("00-bienvenida", 4)
bienvenida = bool(buscar("Make it yours|Hazla a tu gusto", 15))
tocar("Classic|Clásico"); foto("00-bienvenida-clasica", 1); tocar("System|Del sistema"); foto("00-bienvenida-sistema", 1); tocar("Original"); tocar("Dots|Puntos")
anotar("bienvenida con estilo y letra", bienvenida and tocar("Continue|Continuar")); foto("01-permiso", 3)
anotar("pantalla de permiso", tocar("Allow access|Permitir acceso")); foto("02-dialogo-sistema")
anotar("aceptar permiso", tocar("Allow all|Allow|Permitir todo|Permitir"))
if API < 33: tocar("Allow|Permitir", espera=2)
time.sleep(3); foto("03-campo", 3)  # el campo de puntos tiene su propia prueba: probar_puntos.py
anotar("ver como lista", tocar("More|Más", espera=30) and tocar("View as list|Ver como lista"))
total = len(buscar(TODO, 45)); foto("03-fotos", 4)
anotar("cuadrícula con fotos", total > 5, f"({total} visibles)")

anotar("agrupa por varios días", len(buscar("Yesterday|Ayer", 3)) == 1)
# Las de hoy cambian de orden y entre ellas hay un video y una foto dañada: se abre la primera de ayer.
ayer = buscar("Yesterday|Ayer", 3); r = [n for n in buscar(FOTO) if ayer and centro(n)[1] > centro(ayer[0])[1]]
if r: sh("input tap %d %d" % centro(r[0]))
anotar("abrir foto", bool(r) and bool(buscar("Share|Compartir", 8))); foto("04-visor", 3)
x, y = ancho // 2, alto // 2
sh(f"input swipe {int(ancho*.85)} {y} {int(ancho*.1)} {y} 200"); foto("06-siguiente", 3)
sh(f"input tap {x} {y} & sleep 0.08; input tap {x} {y}"); foto("05-zoom", 3)
sh(f"input tap {x} {y} & sleep 0.08; input tap {x} {y}"); foto("06-sin-zoom", 3)
def negro(nombre):
    """Cuánto de la franja central queda sin foto: al ampliar, la foto la llena."""
    im = Image.open(f"{SALIDA}/{nombre}.png").convert("L").crop((ancho // 4, alto // 6, ancho * 3 // 4, alto * 5 // 6))
    return im.histogram()[0] / (im.width * im.height)
anotar("doble toque amplía y vuelve", negro("05-zoom") < negro("06-siguiente") - .05 and abs(negro("06-sin-zoom") - negro("06-siguiente")) < .02,
       f"({negro('06-siguiente'):.2f}, {negro('05-zoom'):.2f}, {negro('06-sin-zoom'):.2f})")
if os.environ.get("SOLO") == "visor":  # para repetir solo esta parte
    print("\n".join(notas)); open(f"{SALIDA}/resultado.txt", "w").write("\n".join(notas)); sys.exit(1 if fallos else 0)
if not buscar("Back|Atrás", 3): sh(f"input tap {x} {y}"); time.sleep(1)

sh(f"am start -n {APP}/{CODIGO}.MainActivity"); time.sleep(1)
for _ in range(4):
    if buscar("Albums|Álbumes", 2): break
    atras(); sh(f"am start -n {APP}/{CODIGO}.MainActivity"); time.sleep(1)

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
    sh(f"am start -n {APP}/{CODIGO}.MainActivity"); time.sleep(2); atras()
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
    sh(f"am start -n {APP}/{CODIGO}.MainActivity"); time.sleep(2)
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
    sh(f"am force-stop {APP}"); sh(f"am start -W -n {APP}/{CODIGO}.MainActivity"); time.sleep(3)
    tocar("Albums|Álbumes"); foto("34-album-favoritos", 2)
    anotar("álbum Favoritos tras reabrir", tocar("Favorites|Favoritos") and len(buscar(TODO)) == 1)
    foto("35-favoritos"); atras()

def en_ajustes(patron):
    """Baja por la pantalla de ajustes hasta que se vea la opción."""
    for _ in range(8):
        r = buscar(patron, 1)
        # Lo que aún no se ve mide 0, y más abajo lo taparían los botones de Android.
        if r and 0 < centro(r[0])[1] < alto * .88: return tocar(patron, espera=1)
        sh(f"input swipe {ancho//2} {int(alto*.75)} {ancho//2} {int(alto*.45)} 400"); time.sleep(1)
    return False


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
tocar("Settings|Ajustes"); foto("27-apariencia"); en_ajustes("5"); tocar("Back|Atrás")
foto("28-cinco-por-fila"); n = len(buscar(TODO)); anotar("más fotos por fila", n > antes_n, f"({antes_n} -> {n})")
tocar("Settings|Ajustes"); en_ajustes("3"); tocar("Back|Atrás")
for _ in range(3): sh(f"input swipe {ancho//2} {int(alto*.3)} {ancho//2} {int(alto*.8)} 100")  # al principio
time.sleep(2)
asa_y = .17 if API >= 35 else .145
sh(f"input swipe {ancho - 25} {int(alto*asa_y)} {ancho - 25} {int(alto*.8)} 2500 & sleep 2.6; screencap -p /data/local/tmp/d.png")
open(f"{SALIDA}/29-deslizador.png", "wb").write(adb("exec-out", "cat", "/data/local/tmp/d.png", binario=True))
time.sleep(2)
anotar("el asa lleva a fechas antiguas", not buscar("Today|Hoy|Yesterday|Ayer", 2))
tocar("Settings|Ajustes")
anotar("sin la Edición K solo hay oscuro y claro", bool(buscar("Dark|Oscuro")) and not buscar("Midnight|Medianoche|Forest|Bosque|Classic blue|Pure black|Negro puro", 1))
for modo in ("Dark|Oscuro", "Light|Claro"):
    nombre = modo.split("|")[1].lower()
    anotar(f"tema {nombre}", tocar(modo)); foto(f"30-ajustes-{nombre}", 1); tocar("Back|Atrás"); foto(f"31-tema-{nombre}", 1.5); tocar("Settings|Ajustes")
tocar("Back|Atrás"); sh(f"am force-stop {APP}"); sh(f"am start -W -n {APP}/{CODIGO}.MainActivity"); time.sleep(3); foto("32-tema-recordado")
claro = Image.open(f"{SALIDA}/32-tema-recordado.png").convert("L").getpixel((ancho // 2, int(alto * .07)))
anotar("recuerda el tema claro", claro > 200, f"({claro})")
tocar("Settings|Ajustes"); anotar("volver al automático", tocar("Automatic|Automático")); tocar("Back|Atrás")
# Abrir y cerrar una foto a cámara lenta: debe salir de su celda y volver a ella
sh("settings put global animator_duration_scale 10"); time.sleep(1); r = buscar(FOTO)
if len(r) > 4:
    cx, cy = centro(r[4])
    for paso, orden in (("abrir", f"input tap {cx} {cy}"), ("cerrar", "input keyevent 4")):
        sh(f"{orden}; for i in 1 2 3; do sleep 0.3; screencap -p /data/local/tmp/t$i.png; done")
        for i in (1, 2, 3): open(f"{SALIDA}/90-{paso}-{i}.png", "wb").write(adb("exec-out", "cat", f"/data/local/tmp/t{i}.png", binario=True))
        time.sleep(4)
sh("settings put global animator_duration_scale 0"); time.sleep(1)
anotar("al cerrar despacio vuelve la cuadrícula", bool(buscar("Settings|Ajustes", 5)))
# Estilo clásico: colores, letra y barra propios, y vuelta al original
tocar("Settings|Ajustes"); anotar("estilo clásico", tocar("Classic|Clásico")); foto("36-ajustes-clasico", 1); tocar("Back|Atrás"); foto("37-fotos-clasico", 2)
anotar("la barra clásica cambia de sección", tocar("Albums|Álbumes")); foto("38-albumes-clasico", 2); tocar("Photos|Fotos")
tocar("Settings|Ajustes"); anotar("volver al estilo original", tocar("Original")); tocar("Back|Atrás"); foto("39-original", 1.5)

# ---- Funciones de la 0.8
def abrir_archivo(nombre, patron=FOTO):
    buscar_fotos(nombre); r = buscar(patron, 8)
    if not r:  # un emulador lento puede perder letras al escribir: segundo intento, con captura del primero
        foto(f"no-encontrada-{nombre}", 0); al_inicio(); buscar_fotos(nombre); r = buscar(patron, 8)
    if not r: return False
    cx, cy = centro(r[0]); sh(f"input tap {cx} {cy}"); time.sleep(2)
    return True


def menu(opcion): return tocar("More|Más") and tocar(opcion)


def al_inicio():
    sh(f"am start -n {APP}/{CODIGO}.MainActivity"); time.sleep(1)
    for _ in range(5):
        n = {x.get("text") for x in nodos()} | {x.get("content-desc") for x in nodos()}
        if n & {"Albums", "Álbumes"} and n & {"Settings", "Ajustes"} and not n & {"Back", "Atrás"}: break
        atras()
    tocar("Photos|Fotos")


def escribir(campo, texto):
    tocar(campo); sh(f"input text {texto}"); time.sleep(1)


def archivos(patron): return [l for l in sh(f"find /sdcard/DCIM /sdcard/Pictures /sdcard/Documents -name '{patron}' 2>/dev/null").split() if l.startswith("/sdcard")]


al_inicio(); antes = original(T)
if abrir_archivo("trasladada"):
    anotar("abrir editor", menu("Edit|Editar")); tocar("Rotate|Girar"); tocar("1:1"); foto("40-editor", 2)
    tocar("Save copy|Guardar copia"); time.sleep(6)
    nuevas = archivos("TRASLADADA_editada*")
    anotar("guardar copia editada", len(nuevas) == 1, str(nuevas))
    if nuevas:
        im = Image.open(io.BytesIO(original(nuevas[0])))
        ex = im.getexif()
        anotar("copia recortada, con su fecha y sin ubicación", im.width == im.height and im.width >= 890 and
               ex.get_ifd(0x8769).get(0x9003) == "2021:07:15 18:30:00" and not ex.get_ifd(0x8825), f"{im.size}")
    anotar("editar no toca el original", original(T) == antes)
al_inicio()
if abrir_archivo("CODIGO"):
    anotar("leer QR", menu("Read QR code|Leer código QR") and bool(buscar("https://ejemplo.mx/ktools", 12))); foto("41-qr"); tocar("Close|Cerrar")
else: anotar("buscar el QR", False)

# Texto dentro de las fotos
al_inicio()
if abrir_archivo("NOTA_7"):
    anotar("leer el texto de una foto", menu("Read text|Leer texto") and bool(buscar(r"(?s)FARMACIA SAN PABLO.*482\.50.*", 40))); foto("41-texto"); tocar("Close|Cerrar")
else: anotar("encontrar la nota", False)
al_inicio(); buscar_fotos("azucena"); anotar("sin activarlo no busca dentro de las fotos", not buscar(FOTO, 2))
al_inicio(); tocar("Search|Buscar"); sh("input keyevent 111"); foto("41-texto-oferta", 1)
anotar("activar la lectura de texto", tocar("Turn on|Activar")); foto("41-texto-leyendo", 1)
anotar("lee todas las fotos", bool(buscar("(Done: you can search|Listo: ya se puede buscar).*", 300))); foto("41-texto-listo", 0)
al_inicio(); buscar_fotos("azucena"); anotar("encuentra una foto por el texto que lleva", len(buscar(FOTO, 8)) == 1); foto("41-texto-hallado")
adb("push", f"{MEDIOS}/NOTA_8.png", "/sdcard/Pictures/Viaje/"); sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/Viaje/NOTA_8.png"); time.sleep(4)
sh("input keyevent 3"); r = sh(f"cmd jobscheduler run -f {APP} 1"); time.sleep(20)
al_inicio(); buscar_fotos("heliotropo"); anotar("lee las nuevas en segundo plano", len(buscar(FOTO, 8)) == 1, r.strip())
al_inicio(); tocar("Settings|Ajustes"); time.sleep(1); en_ajustes("Search text in your photos|Buscar el texto de tus fotos"); foto("41-texto-ajustes")
if not buscar("Turn on|Activar", 3): sh(f"input swipe {ancho//2} {int(alto*.75)} {ancho//2} {int(alto*.45)} 500"); time.sleep(1)  # el botón puede quedar justo debajo
anotar("se puede apagar", bool(buscar("Turn on|Activar", 6)))
al_inicio(); buscar_fotos("azucena"); anotar("al apagarlo olvida el texto", not buscar(FOTO, 2))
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
anotar("se puede quitar el paquete", bool(buscar("(Type .dog on|Escribe .perro en).*", 5)) and not sh(f"run-as {APP} ls files | grep descripcion").strip())
al_inicio(); buscar_fotos("qr%scode"); anotar("sin el paquete ya no busca por lo que se ve", not buscar(FOTO, 3))
sh("rm /sdcard/Download/ktools-buscar.zip /sdcard/Download/otro-archivo.zip")
al_inicio()
if abrir_archivo("WA0007"):
    menu("Tags|Etiquetas"); escribir("New tag|Etiqueta nueva", "playa"); foto("42-etiquetas"); tocar("Done|Listo")
al_inicio(); buscar_fotos("playa"); anotar("buscar por etiqueta", len(buscar(FOTO, 6)) == 1)
al_inicio()
abierta = abrir_archivo("captura"); anotar("encontrar la foto que se va a mover", abierta)
if abierta:
    menu("Move to another album|Mover a otro álbum"); escribir("New album|Álbum nuevo", "Probar"); foto("43-mover")
    tocar("Create and move|Crear y mover")
    if API >= 30: tocar("Allow|Permitir")
    time.sleep(3)
    anotar("mover a un álbum nuevo", archivos("captura.png") == ["/sdcard/Pictures/Probar/captura.png"], str(archivos("captura.png")))
al_inicio(); tocar("Albums|Álbumes"); time.sleep(1); foto("44-albumes"); r = buscar("Probar")
if r:
    cx, cy = centro(r[0]); sh(f"input swipe {cx} {cy} {cx} {cy} 900"); time.sleep(1); foto("45-ocultar")
    anotar("ocultar álbum", tocar("Hide|Ocultar") and not buscar("Probar", 2))
    al_inicio(); buscar_fotos("captura"); anotar("lo oculto no aparece al buscar", not buscar(FOTO, 3))
else: anotar("encontrar el álbum nuevo", False)
al_inicio(); anotar("ordenar por nombre", menu("By name|Por nombre") and not buscar("Today|Hoy|Yesterday|Ayer", 2) and len(buscar(TODO)) > 5)
foto("46-por-nombre"); menu("By date|Por fecha")
anotar("presentación", menu("Slideshow|Presentación")); foto("47-presentacion-a", 2); foto("47-presentacion-b", 5)
anotar("la presentación avanza", ImageChops.difference(centro_imagen("47-presentacion-a"), centro_imagen("47-presentacion-b")).getbbox() is not None)
sh(f"input tap {ancho//2} {alto//2}"); al_inicio()
menu("Duplicates|Duplicados"); hallado = buscar(r"(Extra exact copies|Copias exactas que sobran): 1\..*", 25); foto("48-duplicados")
anotar("encuentra la copia exacta", bool(hallado))
if hallado:
    tocar("Delete the copies|Borrar las copias"); tocar("Allow|Permitir" if API >= 30 else "Delete|Borrar"); time.sleep(3)
    anotar("borra la copia y conserva el original", not archivos("COPIA_IDENTICA.jpg") and len(archivos("IMG_004.jpg")) == 1)

# Bóveda
CLAVE = "Clave-de-prueba-7"
sh("mkdir -p /sdcard/Documents/Boveda"); al_inicio()
foto_ruta = archivos("IMG_010.jpg"); foto_antes = original(foto_ruta[0]) if foto_ruta else b""
if abrir_archivo("IMG_010"):
    menu("Move to vault|Guardar en la bóveda"); foto("50-boveda-intro")
    anotar("elegir carpeta", tocar("Choose folder|Elegir carpeta") and tocar("Boveda", espera=12)); foto("51-selector", 2)
    tocar("Use this folder|Allow access to .*|Usar esta carpeta", espera=6); tocar("Allow|Permitir", espera=5)
    foto("52-boveda-clave", 3)
    escribir("Password|Contraseña", "19851224"); anotar("avisa de una contraseña fácil", bool(buscar("That is easy to guess.*|Es fácil de adivinar.*", 5)))
    sh("input keyevent 123; " + "input keyevent 67; " * 8)
    escribir("Password|Contraseña", CLAVE); escribir("Repeat the password|Repite la contraseña", CLAVE); sh("input keyevent 111"); time.sleep(1); foto("53-boveda-lista")
    anotar("crear bóveda", tocar("Create vault|Crear bóveda")); time.sleep(10)
    confirmado = tocar("Allow|Permitir" if API >= 30 else "Delete|Borrar", espera=40); time.sleep(3)
    anotar("pide confirmar antes de borrar el original", confirmado)
    cifrados = archivos("*.kta")
    anotar("queda cifrada y el original se borra", len(cifrados) == 1 and not archivos("IMG_010.jpg") and len(archivos("boveda.ktools")) == 1, str(cifrados))
    if cifrados:
        c = original(cifrados[0])
        anotar("el archivo cifrado no deja ver nada", len(c) > len(foto_antes) and b"IMG_010" not in c and b"JFIF" not in c and b"CAMARA" not in c)
    sh("input keyevent 3"); time.sleep(2); sh(f"am start -n {APP}/{CODIGO}.MainActivity"); time.sleep(3)
    anotar("al salir se cierra", bool(buscar("Open vault|Abrir bóveda", 5)) and not buscar("Vault file|Archivo de la bóveda", 1))
    escribir("Password|Contraseña", "incorrecta1"); sh("input keyevent 111"); tocar("Open vault|Abrir bóveda")
    anotar("rechaza otra contraseña", bool(buscar("Wrong password|Contraseña incorrecta", 25))); foto("54-boveda-mal")
    escribir("Password|Contraseña", CLAVE); sh("input keyevent 111"); tocar("Open vault|Abrir bóveda")
    anotar("abre con la correcta", tocar("Vault file|Archivo de la bóveda", espera=30)); time.sleep(3)
    anotar("muestra la foto", not buscar("Could not open|No se pudo abrir", 1))
    try:
        zona = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p", binario=True))).convert("L")
        anotar("la bóveda no sale en capturas", max(zona.crop((0, 200, ancho, alto - 300)).getdata()) < 40)
    except OSError: anotar("la bóveda no sale en capturas", True)
    tocar("Return to gallery|Devolver a la galería"); time.sleep(8)
    vuelta = archivos("IMG_010.jpg")
    anotar("devuelve la foto idéntica", len(vuelta) == 1 and original(vuelta[0]) == foto_antes and not archivos("*.kta"), str(vuelta))
    tocar("Back|Atrás")
else: anotar("abrir foto para la bóveda", False)
al_inicio()

# Abrir desde otra app y elegir para otra app
sh(f"run-as {APP} rm -rf cache/compartir")
m = re.search(r"_id=(\d+)", sh("content query --uri content://media/external/images/media --projection _id --where \"_display_name='IMG_004.jpg'\""))
if m:
    sh(f"am start -a android.intent.action.VIEW -t image/jpeg -d content://media/external/images/media/{m.group(1)} -n {APP}/{CODIGO}.VerActivity"); time.sleep(4); foto("55-abrir-desde-otra")
    anotar("abre fotos de otras apps, sin acceso a la galería", bool(buscar("Share|Compartir", 5)) and not buscar("Delete|Borrar", 1)); atras()
sh(f"am start -a android.intent.action.GET_CONTENT -t 'image/*' -n {APP}/{CODIGO}.ElegirActivity"); time.sleep(4); foto("56-elegir")
anotar("sirve para elegir", bool(buscar("Choose|Elige", 5)))
buscar_fotos("IMG_004"); tocar(FOTO); time.sleep(3)  # por nombre: la primera de la lista puede ser la dañada, que no se entrega
anotar("entrega una copia limpia", len(compartidas()) == 1, str(compartidas()))
al_inicio()

# Copia de ajustes
tocar("Settings|Ajustes")
foto("57-ajustes-abajo"); en_ajustes("Save|Guardar"); time.sleep(3); foto("58-guardar-copia"); tocar("Save|SAVE|Guardar", -1); time.sleep(3)
copia_ajustes = [l for l in sh("find /sdcard/ -name 'alkoba-ajustes*' 2>/dev/null").split() if l.startswith("/sdcard")]
anotar("guardar copia de ajustes", bool(copia_ajustes) and b'"e":"playa"' in original(copia_ajustes[0]), str(copia_ajustes))
al_inicio()

# ---- Funciones de la 0.9
if abrir_archivo("ANIMADA"):
    anotar("reconoce una foto en movimiento", tocar("Play motion|Ver movimiento", espera=8))
    foto("70-movimiento-a", 1.5); foto("70-movimiento-b", 1)
    anotar("el movimiento se ve", ImageChops.difference(centro_imagen("70-movimiento-a"), centro_imagen("70-movimiento-b")).getbbox() is not None)
    anotar("vuelve a la foto", tocar("Show photo|Ver foto"))
else: anotar("encontrar la foto en movimiento", False, sh("content query --uri content://media/external/images/media --projection _display_name --where \"_display_name like 'ANIM%'\"").strip())
al_inicio()
if abrir_archivo("GIRADA"):
    fuente = original("/sdcard/DCIM/Camera/GIRADA.jpg")
    menu("Edit|Editar"); time.sleep(2); tocar("Cover|Tapar"); foto("71-tapar-antes")
    lienzo = [n for n in buscar("Photo|Foto") if int(re.findall(r"\d+", n.get("bounds"))[3]) - int(re.findall(r"\d+", n.get("bounds"))[1]) > 300]
    if lienzo:
        mx, my = centro(lienzo[0]); sh(f"input swipe {mx - 120} {my - 120} {mx + 120} {my + 120} 600"); foto("72-tapar", 1)
        anotar("dibujar una zona tapada", bool(buscar("Undo|Deshacer", 3)))
        tocar("Save copy|Guardar copia"); time.sleep(6)
        nuevas = archivos("GIRADA_editada*")
        im = Image.open(io.BytesIO(original(nuevas[0]))).convert("RGB") if nuevas else None
        anotar("la copia sale tapada en negro", im is not None and max(im.getpixel((im.width // 2, im.height // 2))) < 12 and max(im.getpixel((im.width // 2, im.height - 40))) > 60)
        anotar("tapar no toca el original", original("/sdcard/DCIM/Camera/GIRADA.jpg") == fuente)
        for f in nuevas: sh(f"rm {f}")
    else: anotar("abrir el editor para tapar", False)
al_inicio()
if abrir_archivo("captura", FOTO) or abrir_archivo("PANORAMA"):
    if menu("Edit|Editar"):
        r = [n for n in buscar("Straighten|Enderezar") if n.get("class", "").endswith("SeekBar")] or buscar("Straighten|Enderezar")
        a, b, c, d = map(int, re.findall(r"\d+", r[-1].get("bounds"))); sh(f"input tap {int(a + (c - a) * .85)} {(b + d) // 2}")
        foto("73-enderezar", 1.5)
        antes_ed = set(archivos("*_editada*")); tocar("Save copy|Guardar copia"); time.sleep(6)
        hechas = [f for f in archivos("*_editada*") if f not in antes_ed]
        anotar("enderezar guarda una copia", len(hechas) == 1, str(hechas))
al_inicio(); n_todas = len(buscar(TODO))
anotar("solo favoritos", menu("Favorites only|Solo favoritos") and 0 < len(buscar(TODO)) < n_todas); foto("74-solo-favoritos")
anotar("quitar el filtro", tocar("Show all photos|Ver todas las fotos") and len(buscar(TODO)) > 3)

# Limpieza rápida: borrar una deslizando, conservar otra, deshacer y confirmar al final
al_inicio(); menu("Quick cleanup|Limpieza rápida"); foto("75-limpieza-meses", 2)
meses = buscar(r"(To review|Por revisar): .*")
anotar("limpieza agrupada por mes", len(meses) >= 2, f"({len(meses)})")
if meses:
    cx, cy = centro(meses[0]); sh(f"input tap {cx} {cy}"); time.sleep(2); foto("76-limpieza-foto")
    def quedan():
        r = buscar(r"\d+ left|Quedan? \d+", 4); return int(re.search(r"\d+", r[0].get("text")).group()) if r else 0
    def marcadas(): return [n.get("text") for n in buscar(r"\d+ (to delete|para borrar) .*", 2)]
    n0 = quedan(); ym = int(alto * .45)
    sh(f"input swipe {ancho // 2} {ym} {int(ancho * .5)} {ym} 100")
    if buscar("What this file reveals|Qué revela este archivo", 2): atras()  # un toque abre la foto
    sh(f"input swipe {int(ancho * .8)} {ym} {int(ancho * .15)} {ym} 350"); time.sleep(1.5); foto("77-limpieza-marcada")
    anotar("deslizar a la izquierda marca", quedan() == n0 - 1 and len(marcadas()) == 1, str(marcadas()))
    sh(f"input swipe {int(ancho * .2)} {ym} {int(ancho * .85)} {ym} 350"); time.sleep(1.5)
    anotar("deslizar a la derecha conserva", quedan() == n0 - 2 and marcadas()[0].startswith("1 "))
    tocar("Undo|Deshacer"); tocar("Undo|Deshacer")
    anotar("deshacer regresa las dos", quedan() == n0 and not marcadas())
    antes_n = len(archivos("*.jpg")) + len(archivos("*.mp4")) + len(archivos("*.png")) + len(archivos("*.webp"))
    tocar("Delete|Borrar"); tocar("Keep|Conservar")
    ahora_n = len(archivos("*.jpg")) + len(archivos("*.mp4")) + len(archivos("*.png")) + len(archivos("*.webp"))
    anotar("nada se borra antes de confirmar", ahora_n == antes_n)
    tocar("Move to trash|A la papelera|Delete forever|Borrar para siempre"); foto("78-limpieza-confirmar", 2)
    tocar("Allow|Permitir" if API >= 30 else "Delete|Borrar", -1); time.sleep(3); foto("79-limpieza-fin")
    anotar("al confirmar se van las marcadas", not marcadas())
    for intento in range(2):  # un emulador lento puede perder el toque del menú
        al_inicio(); menu("Quick cleanup|Limpieza rápida"); r = buscar(r"(To review|Por revisar): .*", 20); foto(f"79-limpieza-otra-vez-{intento}", 0)
        if r: break
    if r: cx, cy = centro(r[0]); sh(f"input tap {cx} {cy}"); time.sleep(2)
    anotar("recuerda lo ya revisado", quedan() == n0 - 2, f"({n0} -> {quedan()})")
al_inicio()
for _ in range(2): sh(f"input swipe {ancho//2} {int(alto*.3)} {ancho//2} {int(alto*.8)} 150")
if tocar(FOTO):  # pasar 12 fotos y volver: la cuadrícula debe enseñar la última vista
    for _ in range(12): sh(f"input swipe {int(ancho*.85)} {alto//2} {int(ancho*.1)} {alto//2} 150"); time.sleep(.7)
    foto("80-visor-12"); atras(); time.sleep(1); foto("81-cuadricula-seguida")
    anotar("al cerrar, la cuadrícula está donde ibas", not buscar("Today|Hoy", 1) and len(buscar(TODO)) > 3)

# El informe de fallos se prueba con un cierre provocado, así que antes se guarda el registro real
errores_previos = adb("logcat", "-d", "-b", "crash")
sh(f"am crash {APP}"); time.sleep(3); adb("logcat", "-b", "crash", "-c"); al_inicio()
def fin_de_ajustes():
    tocar("Settings|Ajustes")
    for _ in range(3): sh(f"input swipe {ancho//2} {int(alto*.8)} {ancho//2} {int(alto*.25)} 250"); time.sleep(1)
fin_de_ajustes(); tocar("View report|Ver informe"); foto("82-informe", 2)
anotar("anota los cierres inesperados", bool(buscar(r"(?s).*RemoteServiceException.*", 5)))
tocar("Delete|Borrar"); al_inicio()

print(sh("locksettings set-pin 1234"))
# Prestar el teléfono: solo las elegidas, y salir pide el PIN
def pin(): time.sleep(3); sh("input text 1234"); time.sleep(1); sh("input keyevent 66"); time.sleep(3)


def entrar():
    for _ in range(4):
        if buscar("Albums|Álbumes", 3): return True
        print("  aún no:", sh("dumpsys window | grep mCurrentFocus").strip(), [n.get("text") for n in nodos() if n.get("text")][:8], flush=True)
        sh("wm dismiss-keyguard"); tocar("Unlock|Desbloquear", espera=1); pin()
        # Al forzar el cierre, Android 10 deja en su lugar la pantalla del PIN anterior, que al aceptarse lleva al inicio.
        sh(f"am start -n {APP}/{CODIGO}.MainActivity"); time.sleep(2)
    return bool(buscar("Albums|Álbumes", 3))


def aceptar_fijar():  # el aviso de Android no aparece en el árbol de la pantalla: se toca donde está
    if API == 31: sh(f"input tap {int(ancho * .79)} {int(alto * .889)}")
    time.sleep(1.5)


r = buscar(TODO)
if len(r) > 2:
    cx, cy = centro(r[1]); sh(f"input swipe {cx} {cy} {cx} {cy} 900"); time.sleep(1); cx, cy = centro(r[2]); sh(f"input tap {cx} {cy}"); time.sleep(1)
    menu("Lend phone|Prestar teléfono"); foto("83-prestar"); tocar("Start|Empezar"); foto("84-fijar", 2)
    aceptar_fijar(); foto("85-prestado", 2)
    if not buscar("Finish|Terminar", 2): sh(f"input tap {ancho//2} {alto//2}"); time.sleep(1)
    anotar("prestado: sin botones para tocar nada", bool(buscar("Finish|Terminar", 5)) and not buscar("Delete|Borrar|Share|Compartir|More|Más|What this file reveals|Qué revela este archivo", 1))
    for _ in range(4): sh(f"input swipe {int(ancho*.85)} {alto//2} {int(ancho*.1)} {alto//2} 150"); time.sleep(.8)
    atras(); time.sleep(1); sh("input keyevent 4"); time.sleep(2); foto("86-prestado-salir")
    anotar("atrás no lo saca", not buscar(TODO + "|Albums|Álbumes", 1))
    sh(f"am force-stop {APP}"); time.sleep(1); sh(f"am start -n {APP}/{CODIGO}.MainActivity"); time.sleep(4)
    anotar("cerrar la app a la fuerza tampoco", not buscar("Albums|Álbumes", 1)); foto("87-prestado-reabierta")
    anotar("con el PIN vuelve la galería", entrar()); al_inicio()
    r = buscar(TODO); cx, cy = centro(r[1]); sh(f"input swipe {cx} {cy} {cx} {cy} 900"); time.sleep(1)
    menu("Lend phone|Prestar teléfono"); tocar("Start|Empezar"); time.sleep(2); aceptar_fijar()
    if not buscar("Finish|Terminar", 2): sh(f"input tap {ancho//2} {alto//2}"); time.sleep(1)
    anotar("Terminar pide el PIN y regresa", tocar("Finish|Terminar") and not buscar("Albums|Álbumes", 3)); pin(); foto("88-terminado")
    anotar("la galería vuelve completa", entrar())
al_inicio()


def tocar_bloqueo():
    sh(f"input swipe {ancho//2} {int(alto*.75)} {ancho//2} {int(alto*.35)} 500"); time.sleep(1)  # que no quede cortado abajo
    return en_ajustes("Lock the gallery|Bloquear la galería")


tocar("Settings|Ajustes"); foto("19-ajustes")
anotar("tocar el bloqueo", tocar_bloqueo()); pin()
tocar("Back|Atrás", espera=5)
sh("input keyevent 3"); time.sleep(2); sh(f"am start -n {APP}/{CODIGO}.MainActivity"); time.sleep(4)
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
tocar("Settings|Ajustes"); tocar_bloqueo(); pin(); tocar("Back|Atrás", espera=5)
sh("input keyevent 3"); time.sleep(2); sh(f"am start -n {APP}/{CODIGO}.MainActivity"); time.sleep(4)
anotar("se puede quitar el bloqueo", len(buscar(TODO, 8)) > 3)
sh("locksettings clear --old 1234")
sh("cmd uimode night no"); foto("20-claro", 4)
if os.environ.get("APK_FINAL"):  # la versión optimizada que recibirá la gente
    adb("uninstall", APP); anotar("instalar versión final", "Success" in adb("install", os.environ["APK_FINAL"]))
    for p in ("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"):
        sh(f"pm grant {APP} android.permission.{p}")
    sh(f"am start -W -n {APP}/{CODIGO}.MainActivity"); time.sleep(4)
    tocar("Classic|Clásico", espera=15); anotar("bienvenida en la versión final", tocar("Continue|Continuar")); time.sleep(2)
    anotar("la versión final muestra fotos", len(buscar(TODO, 15)) > 5)
    anotar("la versión final abre una foto", tocar(FOTO) and bool(buscar("Share|Compartir", 5))); foto("25-final"); atras()
    al_inicio(); anotar("la versión final lee un QR", abrir_archivo("CODIGO") and menu("Read QR code|Leer código QR") and bool(buscar(".*ejemplo.mx.*", 20))); atras()
    al_inicio(); anotar("la versión final lee texto", abrir_archivo("NOTA_7") and menu("Read text|Leer texto") and bool(buscar("(?s)FARMACIA.*", 40))); atras()
    al_inicio(); menu("Quick cleanup|Limpieza rápida"); anotar("la versión final agrupa la limpieza", len(buscar(r"(To review|Por revisar): .*", 15)) >= 2); atras()
    al_inicio(); anotar("la versión final abre un álbum", tocar("Albums|Álbumes") and tocar("Camera") and len(buscar(TODO, 8)) > 3); atras(); al_inicio()
    if copia_ajustes:
        tocar("Settings|Ajustes")
        en_ajustes("Restore|Restaurar"); time.sleep(3); foto("59-restaurar"); tocar("alkoba-ajustes.*", espera=8); time.sleep(3); tocar("Back|Atrás")
        if buscar("Years|Años", 4): menu("View as list|Ver como lista")  # la copia devuelve el estilo original, que abre en el campo de puntos
        buscar_fotos("playa"); anotar("tras reinstalar recupera las etiquetas", len(buscar(FOTO, 8)) == 1); foto("60-recuperado")
errores = errores_previos + "".join(b for b in re.split(r"(?=.*FATAL EXCEPTION)", adb("logcat", "-d", "-b", "crash"), flags=re.M)
                                    if "shell-induced crash" not in b)  # ese lo provocó la prueba
anotar("sin cierres inesperados", APP not in errores and bool(sh(f"pidof {APP}").strip()))
notas.append("\n" + "\n".join(l for l in sh(f"dumpsys meminfo {APP}").splitlines() if "TOTAL" in l)[:300])
if APP in errores: notas.append(errores[:6000])
open(f"{SALIDA}/resultado.txt", "w").write(f"Android API {API}\n" + "\n".join(notas) + "\n")
sys.exit(1 if fallos else 0)
