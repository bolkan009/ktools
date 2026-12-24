"""Prepara los modelos que leen texto (PaddleOCR v6 diminuto, Apache 2.0) para la app.
Al que reconoce letras le quita los caracteres chinos y japoneses: pesa la mitad y no los inventa al leer mal.
Uso: preparar_texto.py zonas.onnx letras.onnx carpeta_de_salida"""
import hashlib, os, shutil, sys, unicodedata
import numpy as np, onnx
from onnx import numpy_helper

HUELLAS = ("f42c0fbd294d95eac1a550e131b277dac97462c8025fa4b6c3cec1b7894bd3d5", "e16e242de5937ad92609223f19bc2aff3727ee40b095f996907c24749bad251b")
zonas, letras, salida = sys.argv[1:]
for ruta, huella in zip((zonas, letras), HUELLAS): assert hashlib.sha256(open(ruta, "rb").read()).hexdigest() == huella, ruta
os.makedirs(salida, exist_ok=True); shutil.copy(zonas, f"{salida}/zonas.onnx")

m = onnx.load(letras)
caracteres = m.metadata_props[0].value.split("\n")
SIGNOS = "–—‘’“”†•…‰€₡₲₱™←↑→↓−≈≠≤≥✓"
sirve = [i for i, c in enumerate(caracteres) if len(c) == 1 and (ord(c) < 0x250 or c in SIGNOS or 0x370 <= ord(c) < 0x3FF)]
pesos = {i.name: i for i in m.graph.initializer}
clases = pesos["linear_1.b_0"].dims[0]
assert clases == len(caracteres) + 2  # la primera es "nada" y la última, el espacio
columnas = [0] + [i + 1 for i in sirve] + [clases - 1]
for nombre in ("linear_1.w_0", "linear_1.b_0"):
    pesos[nombre].CopyFrom(numpy_helper.from_array(np.take(numpy_helper.to_array(pesos[nombre]), columnas, axis=-1), nombre))
del m.metadata_props[:]; del m.graph.value_info[:]
m.graph.output[0].type.tensor_type.shape.dim[2].dim_value = len(columnas)
onnx.checker.check_model(m); onnx.save(m, f"{salida}/letras.onnx")
open(f"{salida}/letras.txt", "w", encoding="utf-8").write("".join(caracteres[i] for i in sirve) + " ")
print(len(columnas), "clases", {f: os.path.getsize(f"{salida}/{f}") for f in os.listdir(salida)})
