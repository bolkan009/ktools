"""Maneja Archivos en un Android virtual, comprueba el disco después de cada acción y toma capturas."""
import hashlib, io, os, re, shutil, subprocess, tarfile, tempfile, time, zipfile
from PIL import Image, ImageDraw
from manejar import *

# --- Archivos inventados ---
t = tempfile.mkdtemp()
def crear(ruta, datos):
    f = os.path.join(t, ruta); os.makedirs(os.path.dirname(f), exist_ok=True)
    open(f, "wb").write(datos if isinstance(datos, bytes) else datos.encode())
def dibujo(i, w=900, h=700):
    im = Image.new("RGB", (w, h), [(190, 150, 240), (120, 220, 140), (240, 170, 130), (120, 210, 220)][i % 4]); d = ImageDraw.Draw(im)
    d.ellipse([560 - i * 60, 120, 700 - i * 60, 260], fill=(255, 243, 214))
    d.polygon([(0, 480), (200, 330), (420, 500), (640, 300), (w, 460), (w, h), (0, h)], fill=[(104, 140, 78), (126, 78, 140), (74, 140, 124), (140, 76, 76)][i % 4])
    d.polygon([(0, 600), (260, 470), (500, 620), (760, 480), (w, 590), (w, h), (0, h)], fill=(50, 62, 36))
    b = io.BytesIO(); im.save(b, "JPEG", quality=92); return b.getvalue()
for i in range(6): crear(f"Pictures/Viaje/foto {i + 1}.jpg", dibujo(i))
im = Image.open(io.BytesIO(dibujo(3))); ex = im.getexif(); ex[0x010F] = "Alkoba"; ex[0x0110] = "Prueba 1"
ex.get_ifd(0x8825).update({1: "N", 2: (19.0, 26.0, 0.0), 3: "W", 4: (99.0, 8.0, 0.0)})
b = io.BytesIO(); im.save(b, "JPEG", quality=92, exif=ex); CON_GPS = b.getvalue()
crear("DCIM/con gps.jpg", CON_GPS)
crear("Download/copia de foto.jpg", dibujo(0))
crear("Download/Factura luz.pdf", b"%PDF-1.4\n" + os.urandom(240_000))
crear("Download/Contrato.docx", os.urandom(86_000))
crear("Download/Presupuesto 2026.xlsx", os.urandom(44_000))
crear("Download/Curso completo.mp4", os.urandom(46_000_000))
crear("Music/Cancion demo.mp3", os.urandom(5_200_000))
crear("Music/Ensayo.flac", os.urandom(18_000_000))
crear("Documents/notas.txt", "Lista de la compra\n- pan\n- café\n")
crear("Documents/Trabajo/informe 2.txt", "dos"); crear("Documents/Trabajo/informe 10.txt", "diez")
crear("Documents/Destino/notas.txt", "la que ya estaba")
b = io.BytesIO()
with zipfile.ZipFile(b, "w", zipfile.ZIP_DEFLATED) as z: z.writestr("Apuntes/tema 1.txt", "uno"); z.writestr("Apuntes/tema 2.txt", "dos"); z.writestr("leeme.txt", "hola")
crear("Download/apuntes.zip", b.getvalue())
b = io.BytesIO()
with zipfile.ZipFile(b, "w") as z: z.writestr("../../escapado.txt", "mal")
crear("Download/malicioso.zip", b.getvalue())
# Comprimidos de otros programas: los RAR vienen de las pruebas de libarchive, y el 7z y los TAR se hacen aquí.
for f in os.listdir("pruebas/comprimidos"):
    if f.endswith((".rar", ".7z")): crear(f"Comprimidos/{f}", open(f"pruebas/comprimidos/{f}", "rb").read())
p7 = tempfile.mkdtemp(); os.makedirs(f"{p7}/Año nuevo"); GRANDE = os.urandom(3_000_000)
open(f"{p7}/Año nuevo/ñandú.txt", "w").write("hola 7z"); open(f"{p7}/datos.bin", "wb").write(GRANDE)
if shutil.which("7z"):
    subprocess.run(["7z", "a", "-bd", f"{p7}/siete.7z", "Año nuevo", "datos.bin"], cwd=p7, check=True, stdout=subprocess.DEVNULL)
    subprocess.run(["7z", "a", "-bd", "-pclave123", f"{p7}/siete-clave.7z", "datos.bin"], cwd=p7, check=True, stdout=subprocess.DEVNULL)
    for f in ("siete.7z", "siete-clave.7z"): crear(f"Comprimidos/{f}", open(f"{p7}/{f}", "rb").read())
b = io.BytesIO()
with tarfile.open(fileobj=b, mode="w:gz") as z: z.add(f"{p7}/Año nuevo", "./Año nuevo"); z.add(f"{p7}/datos.bin", "./datos.bin")
crear("Comprimidos/cinta.tar.gz", b.getvalue())
b = io.BytesIO()
with tarfile.open(fileobj=b, mode="w") as z:
    i = tarfile.TarInfo("../../escapado2.txt"); i.size = 3; z.addfile(i, io.BytesIO(b"mal"))
crear("Comprimidos/malo.tar", b.getvalue())
for lado in ("Uno", "Dos"): crear(f"Comparar/{lado}/igual.txt", "lo mismo"); crear(f"Comparar/{lado}/sub/tambien.txt", "igual")
crear("Comparar/Uno/viaje/dia 1.txt", "falta en dos"); crear("Comparar/Dos/suelto.txt", "falta en uno")
crear("Comparar/Uno/cambia.txt", "abc"); crear("Comparar/Dos/cambia.txt", "abX")

# Recién arrancado, Android deja crear carpetas en la memoria pero todavía no archivos: se repite hasta que están.
def papelera_vieja():
    print("   papelera antigua:", sh(f"mkdir -p {SD}/.KtoolsPapelera/1-vieja/datos; echo hola > {SD}/.KtoolsPapelera/1-vieja/datos/vieja.txt; printf 'ruta=Documents/vieja.txt\\nfecha=4000000000000\\n' > {SD}/.KtoolsPapelera/1-vieja/info") or "creada", flush=True)
    return hay(".KtoolsPapelera/1-vieja/info") and hay(".KtoolsPapelera/1-vieja/datos/vieja.txt")
esperar(papelera_vieja, 90)
sh("settings put global window_animation_scale 0; settings put global transition_animation_scale 0; settings put global animator_duration_scale 1; settings put global hide_error_dialogs 1")
sh("svc power stayon true; input keyevent 82")
for d in os.listdir(t): adb("push", f"{t}/{d}", f"{SD}/")
sh(f"mkdir -p {SD}/Documents/Vacia")
anotar("instalar la versión final", "Success" in adb("install", "-r", os.environ["APK"]))
en_espanol(APP)
sh("cmd uimode night yes"); adb("logcat", "-c")

sh(f"am start -W -n {PANTALLA}"); foto("01-permiso", 3)
if buscar(".*isn.t responding|.*no responde", 1): tocar("Wait|Esperar")  # el escritorio del emulador, no la app
anotar("explica el permiso antes de pedirlo", bool(buscar("Permitir acceso", 15)))
dar_permiso()
if API >= 33: sh(f"pm grant {APP} android.permission.POST_NOTIFICATIONS")
sh(f"am force-stop {APP}; am start -W -n {PANTALLA}")
anotar("inicio con recientes", bool(buscar("Recientes", 30))); foto("02-inicio", 2)

anotar("abrir imágenes", tocar("Imágenes") and bool(buscar("foto 1.jpg"))); foto("03-imagenes", 3); atras()
anotar("abrir carpetas", ir(["Documents"]))
r = [n.get("text") for n in nodos() if n.get("text") in ("Destino", "Trabajo", "Vacia", "notas.txt")]
anotar("carpetas primero y en orden", r == ["Destino", "Trabajo", "Vacia", "notas.txt"], str(r)); foto("04-carpeta")

anotar("crear carpeta", tocar("Crear") and tocar("Nueva carpeta")); escribir("Nueva_1"); foto("05-crear")
tocar("Crear", -1); anotar("la carpeta existe", esperar(lambda: hay("Documents/Nueva_1")))

mantener("notas.txt"); foto("06-seleccion")
anotar("copiar con conflicto", tocar("Copiar") and tocar("Destino") and tocar("Copiar aquí") and bool(buscar("Ya existe 1 con el mismo nombre"))); foto("07-conflicto")
tocar("Conservar los dos")
anotar("conserva los dos", esperar(lambda: hay("Documents/Destino/notas (2).txt")) and leer("Documents/Destino/notas.txt") == "la que ya estaba" and "pan" in leer("Documents/Destino/notas (2).txt")); foto("08-copiado", .3)

ir(["Documents"]); mantener("notas.txt"); tocar("Copiar"); tocar("Destino"); tocar("Copiar aquí"); tocar("Reemplazar")
anotar("reemplazar manda lo viejo a la papelera", esperar(lambda: "pan" in leer("Documents/Destino/notas.txt")) and "la que ya estaba" in sh(f"cat {SD}/.AlkobaPapelera/*/datos/notas.txt"))

ir(["Documents"]); mantener("Trabajo"); tocar("Mover"); tocar("Destino"); tocar("Mover aquí")
anotar("mover carpeta", esperar(lambda: hay("Documents/Destino/Trabajo/informe 10.txt")) and not hay("Documents/Trabajo"))

ir(["Documents"]); mantener("notas.txt"); tocar("Renombrar"); escribir("Compra"); tocar("Renombrar", -1)
anotar("renombrar", esperar(lambda: hay("Documents/Compra.txt")) and not hay("Documents/notas.txt"))
mantener(r"Compra\.txt"); tocar("Renombrar"); escribir("COMPRA"); tocar("Renombrar", -1)
anotar("cambiar solo mayúsculas no pierde el archivo", esperar(lambda: "COMPRA.txt" in sh(f"ls {SD}/Documents")) and "pan" in leer("Documents/COMPRA.txt"))

mantener(r"COMPRA\.txt"); tocar("Mover a la papelera")
anotar("a la papelera", esperar(lambda: not hay("Documents/COMPRA.txt"))); foto("09-deshacer", .2)
anotar("deshacer", tocar("Deshacer", espera=4) and esperar(lambda: hay("Documents/COMPRA.txt")))
mantener(r"COMPRA\.txt"); tocar("Mover a la papelera"); esperar(lambda: not hay("Documents/COMPRA.txt"))
tocar("Papelera", -1); anotar("se ve en la papelera", bool(buscar(r"COMPRA\.txt"))); anotar("hereda la papelera de Ktools", bool(buscar(r"vieja\.txt")), sh(f"find {SD}/.KtoolsPapelera {SD}/.AlkobaPapelera | tr '\\n' ' '")); foto("10-papelera")
tocar(r"COMPRA\.txt"); tocar("Restaurar"); anotar("restaurar", esperar(lambda: hay("Documents/COMPRA.txt")))

ir(["Documents"]); tocar(r"COMPRA\.txt"); time.sleep(1); foto("11-editor")
campo = [n for n in nodos() if n.get("class") == "android.widget.EditText"]
if campo: x, y = centro(campo[0]); sh(f"input tap {x} {y}"); time.sleep(1); sh("input keyevent 123; input text XYZ"); time.sleep(1)
tocar("Guardar"); anotar("editar texto", esperar(lambda: "XYZ" in leer("Documents/COMPRA.txt")) and "café" in leer("Documents/COMPRA.txt")); sh(f"am force-stop {APP}")

ir(["Pictures"]); mantener("Viaje"); tocar("Comprimir"); tocar("Comprimir", -1)
anotar("comprimir", esperar(lambda: hay("Pictures/Viaje.zip")))
z = adb("exec-out", "cat", f"{SD}/Pictures/Viaje.zip", binario=True)
try: anotar("el ZIP es correcto", len(zipfile.ZipFile(io.BytesIO(z)).namelist()) == 7 and zipfile.ZipFile(io.BytesIO(z)).testzip() is None)
except Exception as e: anotar("el ZIP es correcto", False, str(e))
ir(["Download"]); foto("12-descargas"); tocar(r"apuntes\.zip"); anotar("mirar dentro del ZIP", bool(buscar(r"leeme\.txt"))); foto("13-zip")
tocar("Extraer todo"); anotar("extraer", esperar(lambda: leer("Download/apuntes/Apuntes/tema 2.txt") == "dos"))
ir(["Download"]); tocar(r"malicioso\.zip"); tocar("Extraer todo"); time.sleep(3)
anotar("ZIP malicioso rechazado", not hay("escapado.txt") and not hay("Download/malicioso")); foto("14-malicioso", 0)


import sys
def ventana():
    t=sh("dumpsys window windows"); b=re.split(r"\n(?=  Window #)", t)
    for x in b:
        if "app.alkoba" in x or "bolkan009" in x or "InputMethod" in x[:80]:
            print("      "+" / ".join(l.strip() for l in x.splitlines() if re.search(r"Window #|softInput|sim=|fitTypes|mFrame|Frames|frame=|isVisible|pfl", l))[:900])
    print("      ", [l.strip()[:200] for l in sh("dumpsys window | grep -E 'imeInputTarget|imeControlTarget|imeLayeringTarget|mCurrentFocus'").splitlines()], flush=True)
for vuelta in range(4):
    for abrir in ("cifrar", "carpeta"):
        ir(["Download"] if abrir == "cifrar" else ["Documents"])
        if abrir == "cifrar": mantener(r"Contrato\.docx"); tocar("Más opciones"); tocar("Cifrar")
        else: tocar("Crear"); tocar("Nueva carpeta cifrada")
        rellenar(0 if abrir == "cifrar" else 1, "clave1234"); foto(f"{vuelta}-{abrir}-a")
        rellenar(1 if abrir == "cifrar" else 2, "clave1234"); foto(f"{vuelta}-{abrir}-b")
        b = buscar("Cifrar" if abrir == "cifrar" else "Crear", 2); y = centro(b[-1])[1] if b else -1
        print(f"RESULTADO {os.environ['APK']} {abrir} {vuelta} boton_y={y} {'TAPADO' if y > 1500 or y < 0 else 'bien'}", flush=True)
        ventana()
        sh("input keyevent 4"); time.sleep(1); sh("input keyevent 4"); time.sleep(1); sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(2)
sys.exit(0)
