"""Maneja el campo de puntos de la Galería en un Android virtual con sus animaciones, y comprueba el disco después de cada gesto."""
import datetime, io, os, re, struct, sys, tempfile, time
from PIL import Image, ImageDraw
import manejar
from manejar import *

APP = manejar.APP = "io.github.bolkan009.alkoba.galeria"
PANTALLA = f"{APP}/dev.ktools.galeria.MainActivity"
t = tempfile.mkdtemp(); hoy = datetime.datetime.now()


def dibujo(i, w=1000, h=750):
    im = Image.new("RGB", (w, h), [(235, 120, 90), (110, 190, 120), (90, 140, 230), (240, 200, 90), (190, 110, 210)][i % 5]); d = ImageDraw.Draw(im)
    d.ellipse([760 - i * 9 % 600, 90, 900 - i * 9 % 600, 230], fill=(255, 243, 214))
    d.polygon([(0, 480), (220, 330), (460, 520), (700, 300), (w, 470), (w, h), (0, h)], fill=(50, 60 + i * 7 % 60, 70))
    b = io.BytesIO(); im.save(b, "JPEG", quality=88); return b.getvalue()


# Las fechas van en el nombre, como las pone WhatsApp: así no dependen de cómo copie los archivos el emulador.
def crear(carpeta, n, cada, prefijo):
    os.makedirs(f"{t}/{carpeta}", exist_ok=True)
    for i in range(n):
        f = (hoy - datetime.timedelta(days=i // 3 * cada + 1)).strftime("%Y%m%d")
        open(f"{t}/{carpeta}/IMG_{f}_1201{i % 3}0_{prefijo}{i:02}.jpg", "wb").write(dibujo(i + len(prefijo)))
crear("DCIM/Camera", 36, 2, "c"); crear("Pictures/Playa", 15, 30, "pl"); crear("Pictures/Familia", 9, 90, "fam"); crear("Pictures/Recibos", 6, 200, "reci")
def indexadas(): return sh("content query --uri content://media/external/images/media --projection _display_name").count("_display_name=IMG_")
# Un emulador recién encendido puede no tener listo el almacenamiento: se espera, y si Android no llega a conocer las fotos, se copian otra vez.
esperar(lambda: "external_primary" in sh("content query --uri content://media/external/file --projection volume_name --where '_id<200'") or "emulated;0 mounted" in sh("sm list-volumes"), 90)
for vez in range(4):
    for d in ("DCIM", "Pictures"): print("  ", adb("push", f"{t}/{d}", f"{SD}/").strip()[-160:], flush=True)
    for f in sh(f"find {SD}/DCIM {SD}/Pictures -name 'IMG_*'").split(): sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{f}")
    sh("content call --uri content://media --method scan_volume --arg external_primary")
    if esperar(lambda: indexadas() >= 66, 60): break
    print("   Android conoce", indexadas(), "fotos:", sh("sm list-volumes; df /sdcard; content query --uri content://media/external/images/media --projection _display_name")[:600], flush=True)
print("   fotos que conoce Android:", indexadas(), flush=True)
if indexadas() < 66: sys.exit("El emulador no llegó a conocer las fotos: no se puede probar nada.")
sh("settings put global animator_duration_scale 1; settings put global hide_error_dialogs 1; settings put secure immersive_mode_confirmations confirmed; settings put secure stylus_handwriting_enabled 0; svc power stayon true; input keyevent 82; cmd uimode night yes")
ancho, alto = map(int, re.findall(r"\d+", sh("wm size"))[-2:])
dp = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160
def donde(nombre): return sh(f"find {SD}/DCIM {SD}/Pictures -name '*_{nombre}.jpg'").split()
def permisos():
    for p in ("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"): sh(f"pm grant {APP} android.permission.{p}")
def abrir(): sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(4)
FOTO = r"(Photo|Foto), .*"
PERMITIR = "(?i)Allow|Permitir"
LISTO = "Undo|Deshacer"
def fotos():  # las que se ven enteras, sin botones encima
    limite = time.time() + 12
    while True:
        r = [n for n in buscar(FOTO, 1) if 165 * dp < centro(n)[1] < alto - 200 * dp]
        if r or time.time() > limite: return r
def una(k):
    r = fotos(); return r[min(k, len(r) - 1)] if r else None
def volver_arriba():
    for _ in range(2): sh(f"input swipe {ancho//2} {int(alto*.35)} {ancho//2} {int(alto*.7)} 120"); time.sleep(.4)
    time.sleep(2)
def nombre_de(n):  # la foto que hay bajo un nodo, por el día que dice: cada día hay tres, así que se compara el total
    return n.get("content-desc")
def total(carpeta): return len(sh(f"find {SD}/{carpeta} -name 'IMG_*'").split())
def borde():  # barra de estado y de navegación, en píxeles
    v = [n for n in nodos() if (n.get("content-desc") or "") in ("Ask for what you want", "Pide lo que buscas")]
    return alto - int(re.findall(r"\d+", v[0].get("bounds"))[3]) - 12 * dp if v else 24 * dp


def llevar(n, x, y, que):
    """Levanta la foto de un nodo y la suelta ahí."""
    if n is None: return print("   no hay fotos a la vista para", que, flush=True)
    a, b = centro(n); arrastrar(a, b, int(x), int(y)); foto(que, .1); time.sleep(1)


PANEL = None
def panel():
    """El aparato táctil del emulador y sus medidas, para usar dos dedos: «input» solo tiene uno."""
    global PANEL
    if PANEL is None:
        PANEL = ()
        adb("root"); time.sleep(4); adb("wait-for-device")
        # El emulador tiene un aparato táctil por cada pantalla posible: el de la primera acaba en _1.
        bloques = [b for b in re.split(r"(?=add device)", sh("getevent -lp")) if "ABS_MT_SLOT" in b and "ABS_MT_POSITION_X" in b]
        for bloque in sorted(bloques, key=lambda b: 'multi_touch_1"' not in b)[:1]:
            x = re.search(r"ABS_MT_POSITION_X.*?max (\d+)", bloque); y = re.search(r"ABS_MT_POSITION_Y.*?max (\d+)", bloque)
            PANEL = (re.search(r"/dev/input/\S+", bloque)[0], int(x[1]) + 1, int(y[1]) + 1)
        print("   panel táctil:", PANEL, "de", len(bloques), flush=True)
    return PANEL


def dos_dedos(de, a, y=None, pasos=14):
    """Pone dos dedos a [de] píxeles y los lleva hasta [a]. Con la misma medida, es un toque de dos dedos."""
    if not panel(): return False
    ap, mx, my = PANEL; y = y or alto // 2; trozos = []
    def poner(d, estreno=False):
        o = []
        for k, lado in enumerate((-1, 1)):
            o += [(3, 47, k)] + ([(3, 57, 70 + k), (3, 58, 400), (3, 48, 5)] if estreno else [])
            o += [(3, 53, int((ancho // 2 + lado * d / 2) * mx / ancho)), (3, 54, int((y + lado * d / 8) * my / alto))]
        trozos.append(o + ([(1, 330, 1)] if estreno else []) + [(0, 0, 0)])
    poner(de, True)
    for i in range(1, pasos + 1) if a != de else (): poner(de + (a - de) * i / pasos)
    trozos.append([(3, 47, 0), (3, 57, -1), (3, 47, 1), (3, 57, -1), (1, 330, 0), (0, 0, 0)])
    # Cada trozo se escribe de una vez: con «sendevent», un toque corto tardaría demasiado en un emulador lento.
    os.makedirs(f"{t}/dedos", exist_ok=True)
    for i, o in enumerate(trozos): open(f"{t}/dedos/{i}", "wb").write(b"".join(struct.pack("<qqHHi", 0, 0, *e) for e in o))
    adb("push", f"{t}/dedos", "/data/local/tmp/"); d = "/data/local/tmp/dedos"
    sh("; sleep .02; ".join(f"cat {d}/{i} > {ap}" for i in range(len(trozos)))); time.sleep(2.5); return True


anotar("instalar", "Success" in adb("install", "-r", os.environ["APK"]))
if API >= 33: sh(f"cmd locale set-app-locales {APP} --locales es-MX")
permisos(); adb("logcat", "-c"); abrir(); foto("00-bienvenida", 0)
anotar("bienvenida", tocar("Continue|Continuar", espera=20)); foto("01-llegada", .1); foto("02-albumes", 5)
NUBE = r"(Camera, 36|Playa, 15|Familia, 9|Recibos, 6) .*"; esperar(lambda: len(buscar(NUBE, 1)) == 4, 60); nubes = buscar(NUBE, 1)
anotar("cada álbum es una nube", len(nubes) == 4, str([n.get("content-desc") for n in nubes]))
por = borde()
anotar("tocar una nube abre el álbum", tocar(r"Playa, 15 .*") and len(fotos()) > 5); foto("03-playa", 2)
atras(); time.sleep(2); anotar("atrás vuelve a las nubes", len(buscar(r"(Camera|Familia), \d+ .*")) == 2)
anotar("años", tocar("Years|Años") and bool(buscar(r"20\d\d, \d+ .*"))); foto("04-anios", 1.5)
anotar("meses", tocar("Months|Meses") and len(buscar(r".* 20\d\d, \d+ .*")) >= 1); foto("05-meses", 3)
anotar("días", tocar("Days|Días") and len(fotos()) > 5); foto("06-dias", 3)
anotar("dicen el día", bool(buscar(r"(Yesterday|Ayer), \d+ .*", 3)))

# Dos dedos
if dos_dedos(600, 290):
    foto("07-pellizco", 0); anotar("juntar los dedos aleja a meses", not buscar(FOTO, 1) and bool(buscar(r".* 20\d\d, \d+ .*", 4)))
    dos_dedos(290, 600, int(alto * .4)); anotar("separarlos acerca a días", len(fotos()) > 5)
else: anotar("encontrar el panel táctil", False)

# Muro
volver_arriba(); antes = total("DCIM/Camera") + total("Pictures"); fondo = alto - por
llevar(una(3), ancho * .6, fondo - 30 * dp, "08-al-muro")
anotar("lanzar al muro no borra", bool(buscar(r"(Wall|Muro): 1 .*")) and total("DCIM/Camera") + total("Pictures") == antes); foto("09-en-el-muro", 0)
anotar("deshacer con el botón", tocar(LISTO, espera=3) and not buscar(r"(Wall|Muro): .*", 1))
llevar(una(3), ancho * .6, fondo - 30 * dp, "08-al-muro-2")
if panel():
    dos_dedos(300, 300); anotar("deshacer con dos dedos", not buscar(r"(Wall|Muro): .*", 1)); llevar(una(3), ancho * .6, fondo - 30 * dp, "08-al-muro-3")
anotar("revisar el muro", tocar(r"(Wall|Muro): \d+ .*")); foto("10-hoja-muro", 1)
cuantas = int(re.findall(r"\d+", (buscar(r"(Delete|Borrar) \d+.*") or [{"text": "0"}])[0].get("text"))[0]); tocar(r"(Delete|Borrar) \d+.*"); foto("11-confirmar", 1.5); tocar(PERMITIR if API >= 30 else "Delete|Borrar"); time.sleep(3)
anotar("al confirmar sí se borra", esperar(lambda: total("DCIM/Camera") + total("Pictures") == antes - cuantas) and cuantas > 0 and not buscar(r"(Wall|Muro): .*", 1))

# Arriba: compartir y favoritos
volver_arriba()
llevar(una(2), ancho / 2, 70 * dp if API >= 35 else 50 * dp, "12-compartir"); time.sleep(3); foto("13-hoja-compartir", 0)
encima = sh("dumpsys window | grep mCurrentFocus"); anotar("lanzar arriba comparte", "galeria.MainActivity" not in encima, encima.strip()); atras()
if not buscar("Days|Días", 3): atras()
llevar(una(2), 36 * dp, 70 * dp, "14-favorita"); anotar("la esquina la hace favorita", bool(buscar("Favorites|Favoritos", 5))); foto("15-favorita", 0)

# Bolsillo y mover
camara = total("DCIM/Camera"); familia = total("Pictures/Familia")
atras(); time.sleep(1.5); tocar(r"Camera, .*"); volver_arriba()
llevar(una(4), 48 * dp, fondo - 70 * dp, "16-al-bolsillo"); anotar("al bolsillo", bool(buscar(r"(Pocket|Bolsillo): 1")))
atras(); time.sleep(1.5); tocar(r"Familia, .*"); time.sleep(2); tocar(r"(Pocket|Bolsillo): 1"); foto("17-hoja-bolsillo", 1)
tocar("(Leave in|Dejar en) Familia")
if API >= 30: foto("18-permiso", 1); tocar(PERMITIR)
anotar("dejar en otro álbum la mueve", esperar(lambda: total("Pictures/Familia") == familia + 1 and total("DCIM/Camera") == camara - 1)); foto("19-movida", 1)
if buscar(LISTO, 1):
    tocar(LISTO)
    if API >= 30 and buscar(PERMITIR, 2): tocar(PERMITIR)
    anotar("deshacer la devuelve", esperar(lambda: total("Pictures/Familia") == familia and total("DCIM/Camera") == camara))
else: print("   el aviso ya se había ido")

# Lanzar a un álbum: en la mitad de arriba aparecen los de abajo. Desde un álbum quedan tres destinos, repartidos a lo ancho.
time.sleep(2); atras(); time.sleep(1.5); tocar(r"Familia, .*"); volver_arriba()
antes_f, antes_c = total("Pictures/Familia"), total("DCIM/Camera")
llevar(una(0), ancho / 6, fondo - 292 * dp, "20-a-un-album")
if API >= 30 and buscar(PERMITIR, 3): tocar(PERMITIR)
anotar("lanzar a un álbum la mueve", esperar(lambda: total("DCIM/Camera") == antes_c + 1 and total("Pictures/Familia") == antes_f - 1)); foto("21-en-camara", 1)

# Imán
time.sleep(5); atras(); time.sleep(1.5); tocar("Days|Días"); volver_arriba(); x, y = centro(una(3))
sh(f"input swipe {x} {y} {x} {y} 700 & sleep .6; screencap -p /data/local/tmp/c.png"); open(f"{SALIDA}/22-circulo.png", "wb").write(adb("exec-out", "cat", "/data/local/tmp/c.png", binario=True)); time.sleep(1.5)

# Elegir varias: soltar antes de que se cierre el círculo
def elegidas():
    r = buscar(r"\d+ (selected|elegidas?)", 4); return int((r[0].get("text") or r[0].get("content-desc")).split()[0]) if r else 0
anotar("soltar pronto empieza a elegir", elegidas() == 1)
a, b = centro(una(5)); sh(f"input tap {a} {b}"); time.sleep(1); anotar("tocar otra la agrega", elegidas() == 2)
fila = [n for n in fotos() if abs(centro(n)[1] - centro(una(6))[1]) < 20 * dp]; (x1, y1), (x2, _) = centro(fila[0]), centro(fila[-1])
sh(f"input swipe {x1} {y1} {x2} {y1} 900"); time.sleep(1); van = elegidas(); anotar("deslizar de lado jala la fila", van >= 4, str(van)); foto("22-elegidas", 0)
tocar("Months|Meses"); foto("22-elegidas-meses", 2); anotar("el zoom las conserva", elegidas() == van); tocar("Days|Días"); volver_arriba()
llevar(una(3), 48 * dp, fondo - 70 * dp, "22-elegidas-al-bolsillo"); anotar("se lanzan todas juntas", bool(buscar(rf"(Pocket|Bolsillo): ({van}|{van + 1})", 5)) and elegidas() == 0)
tocar(LISTO); sh(f"input swipe {x} {y} {x} {y} 600"); time.sleep(1); habia = elegidas(); atras(); anotar("atrás deja de elegir", habia == 1 and elegidas() == 0 and bool(buscar("Days|Días", 2)))
sh(f"input swipe {x} {y} {x} {y} 1500"); anotar("mantener y soltar abre el imán", bool(buscar("Same moment|Mismo momento"))); foto("23-iman", 1.5)
anotar("trae las del mismo momento", bool(buscar(r"\d+ .*(same moment|mismo momento).*", 3)) and len(buscar(FOTO)) >= 3)
def jaladas():
    r = buscar(r"\d+ (more photos?|fotos? más)\..*", 3); return int(r[0].get("text").split()[0]) if r else 0
if panel():
    dos_dedos(560, 250); mas = jaladas(); anotar("juntar los dedos jala más", mas > 12, str(mas)); foto("23-iman-mas", 0)
    dos_dedos(250, 380); anotar("separarlos suelta las últimas", 0 < jaladas() < mas or mas > 0 and bool(buscar(r"\d+ .*(same moment|mismo momento).*", 2)))
tocar("Pull more|Jalar más"); tocar("Pull more|Jalar más"); foto("23-iman-lleno", 1.5); mas = jaladas()
tocar("Select|Elegir"); van = elegidas(); anotar("el imán pasa a la selección", van > 12, f"({mas}, {van})"); foto("23-iman-elegidas", 1); atras()
sh(f"input swipe {x} {y} {x} {y} 1500")
tocar("Look alike|Se parecen"); foto("24-parecen", 1.5); atras(); time.sleep(1.5)

# La foto abierta
anotar("tocar abre la foto", tocar(FOTO) and bool(buscar("Magnet|Imán"))); foto("25-visor", 2)
anotar("los seis botones", all(buscar(b, 2) for b in ("Share|Compartir", "(Add to|Remove from) favorites|(Agregar a|Quitar de) favoritos", "Move to another album|Mover a otro álbum", "Pocket|Bolsillo", "Delete|Borrar")))
tocar("Delete|Borrar"); anotar("borrar desde la foto también va al muro", bool(buscar(LISTO, 3))); foto("26-visor-muro", 0); tocar(LISTO)
if panel(): dos_dedos(700, 200); anotar("juntar los dedos cierra la foto", bool(buscar("Days|Días", 4)))
if not buscar("Days|Días", 1): atras()

# Pedir
p = centro(buscar("Ask for what you want|Pide lo que buscas")[0]); sh(f"input tap {p[0]} {p[1]}"); time.sleep(1); sh("input text recibos"); time.sleep(3); foto("27-teclado", 0); anotar("con el teclado sigue el título", bool(buscar("More|Más", 3))); sh("input keyevent 111")
anotar("pedir enseña solo esas", len(buscar(FOTO, 8)) == 6 and bool(buscar("6 (photos|fotos) .*", 3)), str(len(buscar(FOTO)))); foto("27-pedir", 1.5)
tocar("Close|Cerrar"); time.sleep(1.5)
for que in ("Gestures|Gestos", "Trash|Papelera", "Privacy|Privacidad"):
    if que.startswith("Trash") and API < 30: continue
    tocar("More|Más"); anotar(f"menú: {que.split('|')[1]}", tocar(que)); foto("28-" + que.split("|")[1].lower(), 1.5)
    if que.startswith("Trash"):  # la que se borró desde el muro vuelve a su sitio
        habia = total("DCIM/Camera") + total("Pictures"); mantener(FOTO); tocar("Restore|Restaurar"); tocar(PERMITIR)
        anotar("  restaurar la devuelve", esperar(lambda: total("DCIM/Camera") + total("Pictures") == habia + 1))
    atras()
    anotar("  y vuelve", bool(buscar("Years|Años", 4)))

# Los dos temas y la Edición K
sh("cmd uimode night no"); time.sleep(3); foto("30-claro-albumes", 3); tocar("Days|Días"); foto("31-claro-dias", 3); x, y = centro(una(3))
if API >= 30: sh(f"input motionevent DOWN {x} {y}"); time.sleep(.6); sh(f"input motionevent MOVE {x + 90} {y + 200}; input motionevent MOVE {x + 120} {y + 260}"); foto("32-claro-destinos", .8); sh("input motionevent CANCEL 0 0")
sh("cmd uimode night yes"); time.sleep(2)
tocar("Settings|Ajustes"); foto("33-ajustes-normal", 1); anotar("normal: solo oscuro y claro", bool(buscar("Dark|Oscuro")) and not buscar("Forest|Bosque", 1)); atras()
anotar("instalar la edición de prueba", "Success" in adb("install", "-r", os.environ["EDICION"])); abrir(); tocar("Settings|Ajustes")
anotar("con Edición K salen los demás temas", bool(buscar("Test mint|Menta de prueba", 6)) and bool(buscar("Midnight|Medianoche|Classic|Clásico", 2))); foto("34-ajustes-edicion", 0)
tocar("Test mint|Menta de prueba"); atras(); foto("35-tema-de-edicion", 3)
color = Image.open(f"{SALIDA}/35-tema-de-edicion.jpg").getpixel((ancho // 2, int(alto * .965))); anotar("se pinta con el tema", color[1] > color[0] + 6, str(color))
adb("uninstall", "io.github.bolkan009.alkoba.edicionk"); abrir(); foto("36-sin-edicion", 3)
color = Image.open(f"{SALIDA}/36-sin-edicion.jpg").getpixel((ancho // 2, int(alto * .965))); anotar("al quitarla vuelve el oscuro", max(color) < 12 or API < 30 and min(color) > 235, str(color))

# De lado, y la versión que recibe la gente
sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(4); foto("37-de-lado", 1); tocar("Days|Días"); foto("38-de-lado-dias", 2)
sh("settings put system user_rotation 0"); time.sleep(3)
errores = adb("logcat", "-d", "-b", "crash")
adb("uninstall", APP); anotar("instalar versión final", "Success" in adb("install", os.environ["APK_FINAL"])); permisos(); abrir()
tocar("Continue|Continuar", espera=20); time.sleep(4); tocar("Days|Días"); time.sleep(3)
llevar(una(3), ancho * .6, fondo - 30 * dp, "40-final-muro"); anotar("la versión final maneja los gestos", bool(buscar(r"(Wall|Muro): 1 .*")))
errores += adb("logcat", "-d", "-b", "crash")
anotar("sin cierres inesperados", APP not in errores, errores[:3000] if APP in errores else "")
adb("uninstall", APP); sh(f"rm -rf {SD}/DCIM/Camera/IMG_* {SD}/Pictures/Playa {SD}/Pictures/Familia {SD}/Pictures/Recibos; settings put global animator_duration_scale 0")
sh(f"find {SD} -name '.trashed*' -delete 2>/dev/null; content call --uri content://media --method scan_volume --arg external_primary"); time.sleep(3)
# En Android 10, borrar archivos así no los quita del índice, y la prueba siguiente los encontraría al buscar «playa».
if indexadas(): sh("content delete --uri content://media/external/images/media --where \"_display_name like 'IMG_%'\""); time.sleep(2)
print("   fotos que quedan en el índice:", indexadas(), flush=True)
open(f"{SALIDA}/resultado.txt", "w").write(f"Android API {API}\n" + "\n".join(notas) + f"\n\n{len(notas) - manejar.fallos} de {len(notas)}\n")
sys.exit(1 if manejar.fallos else 0)
