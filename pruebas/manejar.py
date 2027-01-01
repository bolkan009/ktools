"""Lo que comparten las pruebas de Archivos y de Alkoba Red: tocar la pantalla de un Android virtual y anotar resultados. Uso: script API carpeta."""
import io, os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from PIL import Image

API, SALIDA = int(sys.argv[1]), sys.argv[2]
APP, SD = "io.github.bolkan009.alkoba.archivos", "/sdcard"
PANTALLA = f"{APP}/dev.ktools.archivos.MainActivity"
os.makedirs(SALIDA, exist_ok=True)
notas, fallos = [], 0


def adb(*a, binario=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=180)
    return r.stdout if binario else (r.stdout + r.stderr).decode(errors="replace")


def sh(orden): return adb("shell", orden)
def hay(ruta): return "si" in sh(f"[ -e '{SD}/{ruta}' ] && echo si")
def leer(ruta): return sh(f"cat '{SD}/{ruta}'").strip()


def foto(nombre, espera=1.2):
    time.sleep(espera)
    im = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p", binario=True))).convert("RGB")
    im.save(f"{SALIDA}/{nombre}.jpg", quality=88)
    if max(im.convert("L").getextrema()) < 40:  # normal en una carpeta cifrada; en otro sitio, no
        print(f"   captura negra: {nombre}", sh("dumpsys window windows | grep -E '^ *Window #|SECURE|mCurrentFocus'; dumpsys power | grep -E 'mWakefulness='")[:1800], flush=True)


def nodos():
    for _ in range(4):
        sh("rm -f /data/local/tmp/v.xml; uiautomator dump /data/local/tmp/v.xml")
        t = sh("cat /data/local/tmp/v.xml")
        if "<hierarchy" in t:
            r = list(ET.fromstring(t[t.index("<?xml") if "<?xml" in t else t.index("<hierarchy"):].strip()).iter("node"))
            # Un emulador lento avisa de que otra app, como su lanzador, no responde. Si fuera Alkoba, lo cuenta el registro.
            espera = [n for n in r if n.get("resource-id") == "android:id/aerr_wait"]
            if not espera: return r
            x, y = centro(espera[0]); sh(f"input tap {x} {y}"); time.sleep(3); continue
        time.sleep(1)
    return []


def buscar(patron, espera=8):
    limite = time.time() + espera
    while True:
        r = [n for n in nodos() if re.fullmatch(patron, n.get("text") or "") or re.fullmatch(patron, n.get("content-desc") or "")]
        if r or time.time() > limite:
            return r


def centro(n):
    a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
    return (a + c) // 2, (b + d) // 2


def tocar(patron, cual=0, espera=8):
    r = buscar(patron, espera)
    if not r or len(r) <= abs(cual) - (cual < 0):
        print("   no encontrado:", patron, [n.get("text") or n.get("content-desc") for n in nodos() if n.get("text") or n.get("content-desc")][:40], flush=True)
        return False
    x, y = centro(r[cual]); sh(f"input tap {x} {y}"); time.sleep(1)
    return True


def mantener(patron):
    r = buscar(patron)
    if not r: return False
    x, y = centro(r[0]); sh(f"input swipe {x} {y} {x} {y} 900"); time.sleep(1)
    return True


def anotar(que, bien, extra=""):
    global fallos
    fallos += not bien
    notas.append(f"{'BIEN ' if bien else 'FALLA'} {que} {extra}".rstrip()); print(notas[-1], flush=True)
    if not bien: foto(f"falla-{len(notas):02d}", 0)


def esperar(condicion, segundos=15):
    limite = time.time() + segundos
    while time.time() < limite:
        if condicion(): return True
        time.sleep(.7)
    return False


def escribir(texto):
    """La app deja marcado el nombre sin la extensión, así que basta con teclear encima."""
    # Letra a letra: todas de golpe, un emulador lento las puede desordenar.
    sh("; ".join(f"input text '{c}'" for c in re.findall("%s|.", texto))); time.sleep(.8)


def rellenar(cual, texto):
    """Se busca cada campo justo antes de tocarlo: al salir el teclado, todo se mueve."""
    c = [n for n in nodos() if n.get("class") == "android.widget.EditText"]
    if len(c) > cual:
        x, y = centro(c[cual]); sh(f"input tap {x} {y}"); time.sleep(1.2); sh(f"input text {texto}"); time.sleep(.8)


def atras(): sh("input keyevent 4"); time.sleep(1)
def bajar(): sh("input swipe 500 1700 500 500 300"); time.sleep(1)


def poco():
    """Baja un poco y sin inercia, para no pasarse de largo."""
    sh("input swipe 500 1500 500 1000 900"); time.sleep(1)


def hasta(patron, veces=5):
    """Baja por la pantalla hasta ver algo y lo toca."""
    for _ in range(veces):
        if buscar(patron, 1): return tocar(patron)
        bajar()
    return tocar(patron)


def huella(ruta): return sh(f"sha256sum '{SD}/{ruta}'").split()[0]


def ir(ruta):
    """Vuelve a la raíz tocando Archivos y baja carpeta a carpeta."""
    sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(2)
    bien = tocar("Archivos", -1)
    for c in ruta: bien = hasta(re.escape(c)) and bien
    return bien


def bienvenida(modo="Solo clásica"):
    """Pasa por la configuración inicial, que sale una sola vez, eligiendo cómo explorar."""
    bien = tocar(modo, espera=20)
    for _ in range(3): bien = tocar("Siguiente") and bien
    return tocar("Empezar") and bien


def arrastrar(x, y, a, b, ms=700):
    """Mantiene pulsado y arrastra."""
    if API < 30: sh(f"input draganddrop {x} {y} {a} {b} {ms}")
    else:  # desde Android 12, draganddrop empieza a mover antes de que acabe la pulsación larga
        pasos = "; ".join(f"input motionevent MOVE {x + (a - x) * i // 5} {y + (b - y) * i // 5}" for i in range(1, 6))
        sh(f"input motionevent DOWN {x} {y}; sleep .8; {pasos}; sleep .3; input motionevent UP {a} {b}")
    time.sleep(1.5)


def en_espanol(*apps):
    if API >= 33:
        for a in apps: sh(f"cmd locale set-app-locales {a} --locales es-ES")
    else:
        adb("root"); time.sleep(4); adb("wait-for-device")
        sh("setprop persist.sys.locale es-ES; stop; start"); time.sleep(8)
        esperar(lambda: "1" in sh("getprop sys.boot_completed") and "mCurrentFocus" in sh("dumpsys window"), 120); time.sleep(25)
        sh("input keyevent 82")


def dar_permiso():
    if API >= 30:
        sh(f"appops set --uid {APP} MANAGE_EXTERNAL_STORAGE allow")
    else:
        for p in ("READ", "WRITE"): sh(f"pm grant {APP} android.permission.{p}_EXTERNAL_STORAGE")


def terminar():
    registro = adb("logcat", "-d")
    # Solo las de Alkoba: «uiautomator», que lee la pantalla para estas pruebas, también se cae a veces.
    m = re.search(r"FATAL EXCEPTION[^\n]*\n[^\n]*Process: io\.github\.bolkan009\.alkoba|ANR in io\.github\.bolkan009\.alkoba", registro)
    caidas, i = bool(m), m.start() if m else -1
    anotar("sin cierres inesperados", not caidas, registro[i:i + 2500] if i >= 0 else "")
    anotar("sin restos de copias a medias", ".ktparte" not in sh(f"find {SD} -name '*.ktparte' 2>/dev/null"))
    open(f"{SALIDA}/resultado.txt", "w").write("\n".join(notas) + f"\n\n{len(notas) - fallos} de {len(notas)}\n")
    sys.exit(1 if fallos else 0)
