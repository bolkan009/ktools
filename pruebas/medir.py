"""Compara la fluidez de dos versiones con miles de fotos. Uso: medir.py anterior.apk nueva.apk foto.jpg grande.jpg"""
import io, re, statistics, subprocess, sys, time
from PIL import Image, ImageStat

APP, CUANTAS = "dev.ktools.galeria", 6000


def adb(*a, binario=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=600)
    return r.stdout if binario else (r.stdout + r.stderr).decode(errors="replace")


def sh(orden): return adb("shell", orden)
ancho, alto = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])


def hay_fotos():
    im = Image.open(io.BytesIO(adb("exec-out", "screencap", "-p", binario=True))).convert("RGB")
    return max(ImageStat.Stat(im.crop((40, alto // 3, ancho // 4, alto // 3 + 400))).stddev) > 12


def cpu():
    c = sh(f"cat /proc/$(pidof {APP})/stat").rsplit(")", 1)[-1].split(); return (int(c[11]) + int(c[12])) * 10


def principal():
    """CPU del hilo que prepara cada cuadro: no depende de que el emulador dibuje por software."""
    c = sh(f"p=$(pidof {APP}); cat /proc/$p/task/$p/stat").rsplit(")", 1)[-1].split(); return (int(c[11]) + int(c[12])) * 10


def tocar_foto():
    """Abre una foto y comprueba que se abrió."""
    for y in (.5, .6, .4, .7):
        time.sleep(2); sh(f"input tap {ancho//2} {int(alto*y)}"); time.sleep(3)
        sh("uiautomator dump /sdcard/v.xml")
        if re.search('content-desc="Share"', sh("cat /sdcard/v.xml")): return
    print("No se abrió ninguna foto")


def dato(t, que): return (re.findall(que + r": (.*)", t) or ["?"])[0]


def empezar_traza(): sh("atrace --async_start -b 40000 view res am")


def traza():
    """Los tramos que Android anotó de la app: (hilo, nombre, inicio, duración) en milisegundos."""
    t, pid, abiertos, tramos = sh("atrace --async_stop"), sh(f"pidof {APP}").strip(), {}, []
    for hilo, seg, tipo, p, nombre in re.findall(r"-(\d+) .*?(\d+\.\d+): tracing_mark_write: ([BE])\|?(\d*)\|?([^\r\n]*)", t):
        ms = float(seg) * 1000
        if tipo == "B": abiertos.setdefault(hilo, []).append((p, nombre, ms))
        elif abiertos.get(hilo):
            p, nombre, desde = abiertos[hilo].pop()
            if p == pid: tramos.append((hilo, nombre, desde, ms - desde, len(abiertos[hilo])))
    return pid, tramos


def resumen(nombre):
    pid, tramos = traza()
    cuadros = sorted(d for h, n, _, d, _ in tramos if h == pid and n.startswith("Choreographer#doFrame"))
    fotos = sorted(d for _, n, _, d, _ in tramos if n.startswith("ImageDecoder#decode"))
    def p(l, x): return f"{l[int((len(l) - 1) * x)]:.1f}" if l else "?"
    print(f"MEDIDA {nombre}: preparar cuadro p50 {p(cuadros, .5)} p90 {p(cuadros, .9)} p99 {p(cuadros, .99)} ms, más de 8 ms: {sum(d > 8 for d in cuadros)} de {len(cuadros)}"
          f" · abrir imagen p50 {p(fotos, .5)} p90 {p(fotos, .9)} ms, total {sum(fotos):.0f} ms en {len(fotos)}")


def arranque(nombre):
    """En qué se va el tiempo desde que se toca el icono."""
    sh(f"am force-stop {APP}"); time.sleep(2); empezar_traza(); sh(f"am start -W -n {APP}/.MainActivity"); time.sleep(5)
    pid, tramos = traza()
    if not tramos: return print(f"MEDIDA {nombre} arranque: sin traza")
    cero = min(t[2] for t in tramos)
    linea = [f"{n[:40]} {desde - cero:.0f}+{d:.0f}" for h, n, desde, d, hondo in sorted(tramos, key=lambda t: t[2]) if h == pid and d > 25]
    fotos = [desde + d - cero for _, n, desde, d, _ in tramos if n.startswith("ImageDecoder#decode")]
    print(f"MEDIDA {nombre} arranque: primera imagen a los {min(fotos, default=0):.0f} ms, 20 imágenes a los {(sorted(fotos)[19:20] or [0])[0]:.0f} ms · " + " | ".join(linea[:25]))


def recorrer(nombre):
    """Baja por la lista y pasa fotos en el visor."""
    sh(f"dumpsys gfxinfo {APP} reset"); c0 = cpu(); h0 = principal(); empezar_traza()
    for _ in range(12): sh(f"input swipe {ancho//2} {int(alto*.75)} {ancho//2} {int(alto*.3)} 120"); time.sleep(.6)
    c_lista = f"{cpu() - c0} ms, hilo principal {principal() - h0}"; lista = sh(f"dumpsys gfxinfo {APP}"); resumen(nombre + " lista")
    tocar_foto(); sh(f"dumpsys gfxinfo {APP} reset"); c0 = cpu(); h0 = principal(); empezar_traza()
    for _ in range(12): sh(f"input swipe {int(ancho*.85)} {alto//2} {int(ancho*.1)} {alto//2} 120"); time.sleep(.8)
    c_visor = f"{cpu() - c0} ms, hilo principal {principal() - h0}"; visor = sh(f"dumpsys gfxinfo {APP}"); resumen(nombre + " visor")
    for que, t, c in (("lista", lista, c_lista), ("visor", visor, c_visor)):
        print(f"MEDIDA {nombre} {que}: CPU {c} ms · lentos {dato(t, 'Janky frames')} de {dato(t, 'Total frames rendered')} · p50 {dato(t, '50th percentile')} · p90 {dato(t, '90th percentile')} · p99 {dato(t, '99th percentile')}")
    print(f"MEDIDA {nombre} memoria: {dato(sh(f'dumpsys meminfo {APP}'), 'TOTAL PSS').split()[0]} KB")
    sh("input keyevent 4"); time.sleep(1)


sh("svc power stayon true; input keyevent 82; settings put global hide_error_dialogs 1; mkdir -p /sdcard/DCIM/Muchas")
adb("push", sys.argv[3], "/data/local/tmp/f.jpg"); adb("push", sys.argv[4], "/data/local/tmp/g.jpg")  # las 80 más nuevas pesan como las de un teléfono
sh(f"cd /sdcard/DCIM/Muchas; i=0; while [ $i -lt {CUANTAS} ]; do d=$((i/20)); [ $i -lt {CUANTAS - 80} ] && f=f || f=g; cp /data/local/tmp/$f.jpg "
   "IMG_$((2015+d/336))$(printf %02d $((d/28%12+1)))$(printf %02d $((d%28+1)))_10$(printf %02d $((i%60)))$(printf %02d $((i%53))).jpg; i=$((i+1)); done")
print(sh("content call --method scan_volume --uri content://media --arg external_primary"))
for nombre, apk in (("anterior", sys.argv[1]), ("nueva", sys.argv[2])):
    adb("uninstall", APP); print(adb("install", apk).strip())
    for p in ("READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_EXTERNAL_STORAGE"): sh(f"pm grant {APP} android.permission.{p}")
    sh(f"am start -W -n {APP}/.MainActivity"); time.sleep(6)
    sh("uiautomator dump /sdcard/v.xml"); b = re.search(r'text="Continue"[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', sh("cat /sdcard/v.xml"))
    if b: x0, y0, x1, y1 = map(int, b.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}")
    time.sleep(45)  # primera vez: lee las fechas
    # Recién instalada, Android aún no la ha optimizado: así va los primeros días.
    sh(f"am force-stop {APP}; am start -W -n {APP}/.MainActivity"); time.sleep(6); arranque(nombre + " sin optimizar"); recorrer(nombre + " sin optimizar")
    print(sh(f"cmd package compile -m speed-profile -f {APP}"))  # lo que Android hace solo mientras el teléfono carga
    abrir, volver = [], []
    for _ in range(6):
        sh(f"am force-stop {APP}"); time.sleep(2); t = time.time(); sh(f"am start -n {APP}/.MainActivity")
        while not hay_fotos() and time.time() - t < 30: pass
        abrir.append(time.time() - t); time.sleep(4)
    for _ in range(6):
        sh("input keyevent 3"); time.sleep(2); a = cpu(); sh(f"am start -n {APP}/.MainActivity"); time.sleep(4); volver.append(cpu() - a)
    print(f"MEDIDA {nombre}: abrir {statistics.median(abrir):.2f} s {[round(x, 2) for x in abrir]} · CPU al volver {statistics.median(volver)} ms {volver}")
    arranque(nombre); recorrer(nombre)
