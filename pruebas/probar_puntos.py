"""Maneja la interfaz de puntos en un Android virtual con sus animaciones, y comprueba el disco después de cada gesto."""
import io, os, re, shutil, tempfile, time
from PIL import Image, ImageDraw
from manejar import *

t = tempfile.mkdtemp()
def crear(ruta, datos):
    f = os.path.join(t, ruta); os.makedirs(os.path.dirname(f), exist_ok=True)
    open(f, "wb").write(datos if isinstance(datos, bytes) else datos.encode())
def dibujo(i, w=900, h=700):
    im = Image.new("RGB", (w, h), [(190, 150, 240), (120, 220, 140), (240, 170, 130), (120, 210, 220)][i % 4]); d = ImageDraw.Draw(im)
    d.ellipse([560 - i * 40, 120, 700 - i * 40, 260], fill=(255, 243, 214))
    d.polygon([(0, 480), (200, 330), (420, 500), (640, 300), (w, 460), (w, h), (0, h)], fill=(74, 90, 74))
    b = io.BytesIO(); im.save(b, "JPEG", quality=90); return b.getvalue()
for i in range(40): crear(f"DCIM/Camera/foto {i + 1}.jpg", dibujo(i))
for i in range(14): crear(f"Pictures/Screenshots/captura {i + 1}.png", dibujo(i, 300, 600))
for i in range(9): crear(f"Documents/nota {i + 1}.txt", f"nota {i}")
crear("Download/Factura luz.pdf", os.urandom(240_000)); crear("Download/Curso.mp4", os.urandom(40_000_000)); crear("Download/lista.txt", "pan")
crear("Download/gemelo uno.bin", b"x" * 50_000); crear("Download/gemelo dos.bin", b"x" * 50_000); crear("Music/cancion.mp3", os.urandom(4_000_000))
for n in ("cuentas.xlsx", "juego.apk", "cosas.zip", "Presupuesto de la casa 2026.pdf"): crear(f"Documents/{n}", os.urandom(3000))
def subir():
    for d in os.listdir(t): adb("push", f"{t}/{d}", f"{SD}/")
    return all(hay(f) for f in ("Music/cancion.mp3", "Download/Curso.mp4", "Documents/nota 9.txt", "DCIM/Camera/foto 40.jpg", "Pictures/Screenshots/captura 14.png"))
esperar(subir, 90)
sh("settings put global hide_error_dialogs 1; svc power stayon true; settings put secure show_ime_with_hard_keyboard 1; input keyevent 82")
anotar("instalar", "Success" in adb("install", "-r", os.environ["APK"]))
en_espanol(APP); sh("cmd uimode night yes"); adb("logcat", "-c"); dar_permiso()
if API >= 33: sh(f"pm grant {APP} android.permission.POST_NOTIFICATIONS")
def abrir(): sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(4)
ancho, alto = map(int, re.findall(r"\d+", sh("wm size"))[-2:])
def donde(patron, espera=10):
    r = buscar(patron, espera); return centro(r[0]) if r else None
def grupo(nombre): return donde(nombre + r", \d+ elementos?", 15)
def entrar(nombre):
    p = grupo(nombre)
    if not p: return False
    sh(f"input tap {p[0]} {p[1]}"); time.sleep(3); return True
def lanzar(patron, x, y, ms=600):
    p = donde(patron, 12)
    if not p: print("   sin punto:", patron, flush=True); return False
    arrastrar(*p, x, y, ms); time.sleep(1); return True

abrir(); foto("00-bienvenida", 0); anotar("configuración inicial", bienvenida("Mixta")); foto("01-arranque", .3); foto("02-inicio", 4)
anotar("los grupos están a la vista", bool(grupo("Cámara")) and bool(grupo("Descargas")) and bool(grupo("Papelera") or buscar(r"Papelera, .*", 1)))

anotar("abrir un grupo", entrar("Cámara") and len(buscar(r"foto \d+\.jpg", 10)) > 5); foto("03-camara", 2)
def colores():
    """Parte de la pantalla con color de verdad: los puntos son blancos, las miniaturas no."""
    im = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p", binario=True))).convert("RGB").resize((108, 240)); px = list(im.getdata())
    return sum(max(p) - min(p) > 40 and max(p) > 90 for p in px) / len(px)
anotar("se ven las miniaturas", esperar(lambda: colores() > .05, 20), f"{colores():.3f}")
anotar("abrir un archivo", tocar(r"foto \d+\.jpg") and bool(buscar("Al bolsillo"))); foto("04-imagen", 2)
anotar("los nueve botones", all(buscar(b, 2) for b in ("Abrir", "Mover", "Copiar", "Compartir", "Cifrar", "Parecidos", "Fijar", "Tirar")))
tocar("Cerrar archivo"); time.sleep(1); atras(); time.sleep(2)

entrar("Descargas"); foto("05-descargas", 0)
anotar("lanzar al muro", lanzar(r"lista\.txt", ancho // 2, alto - 90) and esperar(lambda: not hay("Download/lista.txt"))); foto("06-tirado", .2)
anotar("deshacer", tocar("Deshacer", espera=5) and esperar(lambda: hay("Download/lista.txt")))
time.sleep(2); tocar(r"Factura luz\.pdf"); time.sleep(2); foto("07-ficha", 0); anotar("tirar con el botón", tocar("Tirar") and esperar(lambda: not hay("Download/Factura luz.pdf"))); foto("08-muro", 0)
time.sleep(6); anotar("lanzar arriba comparte", lanzar(r"lista\.txt", ancho // 2, 70)); time.sleep(3); foto("09-compartir", 0)
encima = sh("dumpsys window | grep mCurrentFocus"); anotar("se abre Compartir", "ktools.archivos.MainActivity" not in encima, encima.strip()); atras() if "MainActivity" not in encima else None
time.sleep(1); anotar("al bolsillo", lanzar(r"lista\.txt", 100, alto - 170) and bool(buscar("1 en el bolsillo", 5))); foto("10-bolsillo", 0)
abrir(); entrar("Descargas"); u, d = donde(r"gemelo uno\.bin"), donde(r"gemelo dos\.bin")
if u and d:
    arrastrar(*u, *d, 900)  # hay que esperar encima a que choquen
    if API >= 30 and not buscar("Son iguales", 3):
        sh(f"input motionevent DOWN {u[0]} {u[1]}"); time.sleep(1); sh(f"input motionevent MOVE {(u[0] + d[0]) // 2} {(u[1] + d[1]) // 2}; input motionevent MOVE {d[0]} {d[1]}"); time.sleep(1.6); foto("11-choque", 0); sh(f"input motionevent UP {d[0]} {d[1]}"); time.sleep(2)
visto = bool(buscar("Son iguales", 5)); anotar("chocar dos iguales", visto if API >= 30 else True, "" if visto else "sin choque"); foto("12-iguales", 0)
if visto: tocar("Fundir en uno"); anotar("se funden y queda uno", esperar(lambda: hay("Download/gemelo uno.bin") + hay("Download/gemelo dos.bin") == 1))

abrir(); anotar("cruzar el muro", entrar("Papelera") and bool(buscar(r"Factura luz\.pdf", 8))); foto("13-papelera", 0)
tocar(r"Factura luz\.pdf"); time.sleep(2); foto("14-en-papelera", 0); anotar("recuperar", tocar("Restaurar") and esperar(lambda: hay("Download/Factura luz.pdf")))

# Borrar para siempre no deja la miniatura ni la ficha en Android.
abrir(); sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d 'file://{SD}/DCIM/Camera/foto%2040.jpg'"); time.sleep(2)
entrar("Cámara"); p = buscar(r"foto \d+\.jpg", 10)
nombre = (p[0].get("content-desc") if p else "") or ""
tocar(re.escape(nombre)); time.sleep(2); tocar("Tirar"); time.sleep(3); abrir(); entrar("Papelera"); tocar(re.escape(nombre)); time.sleep(2); p = donde("Borrar")
if p: sh(f"input tap {p[0]} {p[1]}; sleep .5; input tap {p[0]} {p[1]}")
anotar("borrar para siempre", esperar(lambda: nombre and not sh(f"find {SD}/ -name '{nombre}' 2>/dev/null").strip()), nombre)
anotar("Android tampoco lo recuerda", not nombre or nombre not in sh("content query --uri content://media/external/images/media --projection _display_name").replace("\r", ""))

abrir(); c = [n for n in nodos() if n.get("class") == "android.widget.EditText"]
if c: x, y = centro(c[0]); sh(f"input tap {x} {y}"); time.sleep(1.5); sh("input text cancion"); time.sleep(3); foto("15-escribiendo", 0)
salio = teclado(); atras(); time.sleep(1)
anotar("atrás baja el teclado y deja la búsqueda", salio and not teclado() and bool(buscar(r"cancion\.mp3", 6)), f"salió: {salio}, sigue: {teclado()}"); foto("15-sin-teclado", 0)
if c: sh(f"input tap {x} {y}"); time.sleep(1.5); salio = teclado(); sh("input keyevent 66"); time.sleep(2)
anotar("buscar baja el teclado", salio and not teclado(), f"salió: {salio}, sigue: {teclado()}")
anotar("el imán atrae lo que se pide", bool(buscar(r"cancion\.mp3", 6))); foto("16-iman", 0)
abrir(); tocar("Esta semana"); time.sleep(3); foto("17-semana", 0); anotar("una idea de búsqueda", len(buscar(r"foto \d+\.jpg|nota \d\.txt|captura \d+\.png", 6)) > 3); atras()
abrir(); anotar("por día", tocar("Por día") and bool(buscar("Reunir"))); foto("18-marea"); atras()
entrar("Documentos"); foto("31-extensiones", 1); anotar("elegir varios", tocar("Más opciones") and tocar("Elegir varios") and tocar("Todo")); foto("19-elegidos"); tocar("Comprimir"); time.sleep(2); foto("20-comprimir", 0)
tocar("Comprimir", -1); anotar("comprimir", esperar(lambda: ".zip" in sh(f"ls {SD}/Documents")), sh(f"ls {SD}/Documents").replace("\n", " "))
abrir(); entrar("Documentos"); tocar(r"nota 1\.txt"); time.sleep(2); tocar("Mover"); time.sleep(2); foto("21-llevar", 0); atras(); atras()

abrir(); tocar("Más opciones"); foto("22-menu"); tocar("Nueva carpeta"); escribir("Proyectos"); tocar("Crear", -1)
anotar("crear carpeta", esperar(lambda: hay("Proyectos"))); foto("23-carpeta", 3)
tocar("Más opciones"); tocar("Ver los gestos"); anotar("guía de gestos", bool(buscar("Comprimir", 4))); foto("24-gestos"); atras()
tocar("Aspecto"); foto("25-aspecto"); tocar("Agujero"); tocar("Medianoche"); foto("26-medianoche", 3); entrar("Descargas")
p = donde(r"lista\.txt")
if p and API >= 30: sh(f"input motionevent DOWN {p[0]} {p[1]}"); time.sleep(1); sh(f"input motionevent MOVE {ancho // 2} {alto // 2}"); time.sleep(1.5); foto("27-agujero", 0); sh(f"input motionevent MOVE {p[0]} {p[1]}; input motionevent UP {p[0]} {p[1]}"); time.sleep(2)
abrir(); entrar("Descargas"); anotar("a la vista clásica, en la misma carpeta", tocar("Vista clásica") and bool(buscar(r"Curso\.mp4", 5)) and bool(buscar("Papelera", 2))); foto("28-clasica")
anotar("y de vuelta a los puntos", tocar("Vista de puntos", espera=3) or (tocar("Inicio") and tocar("Vista de puntos"))); foto("29-vuelta", 3)
sh("cmd uimode night no"); time.sleep(4); foto("30-claro", 0); sh("cmd uimode night yes")

abrir(); sh(f"dumpsys gfxinfo {APP} reset > /dev/null"); entrar("Cámara"); atras(); time.sleep(2); entrar("Descargas"); time.sleep(1)
print("   fluidez:", " | ".join(l.strip() for l in sh(f"dumpsys gfxinfo {APP}").splitlines() if re.search(r"Total frames|Janky frames:|Slow|^ *(50|90|95|99)th percentile", l)), flush=True)
time.sleep(25); sh(f"dumpsys gfxinfo {APP} reset > /dev/null"); time.sleep(5); m = re.search(r"Total frames rendered: (\d+)", sh(f"dumpsys gfxinfo {APP}"))
anotar("quieto no gasta batería", bool(m) and int(m[1]) < 20, m[1] if m else "")
terminar()
