"""Compara modelos para leer texto en fotos. Mide lo que importa al buscar: cuántas palabras salen bien, sin mirar acentos."""
import glob, os, random, re, subprocess, time, unicodedata, urllib.request
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont
import yaml, rapidocr
from rapidocr import RapidOCR

random.seed(5); np.random.seed(5)
os.makedirs("onnx", exist_ok=True); os.makedirs("muestras", exist_ok=True)
LISTA = yaml.safe_load(open(os.path.join(os.path.dirname(rapidocr.__file__), "default_models.yaml")))["onnxruntime"]


def modelo(version, tipo, nombre):
    destino = f"onnx/{nombre}.onnx"
    if not os.path.exists(destino): urllib.request.urlretrieve(LISTA[version][tipo][nombre]["model_dir"], destino)
    return destino


TEXTOS = """Factura número 20481 Fecha de emisión 14 de marzo Total a pagar 1,250.50 pesos IVA incluido
Contraseña del wifi casa azul 7788 Pregunta al administrador
Reunión de padres de familia el jueves a las 18:30 en el salón de usos múltiples
Receta médica Paracetamol 500 mg tomar una tableta cada ocho horas durante cinco días
Mañana paso por ti temprano, no olvides llevar el pasaporte y los boletos del avión
Panadería La Esperanza conchas cuernos orejas pan dulce recién horneado
Se renta departamento dos recámaras cocina integral estacionamiento informes al teléfono
Constancia de situación fiscal Régimen simplificado de confianza Domicilio Guadalajara Jalisco
Tu pedido está en camino Número de guía 5589 Llegará el miércoles antes de las nueve
Prohibido estacionarse se usará grúa las veinticuatro horas gracias por su comprensión
Lista del súper jitomate cebolla aguacate tortillas leche huevo jabón detergente
Credencial para votar Nombre Domicilio Clave de elector Vigencia
Señalización de emergencia salida extintor punto de reunión mantenga la calma
Horario de atención lunes a viernes de nueve a dieciocho horas sábado cerrado""".split("\n")
FUENTES = [f for f in glob.glob("/usr/share/fonts/**/*.ttf", recursive=True) + glob.glob("/usr/share/fonts/**/*.otf", recursive=True)
           if re.search(r"(DejaVuSans|DejaVuSerif|DejaVuSansMono|LiberationSans-Regular|LiberationSerif-Regular|Lato-Regular|OpenSans-Regular|Roboto-Regular|Lobster|Comic|ComicNeue-Regular)\.(ttf|otf)$", f)]
print("fuentes", len(FUENTES))


def dibujar(texto, clase):
    ancho, alto = (1080, 1600) if clase != "cartel" else (1600, 1200)
    fondo = {"captura": (245, 246, 250), "recibo": (228, 222, 210), "cartel": (60, 110, 160)}[clase]
    im = Image.new("RGB", (ancho, alto), fondo); d = ImageDraw.Draw(im)
    if clase == "cartel":
        ruido = np.random.randint(0, 255, (12, 16, 3), np.uint8); im = Image.fromarray(ruido).resize((ancho, alto), Image.BICUBIC); d = ImageDraw.Draw(im)
    tam = {"captura": 40, "recibo": 30, "cartel": 84}[clase]; f = ImageFont.truetype(random.choice(FUENTES), tam)
    y, linea = 120, ""; lineas = []
    for p in texto.split():
        if d.textlength(linea + " " + p, font=f) > ancho * .8: lineas.append(linea); linea = p
        else: linea = (linea + " " + p).strip()
    lineas.append(linea)
    for l in lineas:
        d.text((ancho * .1, y), l, font=f, fill=(20, 20, 25) if clase != "cartel" else (255, 255, 255), stroke_width=3 if clase == "cartel" else 0, stroke_fill=(0, 0, 0)); y += int(tam * 1.5)
    if clase != "captura":
        im = im.rotate(random.uniform(-7, 7), resample=Image.BICUBIC, fillcolor=(90, 80, 70)).filter(ImageFilter.GaussianBlur(random.uniform(.4, 1.6)))
        a = np.asarray(im).astype(np.int16) + np.random.randint(-18, 18, (im.height, im.width, 1)); im = Image.fromarray(a.clip(0, 255).astype(np.uint8))
    return im


def plano(t): return re.findall(r"[a-z0-9]{3,}", unicodedata.normalize("NFD", t.lower()).encode("ascii", "ignore").decode())


casos = []
for n, t in enumerate(TEXTOS):
    for clase in ("captura", "recibo", "cartel"):
        ruta = f"muestras/{clase}-{n:02}.jpg"; dibujar(t, clase).save(ruta, quality=80); casos.append((clase, ruta, plano(t)))

PRUEBAS = {
    "v6 diminuto": ("PP-OCRv6", "multi_PP-OCRv6_det_tiny", "PP-OCRv6", "multi_PP-OCRv6_rec_tiny"),
    "v6 pequeño": ("PP-OCRv6", "multi_PP-OCRv6_det_small", "PP-OCRv6", "multi_PP-OCRv6_rec_small"),
    "v6 det diminuto + v6 rec pequeño": ("PP-OCRv6", "multi_PP-OCRv6_det_tiny", "PP-OCRv6", "multi_PP-OCRv6_rec_small"),
    "v6 det diminuto + v5 latino": ("PP-OCRv6", "multi_PP-OCRv6_det_tiny", "PP-OCRv5", "latin_PP-OCRv5_rec_mobile"),
    "v5 det + v5 latino": ("PP-OCRv5", "ch_PP-OCRv5_det_mobile", "PP-OCRv5", "latin_PP-OCRv5_rec_mobile"),
}


def resultado(nombre, leer, mb):
    bien, total, t0 = {}, {}, time.time()
    for clase, ruta, palabras in casos:
        leidas = set(plano(leer(ruta)))
        bien[clase] = bien.get(clase, 0) + sum(p in leidas for p in palabras); total[clase] = total.get(clase, 0) + len(palabras)
    print(f"TEXTO {nombre}: {mb:.1f} MB · " + " · ".join(f"{c} {100 * bien[c] / total[c]:.0f}%" for c in bien) + f" · {1000 * (time.time() - t0) / len(casos):.0f} ms por foto")


for nombre, (vd, det, vr, rec) in PRUEBAS.items():
    try:
        d, r = modelo(vd, "det", det), modelo(vr, "rec", rec)
        motor = RapidOCR(params={"Global.use_cls": False, "Global.log_level": "error", "Det.model_path": d, "Rec.model_path": r, "EngineConfig.onnxruntime.intra_op_num_threads": 4})
        def leer(ruta):
            s = motor(ruta); return " ".join(s.txts or [])
        resultado(nombre, leer, (os.path.getsize(d) + os.path.getsize(r)) / 1e6)
    except Exception as e: print("TEXTO", nombre, "error", repr(e)[:300])
resultado("tesseract spa", lambda ruta: subprocess.run(["tesseract", ruta, "-", "-l", "spa", "--psm", "11"], capture_output=True, text=True).stdout, 0)
