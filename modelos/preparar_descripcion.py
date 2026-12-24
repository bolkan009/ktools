"""Arma el paquete opcional para buscar fotos por descripción, a partir de SigLIP 2 (Google, Apache 2.0), y mide cuánto pierde.
Uso: preparar_descripcion.py carpeta_de_salida"""
import io, os, sys, time, unicodedata, urllib.request, zipfile
from concurrent.futures import ThreadPoolExecutor
import numpy as np, onnx, onnxruntime as ort, torch
from onnx import TensorProto, helper, numpy_helper
from onnxruntime.quantization import QuantType, quantize_dynamic
from onnxruntime.quantization.matmul_nbits_quantizer import MatMulNBitsQuantizer
from PIL import Image
from transformers import AutoModel, AutoTokenizer

MODELO, LARGO, LADO = "google/siglip2-base-patch32-256", 64, 256
salida = sys.argv[1]; os.makedirs(salida, exist_ok=True); torch.set_grad_enabled(False)
def web(u): return urllib.request.urlopen(u, timeout=60).read()
modelo = AutoModel.from_pretrained(MODELO, attn_implementation="eager").eval()
lector = AutoTokenizer.from_pretrained(MODELO)

# ---- Vocabulario: del original, de 256 000 piezas en todos los idiomas, solo quedan las que usan el español y el inglés.
piezas = {i: t for t, i in lector.get_vocab().items()}
orden = {t: i for i, t in piezas.items()}
def partir(texto, orden):
    """BPE: une una y otra vez la pareja vecina cuya unión aparece antes en el vocabulario."""
    p = []
    for c in texto.replace(" ", "▁"): p += [c] if c in orden else [f"<0x{b:02X}>" for b in c.encode()]
    usadas = set(p)
    while len(p) > 1:
        r, k = min((orden.get(p[i] + p[i + 1], 1 << 30), i) for i in range(len(p) - 1))
        if r == 1 << 30: break
        p[k:k + 2] = [p[k] + p[k + 1]]; usadas.add(p[k])
    return p, usadas
FRECUENTES = "https://raw.githubusercontent.com/hermitdave/FrequencyWords/master/content/2018/{0}/{0}_50k.txt"
quedan = {f"<0x{b:02X}>" for b in range(256)} | {t for t in orden if len(t) == 1 and (ord(t) < 0x250 or t in "▁–—‘’“”…€")}
for idioma in ("es", "en"):
    for linea in web(FRECUENTES.format(idioma)).decode().split("\n"):
        palabra = linea.split(" ")[0]
        if palabra:
            for forma in {palabra, "▁" + palabra, "▁" + "".join(c for c in unicodedata.normalize("NFD", palabra) if unicodedata.category(c) != "Mn")}: quedan |= partir(forma, orden)[1]
quedan -= {"\n", "\r"}
ids = [lector.pad_token_id, lector.eos_token_id] + sorted(orden[t] for t in quedan if t in orden)
nuevas = [piezas[i] for i in ids]; nuevo_orden = {t: i for i, t in enumerate(nuevas)}
def numeros(texto): return ([nuevo_orden[t] for t in partir(texto.lower(), nuevo_orden)[0]][:LARGO - 1] + [1] + [0] * LARGO)[:LARGO]
print("PAQUETE piezas", len(ids), flush=True)


# ---- Las dos mitades del modelo, con la salida ya normalizada
class Tabla(torch.nn.Module):
    def __init__(self, pesos):
        super().__init__(); escala = pesos.abs().amax(1, keepdim=True).clamp(min=1e-9) / 127
        self.register_buffer("tabla", (pesos / escala).round().to(torch.int8)); self.register_buffer("escala", escala)
    def forward(self, n): return self.tabla[n].float() * self.escala[n]
class Imagen(torch.nn.Module):
    def __init__(self): super().__init__(); self.m = modelo.vision_model
    def forward(self, x): return torch.nn.functional.normalize(self.m(pixel_values=x).pooler_output, dim=-1)
class Frase(torch.nn.Module):
    def __init__(self): super().__init__(); self.m = modelo.text_model
    def forward(self, n): return torch.nn.functional.normalize(self.m(input_ids=n).pooler_output, dim=-1)

BASE = "https://raw.githubusercontent.com/adobe-research/Cross-lingual-Test-Dataset-XTD10/main/XTD10/"
nombres, es, en = (web(BASE + f).decode().strip().split("\n") for f in ("test_image_names.txt", "test_1kcaptions_es.txt", "test_1kcaptions_en.txt"))
original = {t: lector([x.lower() for x in t], padding="max_length", max_length=LARGO, truncation=True, return_tensors="pt").input_ids for t in (tuple(es[:200]), tuple(en[:200]))}
iguales = sum([orden[p] for p in partir(x.lower(), orden)[0]] == [int(i) for i in fila if i > 1] for t, m in original.items() for x, fila in zip(t, m))
print(f"PAQUETE mi separador coincide con el original en {iguales} de 400 frases", flush=True)

tabla = modelo.text_model.embeddings.token_embedding
modelo.text_model.embeddings.token_embedding = Tabla(tabla.weight[ids].clone())
torch.onnx.export(Imagen(), torch.zeros(1, 3, LADO, LADO), "imagen.onnx", input_names=["x"], output_names=["y"], opset_version=17, dynamo=False)
torch.onnx.export(Frase(), torch.tensor([numeros("un perro")]), "frase.onnx", input_names=["x"], output_names=["y"], opset_version=17, dynamo=False)


def a_mitad(m):
    """Guarda en 16 bits lo que quedó en 32; al abrirlo vuelve a 32."""
    nodos = []
    for t in list(m.graph.initializer):
        if t.data_type == TensorProto.FLOAT and np.prod(t.dims) > 4096:
            v = numpy_helper.to_array(t); m.graph.initializer.remove(t)
            m.graph.initializer.append(numpy_helper.from_array(v.astype(np.float16), t.name + "_16"))
            nodos.append(helper.make_node("Cast", [t.name + "_16"], [t.name], to=TensorProto.FLOAT))
    for n in reversed(nodos): m.graph.node.insert(0, n)
    return m
def comprimir(base, bits, bloque=32):
    ruta = f"{base}-{bits}-{bloque}.onnx"
    if bits == 8: quantize_dynamic(f"{base}.onnx", ruta, op_types_to_quantize=["MatMul"], per_channel=True, weight_type=QuantType.QInt8); m = onnx.load(ruta)
    else:
        q = MatMulNBitsQuantizer(onnx.load(f"{base}.onnx"), block_size=bloque, is_symmetric=True, accuracy_level=4); q.process(); m = q.model.model
    onnx.save(a_mitad(m), ruta); return ruta


# ---- Medir con 1000 fotos y sus descripciones
def bajar(n):
    for _ in range(3):
        try: return Image.open(io.BytesIO(web(f"http://images.cocodataset.org/{'train2014' if 'train2014' in n else 'val2014'}/{n.strip()}"))).convert("RGB")
        except Exception as e: error = e
    raise error
with ThreadPoolExecutor(24) as p: fotos = list(p.map(bajar, nombres))
puntos = [np.asarray(f.resize((LADO, LADO), Image.BILINEAR), np.float32).transpose(2, 0, 1)[None] / 127.5 - 1 for f in fotos]
def correr(ruta, cosas):
    s = ort.InferenceSession(ruta, providers=["CPUExecutionProvider"]); s.run(None, {"x": cosas[0]}); t = time.time()
    r = np.concatenate([s.run(None, {"x": c})[0] for c in cosas]); return r, 1000 * (time.time() - t) / len(cosas)
def acierto(t, i):
    s = t @ i.T; puesto = (s > np.diag(s)[:, None]).sum(1); return " ".join(f"R@{k} {100 * (puesto < k).mean():.1f}" for k in (1, 5, 10))
frases = {k: [np.array([numeros(x)], np.int64) for x in v] for k, v in (("es", es), ("en", en), ("es sin acentos", ["".join(c for c in unicodedata.normalize("NFD", x) if unicodedata.category(c) != "Mn") for x in es]))}
for clase in ((32, 0), (8, 0), (4, 32), (4, 128)):
    r = {b: f"{b}.onnx" if clase[0] == 32 else comprimir(b, *clase) for b in ("imagen", "frase")}
    i, ms = correr(r["imagen"], puntos); t = {k: correr(r["frase"], v) for k, v in frases.items()}
    print(f"PAQUETE {clase} bits: imagen {os.path.getsize(r['imagen']) / 1e6:.0f} MB, {ms:.0f} ms · frase {os.path.getsize(r['frase']) / 1e6:.0f} MB, {t['es'][1]:.0f} ms · " + " · ".join(f"{k} {acierto(v[0], i)}" for k, v in t.items()), flush=True)
    if clase == (4, 32): elegido, guardado = r, (i, t["es"][0])

# Parecidos típicos, para decidir desde dónde se enseña un resultado
s = guardado[1] @ guardado[0].T; suyos = np.diag(s); ajenos = s[~np.eye(len(s), dtype=bool)]
print("PAQUETE parecido de la foto correcta, percentiles 1 5 25 50:", np.percentile(suyos, [1, 5, 25, 50]).round(3), "· de las demás, 50 95 99 99.9:", np.percentile(ajenos, [50, 95, 99, 99.9]).round(3))
for x in ("perro", "playa", "comida", "gato durmiendo", "un perro en la playa", "tren", "asdfgh", "submarino nuclear"):
    v = correr(elegido["frase"], [np.array([numeros(x)], np.int64)])[0][0] @ guardado[0].T; m = np.argsort(-v)
    print(f"PAQUETE «{x}» supera .05 .06 .07 .08 .1:", [(v > u).sum() for u in (.05, .06, .07, .08, .1)], "mejor", v[m[0]].round(3), "|", " | ".join(en[k][:60] for k in m[:4]))

for b, r in elegido.items(): os.replace(r, f"{salida}/{b}.onnx")
open(f"{salida}/vocabulario.txt", "w", encoding="utf-8", newline="").write("\n".join(nuevas))
open(f"{salida}/LICENCIA.txt", "wb").write(f"Modelo {MODELO} de Google, con licencia Apache 2.0. Cambios de Ktools: pesos de 4 bits y vocabulario reducido a español e inglés.\n\n".encode() + web("https://www.apache.org/licenses/LICENSE-2.0.txt"))
with zipfile.ZipFile("ktools-buscar-por-descripcion-1.zip", "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
    for f in sorted(os.listdir(salida)): z.write(f"{salida}/{f}", f)
print(f"PAQUETE final {os.path.getsize('ktools-buscar-por-descripcion-1.zip') / 1e6:.1f} MB")
# Para comprobar que la app calcula lo mismo
with open("ejemplos.txt", "w", encoding="utf-8") as f:
    for x in es[:40] + ["Niño  pequeño, ¿con pingüino?", "日本 perro 🐶"]: f.write(f"{x.lower()}\t{' '.join(map(str, numeros(x)))}\n")
