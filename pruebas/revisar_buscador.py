"""Revisa si el buscador estorba: si el teclado baja al darle a buscar y qué cierra Atrás. Solo observa y apunta. Uso: script API carpeta."""
import io, os, re, sys, tempfile, time
from PIL import Image
import manejar
from manejar import *

APP = "io.github.bolkan009.alkoba.galeria"
PANTALLA = f"{APP}/dev.ktools.galeria.MainActivity"
t = tempfile.mkdtemp()
for carpeta, n, p in (("DCIM/Camera", 12, "c"), ("Pictures/Recibos", 6, "reci")):
    os.makedirs(f"{t}/{carpeta}")
    for i in range(n): Image.new("RGB", (800, 600), (60 + i * 15, 120, 200 - i * 12)).save(f"{t}/{carpeta}/IMG_202611{i + 1:02}_120100_{p}{i:02}.jpg")
def indexadas(): return sh("content query --uri content://media/external/images/media --projection _display_name").count("_display_name=IMG_")
for _ in range(5):
    for d in ("DCIM", "Pictures"): adb("push", f"{t}/{d}", f"{SD}/")
    for f in sh(f"find {SD}/DCIM {SD}/Pictures -name 'IMG_*'").split(): sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{f}")
    sh("content call --uri content://media --method scan_volume --arg external_primary")
    if esperar(lambda: indexadas() >= 18, 30): break
sh("settings put secure show_ime_with_hard_keyboard 1; settings put global hide_error_dialogs 1; settings put secure stylus_handwriting_enabled 0; settings put secure immersive_mode_confirmations confirmed; svc power stayon true; input keyevent 82")
ancho, alto = map(int, re.findall(r"\d+", sh("wm size"))[-2:])
dp = int(re.findall(r"\d+", sh("wm density"))[-1]) / 160


def teclado(): return "mInputShown=true" in sh("dumpsys input_method")
def delante(): return APP in "".join(l for l in sh("dumpsys window").splitlines() if "mCurrentFocus" in l)
def estado():
    s = {"teclado": teclado(), "en la app": delante()}
    if s["en la app"]:
        ns = nodos(); c = [n for n in ns if n.get("class") == "android.widget.EditText"]
        s["barra"] = c[0].get("text") if c else None; s["cursor"] = c[0].get("focused") if c else None
        s["textos"] = [n.get("text") or n.get("content-desc") for n in ns if n.get("text") or n.get("content-desc")][:7]
    return s
def decir(que): time.sleep(1.5); s = estado(); print(f"DATO  {que}: {s}", flush=True); notas.append(f"DATO  {que}: {s}"); return s
def abrir(): sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(4)
def barra():
    c = [n for n in nodos() if n.get("class") == "android.widget.EditText"]
    if c: x, y = centro(c[0]); sh(f"input tap {x} {y}"); return esperar(teclado, 6)
# La tecla de buscar del teclado: abajo a la derecha, encima de la barra de navegación.
LUPA = f"input tap {int(ancho - 30 * dp)} {{}}"
def lupa_y():
    m = re.search(r"mStable=\[\d+,\d+\]\[\d+,(\d+)\]|mStableInsets.*?bottom=(\d+)", sh("dumpsys window displays"))
    abajo = int(m[1]) if m and m[1] else alto - int((48 if API < 31 else 24) * dp)
    return abajo


def buscar_y_lupa(seguido=False):
    """Escribe y da a la lupa. Prueba alturas hasta acertar la tecla; devuelve si el teclado bajó."""
    global Y
    sh("input text recibos" + ("; " + LUPA.format(Y) if seguido else ""))
    if not seguido: time.sleep(1); sh(LUPA.format(Y))
    return esperar(lambda: not teclado(), 5)


anotar("instalar", "Success" in adb("install", "-r", os.environ["APK"]))
for p in ("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE"): sh(f"pm grant {APP} android.permission.{p}")
abrir(); tocar("Continue|Continuar", espera=20); time.sleep(4)

for donde in ("puntos", "lista"):
    def entrar():
        abrir()
        if donde == "lista": tocar("Search|Buscar")
        return barra()
    if donde == "lista": tocar("More|Más"); tocar("View as list|Ver como lista"); time.sleep(2)
    print("==", donde, flush=True)
    anotar(f"{donde}: sale el teclado", bool(entrar())); foto(f"{donde}-1-teclado", 0)
    # Se averigua a qué altura está la tecla de buscar con un intento de calibración
    sh("input text recibos"); time.sleep(1); foto(f"{donde}-2-escrito", 0); Y = None
    for arriba in (28, 40, 54, 70):
        y = int(lupa_y() - arriba * dp); sh(LUPA.format(y))
        if esperar(lambda: not teclado(), 3): Y = y; break
    anotar(f"{donde}: la lupa baja el teclado", Y is not None, f"y={Y} de {alto}"); decir(f"{donde}: tras buscar"); foto(f"{donde}-3-buscado", 0)
    if Y is None: Y = int(lupa_y() - 40 * dp)
    atras(); decir(f"{donde}: tras buscar, Atrás 1"); foto(f"{donde}-4-atras1", 0)
    if delante(): atras(); decir(f"{donde}: tras buscar, Atrás 2"); foto(f"{donde}-5-atras2", 0)
    bajo = []
    for i in range(6): entrar(); bajo.append(buscar_y_lupa(seguido=i % 2 == 1)); time.sleep(1.5); bajo[-1] = bajo[-1] and not teclado()
    anotar(f"{donde}: baja siempre (6 veces)", all(bajo), str(bajo))
    entrar(); sh("input text recibos"); time.sleep(1.5); atras(); decir(f"{donde}: escribiendo, Atrás 1"); foto(f"{donde}-6-escribiendo-atras1", 0)
    if delante(): atras(); decir(f"{donde}: escribiendo, Atrás 2")
    if delante(): atras(); decir(f"{donde}: escribiendo, Atrás 3")
    entrar(); atras(); decir(f"{donde}: barra vacía, Atrás 1")
    if donde == "puntos":
        entrar(); sh("input text recibos"); time.sleep(1.5); tocar("Months|Meses"); decir("puntos: escribiendo, tocar Meses"); foto("puntos-7-meses", 0)
        entrar(); tocar("This week|Esta semana|Videos|Vídeos"); decir("puntos: teclado abierto, tocar una sugerencia"); foto("puntos-8-sugerencia", 0)
    else:
        entrar(); sh("input text recibos"); time.sleep(1.5); sh(f"input swipe {ancho//2} {int(alto*.45)} {ancho//2} {int(alto*.2)} 300"); decir("lista: escribiendo, deslizar las fotos")
open(f"{SALIDA}/resultado.txt", "w").write("\n".join(notas) + "\n")
