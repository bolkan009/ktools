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
sh("svc power stayon true; settings put secure show_ime_with_hard_keyboard 1; input keyevent 82")
for d in os.listdir(t): adb("push", f"{t}/{d}", f"{SD}/")
sh(f"mkdir -p {SD}/Documents/Vacia")
anotar("instalar la versión final", "Success" in adb("install", "-r", os.environ["APK"]))
en_espanol(APP)
sh("cmd uimode night yes"); adb("logcat", "-c")

sh(f"am start -W -n {PANTALLA}"); foto("01-permiso", 3)
if buscar(".*isn.t responding|.*no responde", 1): tocar("Wait|Esperar")  # el escritorio del emulador, no la app
anotar("pregunta cómo explorar", bool(buscar("Mixta", 15)) and bool(buscar("Solo puntos", 1)) and bool(buscar("Solo clásica", 1)))
tocar("Solo clásica"); tocar("Siguiente"); foto("01-estilo"); anotar("pregunta el estilo", bool(buscar("Original", 2)))
tocar("Siguiente"); foto("01-complementos"); anotar("ofrece los complementos", bool(buscar("Alkoba Red", 2)) and bool(buscar("Bloquear la app", 1)))
tocar("Siguiente"); foto("01-acceso"); anotar("explica el permiso antes de pedirlo", bool(buscar("Permitir acceso", 5)))
dar_permiso()
if API >= 33: sh(f"pm grant {APP} android.permission.POST_NOTIFICATIONS")
sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); anotar("configuración inicial", bienvenida())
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

ir(["Download"]); mantener(r"Contrato\.docx"); tocar("Más opciones"); tocar("Cifrar")
rellenar(0, "clave1234"); rellenar(1, "clave1234")
foto("15-cifrar"); tocar("Cifrar", -1)
if not esperar(lambda: hay("Download/Contrato.docx.ktc"), 25): atras(); tocar("Cifrar", -1, 3)
anotar("cifrar conserva el original", esperar(lambda: hay("Download/Contrato.docx.ktc")) and hay("Download/Contrato.docx"))
original = sh(f"sha256sum {SD}/Download/Contrato.docx").split()[0]
ir(["Download"]); tocar(r"Contrato\.docx\.ktc")
rellenar(0, "clave1234")
tocar("Descifrar", -1)
anotar("descifrar devuelve lo mismo", esperar(lambda: hay("Download/Contrato (2).docx"), 25) and sh(f"sha256sum '{SD}/Download/Contrato (2).docx'").split()[0] == original)

ir([]); atras(); tocar("Buscar"); sh("input text tema"); time.sleep(3)
salio = teclado(); atras(); anotar("atrás baja el teclado al buscar", salio and not teclado(), f"salió: {salio}, sigue: {teclado()}"); foto("16-busqueda")
anotar("buscar", len(buscar(r"tema \d\.txt")) == 2)

sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(2); tocar("Espacio", -1)
anotar("espacio por tipo", bool(buscar("Liberar espacio", 30))); foto("17-espacio", 2)
anotar("duplicados", tocar("Duplicados") and bool(buscar("copia de foto.jpg", 20))); foto("18-duplicados", 2)
tocar("Elegir copias.*"); tocar("Mover a la papelera")
time.sleep(4); quedan = [hay("Download/copia de foto.jpg"), hay("Pictures/Viaje/foto 1.jpg")]
anotar("de cada duplicado queda uno", sum(quedan) == 1, str(quedan))

ir(["Pictures", "Viaje"]); tocar("Más opciones"); tocar("Cuadrícula"); foto("19-cuadricula", 3)
tocar("Crear"); tocar("Nueva pestaña"); foto("20-pestanas"); anotar("pestañas", len(buscar("Cerrar pestaña")) == 2)
sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); foto("21-dos-paneles", 2)
anotar("dos paneles en horizontal", len(buscar("Memoria interna")) >= 1)
sh("settings put system user_rotation 0"); time.sleep(2)
tocar("Más opciones"); tocar("Lista", -1)

# Compartir desde otra app. El archivo está en MediaStore, así que llega como content://
sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file://{SD}/Music/Ensayo.flac"); time.sleep(3)
fila = re.search(r"_id=(\d+)", sh("content query --uri content://media/external/audio/media --projection _id"))
if fila:
    sh(f"am start -a android.intent.action.SEND -t audio/flac --eu android.intent.extra.STREAM content://media/external/audio/media/{fila[1]} --grant-read-uri-permission -n {PANTALLA}"); time.sleep(2)
    anotar("recibir de otra app", bool(buscar("Guardar aquí"))); foto("22-recibir"); tocar("Guardar aquí")
    anotar("se guardó", esperar(lambda: ".flac" in sh(f"ls {SD}/*.flac {SD}/Pictures/Viaje/*.flac") or ".mp3" in sh(f"ls {SD}/*.mp3 {SD}/Pictures/Viaje/*.mp3")))

# Otra app no puede hacer que esta copie lo que solo ella puede leer, ni con el truco de poner delante el número de usuario.
sh(f"echo mio > {SD}/Download/propio.txt")
for i, autoridad in enumerate((f"{APP}.compartir", f"0@{APP}.compartir")):
    sh(f"am start -a android.intent.action.SEND -t text/plain --eu android.intent.extra.STREAM content://{autoridad}/almacenamiento/emulated/0/Download/propio.txt -n {PANTALLA}"); time.sleep(2)
    llega = bool(buscar("Guardar aquí")); tocar("Guardar aquí"); time.sleep(3)
    anotar(f"no copia lo propio a petición de otra app ({i + 1})", llega and len(sh(f"find {SD}/ -name 'propio*'").split()) == 1)
sh(f"rm {SD}/Download/propio.txt")

# --- 0.2: datos ocultos y compartir sin ubicación ---
ir(["DCIM"]); mantener(r"con gps\.jpg"); tocar("Más opciones"); tocar("Detalles")
anotar("los detalles dicen dónde se tomó", bool(buscar(r"19\.43333, -99\.13333"))); foto("27-datos-ocultos"); tocar("Cerrar", -1)
mantener(r"con gps\.jpg") if not buscar("Compartir", 2) else None
tocar("Compartir"); time.sleep(3); foto("28-compartir")
adb("root"); time.sleep(3); adb("wait-for-device")
copia = adb("exec-out", f"cat /data/data/{APP}/cache/compartir/*/0/*.jpg", binario=True)
try:
    c, o = Image.open(io.BytesIO(copia)), Image.open(io.BytesIO(CON_GPS))
    anotar("lo compartido no dice dónde", not {k for k in c.getexif().get_ifd(0x8825) if k} and c.getexif().get(0x010F) == "Alkoba" and c.tobytes() == o.tobytes())
except Exception as e: anotar("lo compartido no dice dónde", False, str(e))
anotar("el original no cambia", huella("DCIM/con gps.jpg") == hashlib.sha256(CON_GPS).hexdigest()); atras()

# --- 0.2: carpeta cifrada. Android no deja capturarla por dentro: esas fotos salen negras a propósito. ---
def abrir_privado(clave="clave1234"):
    tocar("Memoria interna"); tocar("Documents"); tocar("Privado"); rellenar(0, clave); sh("input keyevent 66"); time.sleep(3)


ir(["Documents"]); tocar("Crear"); tocar("Nueva carpeta cifrada"); rellenar(1, "clave1234"); rellenar(2, "clave1234"); foto("29-nueva-cifrada")
tocar("Crear", -1)
anotar("crear carpeta cifrada", bool(buscar("Aún no hay nada.*", 25)) and hay("Documents/Privado/boveda.ktools"))
antes = huella("DCIM/con gps.jpg")
ir(["DCIM"]); mantener(r"con gps\.jpg"); tocar("Mover"); abrir_privado("incorrecta")
anotar("otra contraseña no abre", bool(buscar("Contraseña incorrecta.*")))
sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); ir(["DCIM"]); mantener(r"con gps\.jpg"); tocar("Mover"); abrir_privado(); tocar("Mover aquí", espera=25)
anotar("mover cifra y quita el original", esperar(lambda: not hay("DCIM/con gps.jpg"), 25) and ".kta" in sh(f"ls {SD}/Documents/Privado"))
anotar("dentro se ve su nombre", bool(buscar(r"con gps\.jpg")))
anotar("fuera no se ve", "con gps" not in sh(f"grep -rl 'con gps' {SD}/Documents/Privado; ls {SD}/Documents/Privado"))
tocar(r"con gps\.jpg"); time.sleep(4); foto("30-ver-cifrado"); encima = sh("dumpsys window | grep mCurrentFocus"); print("   se abrió en:", encima.strip(), flush=True)
if APP not in encima: atras()
sh("input keyevent 3"); time.sleep(66); sh(f"am start -W -n {PANTALLA}"); time.sleep(2)
anotar("se cierra sola al minuto", bool(buscar("Escribe la contraseña de esta carpeta")))
rellenar(0, "clave1234"); sh("input keyevent 66"); time.sleep(3); mantener(r"con gps\.jpg"); tocar("Sacar"); tocar("Sacar", -1)
anotar("sacar devuelve lo mismo", esperar(lambda: hay("Documents/con gps.jpg"), 25) and huella("Documents/con gps.jpg") == antes and ".kta" not in sh(f"ls {SD}/Documents/Privado"))

# --- 0.2: ubicaciones de otras apps, con la que Android trae de fábrica ---
sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(3)
hasta("Agregar ubicación"); time.sleep(3); foto("31-selector")
if not buscar("Documents", 2):  # Android 10 empieza en Descargas
    tocar("Mostrar raíces|Show roots"); foto("31-selector-raices")
    if not buscar(r"Android SDK.*|AOSP.*|sdk_.*", 2): atras(); tocar("Más opciones"); tocar("(?i)mostrar.*interno.*|show internal.*"); tocar("Mostrar raíces|Show roots")
    tocar(r"Android SDK.*|AOSP.*|sdk_.*|Memoria interna|Almacenamiento interno")
tocar("Documents"); tocar("Destino"); tocar("(?i)(usar esta carpeta|use this folder|permitir acceso a.*|allow access to.*)"); tocar("(?i)(permitir|allow)")
sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(3)
anotar("la ubicación se queda en Inicio", hasta("Destino")); foto("33-ubicacion")
anotar("ver dentro de la ubicación", bool(buscar(r"notas\.txt")))
ir(["Download"]); mantener(r"Factura luz\.pdf"); tocar("Copiar"); tocar("Inicio"); foto("32-inicio-abajo", 0); hasta("Destino"); tocar("Copiar aquí")
anotar("copiar a otra app", esperar(lambda: hay("Documents/Destino/Factura luz.pdf")) and huella("Documents/Destino/Factura luz.pdf") == huella("Download/Factura luz.pdf"))
buscar(r"Factura luz\.pdf"); mantener("Trabajo"); tocar("Copiar"); tocar("Copiar aquí")
anotar("traer una carpeta de otra app", esperar(lambda: leer("Download/Trabajo/informe 10.txt") == "diez"))

# --- 0.3: mapa del espacio ---
sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(2); tocar("Espacio", -1); buscar("Liberar espacio", 30)
anotar("mapa del espacio", hasta("Mapa del espacio") and bool(buscar("Download, .*", 20))); foto("34-mapa")
anotar("entrar en una carpeta del mapa", tocar("Download, .*") and bool(buscar(r"Curso completo\.mp4, .*"))); foto("35-mapa-carpeta")
tocar(r"Curso completo\.mp4, .*"); anotar("un archivo del mapa sale elegido en su carpeta", bool(buscar("1")) and bool(buscar("Mover a la papelera"))); foto("36-mapa-elegido", .5)

# --- 0.3: comparar carpetas ---
ir(["Comparar"]); mantener("Uno"); tocar("Dos"); tocar("Más opciones"); tocar("Comparar")
anotar("comparar", bool(buscar("Solo en A · 1", 20)) and bool(buscar("Distintos · 1")) and bool(buscar("Solo en B · 1"))); foto("37-comparar")
tocar("Copiar a B lo que le falta")
anotar("copiar lo que falta", esperar(lambda: hay("Comparar/Uno/suelto.txt") or hay("Comparar/Dos/viaje/dia 1.txt")) and bool(buscar("Solo en A · 0")))
tocar("Solo en B · 1"); tocar("Copiar a A lo que le falta")
anotar("y al otro lado", esperar(lambda: hay("Comparar/Uno/suelto.txt") and hay("Comparar/Dos/viaje/dia 1.txt")))
anotar("lo distinto no se toca", leer("Comparar/Uno/cambia.txt") == "abc" and leer("Comparar/Dos/cambia.txt") == "abX")
tocar("Distintos · 1"); foto("38-distintos")
sh(f"rm {SD}/Comparar/*/cambia.txt"); ir(["Comparar"]); mantener("Uno"); tocar("Más opciones"); tocar("Comparar con…"); tocar("Dos"); foto("39-comparar-con")
tocar("Con esta carpeta"); anotar("dice que son iguales", bool(buscar("Son iguales.*Archivos: 4", 6)))

# --- 0.3: ZIP con contraseña ---
ir(["Pictures"]); mantener("Viaje"); tocar("Comprimir"); sh("input text ConClave"); time.sleep(.8); rellenar(1, "clave123"); rellenar(2, "clave123"); foto("40-zip-clave"); tocar("Comprimir", -1)
if not esperar(lambda: hay("Pictures/ConClave.zip"), 15): atras(); tocar("Comprimir", -1, 3)
anotar("crear ZIP con contraseña", esperar(lambda: hay("Pictures/ConClave.zip")))
open(f"{p7}/c.zip", "wb").write(adb("exec-out", "cat", f"{SD}/Pictures/ConClave.zip", binario=True))
if shutil.which("7z"):
    prueba = lambda clave: subprocess.run(["7z", "t", f"-p{clave}", f"{p7}/c.zip"], capture_output=True).returncode == 0
    anotar("7-Zip lo abre solo con la contraseña", prueba("clave123") and not prueba("otra"))
ir(["Pictures"]); tocar(r"ConClave\.zip"); tocar("Extraer todo"); rellenar(0, "mala"); tocar("Abrir", -1)
anotar("otra contraseña no abre el ZIP", bool(buscar("Contraseña incorrecta.*"))); foto("41-zip-pide")
ir(["Pictures"]); tocar(r"ConClave\.zip"); tocar("Extraer todo"); rellenar(0, "clave123"); tocar("Abrir", -1)
anotar("extraer ZIP con contraseña", esperar(lambda: hay("Pictures/ConClave/Viaje/foto 6.jpg"), 25) and huella("Pictures/ConClave/Viaje/foto 6.jpg") == huella("Pictures/Viaje/foto 6.jpg"))

# --- 0.3: RAR, 7z y TAR ---
def extraer(nombre): ir(["Comprimidos"]); return hasta(re.escape(nombre)) and tocar("Extraer todo")
ir(["Comprimidos"]); tocar(r"nuevo\.rar"); anotar("mirar dentro de un RAR", bool(buscar(r"test3\.bin"))); foto("42-rar")
tocar("Extraer todo"); anotar("extraer RAR 5", esperar(lambda: hay("Comprimidos/nuevo/test4.bin")))
extraer("antiguo.rar"); anotar("extraer RAR 4", esperar(lambda: leer("Comprimidos/antiguo/testdir/test.txt") == "test text document"))
anotar("los enlaces no se extraen", not hay("Comprimidos/antiguo/testlink"))
extraer("partido.part3.rar"); anotar("RAR en partes", esperar(lambda: hay("Comprimidos/partido/ppmd_lzss_conversion_test.txt")), sh(f"ls -l {SD}/Comprimidos/partido"))
# RAR y 7z con contraseña: con los nombres también ocultos, la pide nada más entrar.
AÑO = "bf1017865600463a25b65a2b012fb79c1da89c12e8834cd4f4f430e0ae45cb62"
ir(["Comprimidos"]); hasta(r"clave-partes\.part2\.rar"); rellenar(0, "mala"); tocar("Abrir", -1)
anotar("otra contraseña no abre el RAR", bool(buscar("Contraseña incorrecta.*"))); foto("43-rar-clave", 0)
ir(["Comprimidos"]); hasta(r"clave-partes\.part2\.rar"); rellenar(0, "clave123"); tocar("Abrir", -1); anotar("ver los nombres ocultos de un RAR", bool(buscar(r"año\.txt"))); foto("43-rar-abierto", 0)
tocar("Extraer todo"); anotar("extraer RAR 5 en partes con contraseña", esperar(lambda: hay("Comprimidos/clave-partes/año.txt")) and huella("Comprimidos/clave-partes/año.txt") == AÑO)
for nombre, que in (("clave-guardado.rar", "RAR 5 sin comprimir"), ("clave-antiguo.rar", "RAR 4"), ("clave-nombres.7z", "7z con los nombres ocultos")):
    ir(["Comprimidos"]); hasta(re.escape(nombre))
    if nombre == "clave-guardado.rar": tocar("Extraer todo")
    rellenar(0, "clave123"); tocar("Abrir", -1)
    if nombre != "clave-guardado.rar": buscar(r"año\.txt"); tocar("Extraer todo")
    ruta = f"Comprimidos/{nombre.rsplit('.', 1)[0]}/año.txt"
    anotar(f"extraer {que} con contraseña", esperar(lambda: hay(ruta)) and huella(ruta) == AÑO)
bien = hashlib.sha256(GRANDE).hexdigest()
if shutil.which("7z"):
    extraer("siete.7z"); anotar("extraer 7z", esperar(lambda: hay("Comprimidos/siete/datos.bin")) and huella("Comprimidos/siete/datos.bin") == bien and leer("Comprimidos/siete/Año nuevo/ñandú.txt") == "hola 7z")
    extraer("siete-clave.7z"); rellenar(0, "clave123"); tocar("Abrir", -1); anotar("extraer 7z con contraseña", esperar(lambda: hay("Comprimidos/siete-clave/datos.bin")) and huella("Comprimidos/siete-clave/datos.bin") == bien)
else: anotar("hay 7z para hacer las pruebas", False)
extraer("cinta.tar.gz"); anotar("extraer TAR", esperar(lambda: hay("Comprimidos/cinta/datos.bin")) and huella("Comprimidos/cinta/datos.bin") == bien and leer("Comprimidos/cinta/Año nuevo/ñandú.txt") == "hola 7z")
extraer("malo.tar"); time.sleep(2); anotar("TAR malicioso rechazado", not hay("escapado2.txt") and not hay("Comprimidos/malo"))

# --- 0.4: Android/data con Shizuku, que se arranca como lo haría un ordenador por USB ---
if API >= 30:
    ir(["Android", "data"]); anotar("sin Shizuku, Android/data sigue cerrada", bool(buscar("Android no deja abrir esta carpeta.*"))); foto("44-cerrada", 0)
    if os.path.exists("apk/shizuku.apk"):
        AJENA = "Android/data/com.ejemplo.juego/files"
        sh(f"mkdir -p {SD}/{AJENA}; echo partida > {SD}/{AJENA}/partida.txt; i=0; while [ $i -lt 620 ]; do echo $i > {SD}/{AJENA}/n$i.dat; i=$((i+1)); done")
        print(adb("install", "-r", "-g", "apk/shizuku.apk"))
        sh("am start -W -n moe.shizuku.privileged.api/moe.shizuku.manager.MainActivity"); time.sleep(4)
        base = sh("pm path moe.shizuku.privileged.api").split("package:")[1].split()[0]
        for orden in (f"{os.path.dirname(base)}/lib/x86_64/libshizuku.so", f"{os.path.dirname(base)}/lib/x86_64/libshizuku.so --apk={base}", "sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh"):
            print(sh(orden)[-800:]); time.sleep(3)
            if "shizuku_server" in sh("ps -A"): break
        anotar("Shizuku en marcha", "shizuku_server" in sh("ps -A"))
        ir(["Android", "data"]); tocar("Entrar con Shizuku"); time.sleep(2); foto("45-shizuku-permiso", 0)
        tocar("Allow all the time|Permitir siempre|Permitir todo el tiempo"); time.sleep(1); tocar("Entrar con Shizuku", espera=4)
        anotar("ver Android/data con Shizuku", bool(buscar(r"com\.ejemplo\.juego", 20))); foto("46-android-data", 0)
        hasta(r"com\.ejemplo\.juego"); tocar("files"); anotar("ver los archivos de otra app", bool(buscar(r"n0\.dat"))); foto("47-dentro", 0)
        tocar("Nueva carpeta"); escribir("copia"); tocar("Crear", -1); anotar("crear carpeta en Android/data", esperar(lambda: hay(f"{AJENA}/copia")))
        ir(["Download"]); mantener(r"Factura luz\.pdf"); tocar("Copiar"); tocar("Inicio"); hasta("Android/data"); hasta(r"com\.ejemplo\.juego"); tocar("files"); tocar("copia"); tocar("Copiar aquí")
        anotar("copiar a Android/data", esperar(lambda: hay(f"{AJENA}/copia/Factura luz.pdf")) and huella(f"{AJENA}/copia/Factura luz.pdf") == huella("Download/Factura luz.pdf"))
        time.sleep(1); atras(); time.sleep(1); mantener("copia"); tocar("Renombrar"); escribir("guardada"); tocar("Renombrar", -1); anotar("renombrar en Android/data", esperar(lambda: hay(f"{AJENA}/guardada/Factura luz.pdf")))
        mantener("guardada"); tocar("Copiar"); tocar("Memoria interna", espera=3); hasta("Documents"); tocar("Copiar aquí")
        anotar("copiar desde Android/data", esperar(lambda: hay("Documents/guardada/Factura luz.pdf")) and huella("Documents/guardada/Factura luz.pdf") == huella("Download/Factura luz.pdf"))
        sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(2); hasta("Android/data"); hasta(r"com\.ejemplo\.juego"); tocar("files"); mantener("guardada"); tocar("Borrar"); tocar("Borrar", -1)
        anotar("borrar en Android/data", esperar(lambda: not hay(f"{AJENA}/guardada")) and hay(f"{AJENA}/partida.txt"))
    else: anotar("hay Shizuku para hacer las pruebas", False)

# --- 1.0: carpeta muy grande, asa para recorrerla y tirar para actualizar ---
sh(f"mkdir -p {SD}/Muchos; i=1000; while [ $i -lt 2500 ]; do echo $i > {SD}/Muchos/n$i.txt; i=$((i+1)); done")
ir(["Muchos"]); primera = buscar(r"n1000\.txt"); ancho, alto = map(int, re.findall(r"\d+", sh("wm size"))[-2:])
if primera:
    x, y = ancho - 24, centro(primera[0])[1]
    # Un desplazamiento corto enseña el asa, y se arrastra antes de que se esconda.
    sh(f"input swipe {ancho // 2} {alto * 2 // 3} {ancho // 2} {alto // 2} 200; input swipe {x} {y} {x} {alto - 60} 1800")
    anotar("el asa lleva al final de una lista larga", bool(buscar(r"n2499\.txt"))); foto("48-asa", 0)
    ir(["Muchos"]); time.sleep(1); sh(f"dumpsys gfxinfo {APP} reset > /dev/null")
    for _ in range(6): sh(f"input swipe {ancho // 2} {alto * 3 // 4} {ancho // 2} {alto // 4} 120"); time.sleep(.5)
    print("   fluidez:", " | ".join(l.strip() for l in sh(f"dumpsys gfxinfo {APP}").splitlines() if re.search(r"Total frames|Janky frames:|^ *(50|90|95|99)th percentile", l)), flush=True)
    ir(["Muchos"]); sh(f"echo x > {SD}/Muchos/a-nuevo.txt; input swipe {ancho // 2} {y} {ancho // 2} {alto * 3 // 4} 500")
    anotar("tirar hacia abajo actualiza", bool(buscar(r"a-nuevo\.txt")))
else: anotar("abrir una carpeta con 1500 archivos", False)
def arranque():
    sh(f"am force-stop {APP}"); time.sleep(1.5)
    m = re.search(r"TotalTime: (\d+)", sh(f"am start -W -n {PANTALLA}")); time.sleep(1.5)
    return int(m[1]) if m else -1
print("   arranque en frío (ms):", sorted(arranque() for _ in range(5)), flush=True)

# --- Apariencia ---
def guardado(que): return que in sh(f"cat /data/data/{APP}/shared_prefs/apariencia.xml")
sh(f"am force-stop {APP}; am start -W -n {PANTALLA}"); time.sleep(2); tocar("Ajustes"); foto("23-ajustes")
for nombre in ("Medianoche", "Océano", "Alto contraste"):
    for _ in range(10):
        if buscar(nombre, 1): break
        if not buscar("Medianoche|Bosque|Arena|Lila|Cerezo|Grafito", 1): poco(); continue
        fila = buscar("Medianoche|Bosque|Arena|Lila|Cerezo|Grafito", 2)
        if fila: y = centro(fila[-1])[1] - 80; sh(f"input swipe {ancho * 3 // 4} {y} {ancho // 3} {y} 400"); time.sleep(.6)
    tocar(nombre); atras(); foto(f"24-inicio-{nombre.lower().replace(" ", "-").replace("é", "e")}", 1); tocar("Ajustes")
hasta("Original")
for _ in range(5):  # «Puntos» es un tema y también una letra: el tema es el de la fila de «Medianoche»
    if buscar("Medianoche", 1): break
    poco()
tocar("Puntos")
for _ in range(5):
    if buscar("Claro", 1): break
    poco()
tocar("Claro"); atras(); foto("25-inicio-claro"); ir(["Download"]); foto("26-descargas-claro")
tocar("Inicio"); tocar("Ajustes"); hasta("Clásico"); foto("50-ajustes-clasico")
anotar("elegir el estilo Clásico", esperar(lambda: guardado("CLASICO") and guardado("ROBOTO")) and (API < 31 or guardado("TELEFONO")))
atras(); foto("51-inicio-clasico-claro"); ir(["Download"]); foto("52-lista-clasico-claro"); mantener(r"Factura luz\.pdf"); foto("53-seleccion-clasico", .8); atras()
tocar("Espacio", -1); buscar("Liberar espacio", 30); foto("54-espacio-clasico")
tocar("Inicio"); tocar("Ajustes"); hasta("Oscuro"); hasta("Del sistema"); anotar("elegir la letra del teléfono", esperar(lambda: guardado("SISTEMA")))
atras(); foto("55-inicio-clasico-oscuro"); ir(["Pictures", "Viaje"]); foto("56-carpeta-clasico-oscuro")
tocar("Inicio"); tocar("Ajustes"); hasta("Original"); anotar("volver al estilo Original respeta la letra elegida", esperar(lambda: guardado("ORIGINAL") and guardado("SISTEMA") and guardado(">PUNTOS<")))
atras(); foto("57-original-letra-sistema")

terminar()
