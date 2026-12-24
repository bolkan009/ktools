"""Compara modelos que relacionan una descripción con una foto, con 1000 fotos de COCO y sus descripciones en español (XTD10)."""
import io, os, time, urllib.request
from concurrent.futures import ThreadPoolExecutor
import torch
from PIL import Image
from transformers import AutoModel, AutoProcessor

BASE = "https://raw.githubusercontent.com/adobe-research/Cross-lingual-Test-Dataset-XTD10/main/XTD10/"
def lineas(f): return urllib.request.urlopen(BASE + f).read().decode().strip().split("\n")
nombres, es, en = lineas("test_image_names.txt"), lineas("test_1kcaptions_es.txt"), lineas("test_1kcaptions_en.txt")
def bajar(n):
    carpeta = "train2014" if "train2014" in n else "val2014"
    for _ in range(3):
        try: return Image.open(io.BytesIO(urllib.request.urlopen(f"http://images.cocodataset.org/{carpeta}/{n.strip()}", timeout=30).read())).convert("RGB")
        except Exception as e: error = e
    raise error
with ThreadPoolExecutor(24) as p: fotos = list(p.map(bajar, nombres))
print("fotos", len(fotos)); torch.set_grad_enabled(False)


def tensor(s): return s if torch.is_tensor(s) else s.pooler_output
def acierto(textos, imagenes):
    s = torch.nn.functional.normalize(textos.float(), dim=-1) @ torch.nn.functional.normalize(imagenes.float(), dim=-1).T
    puesto = (s > s.diag()[:, None]).sum(1); return " ".join(f"R@{k} {100 * (puesto < k).float().mean():.1f}" for k in (1, 5, 10))
def millones(m): return sum(p.numel() for p in m.parameters()) / 1e6
def por_partes(f, cosas, n=50): return torch.cat([f(cosas[i:i + n]) for i in range(0, len(cosas), n)])


for nombre in ("google/siglip2-base-patch32-256", "google/siglip2-base-patch16-224"):
    m, p = AutoModel.from_pretrained(nombre).eval(), AutoProcessor.from_pretrained(nombre)
    t = time.time(); i = por_partes(lambda x: tensor(m.get_image_features(**p(images=x, return_tensors="pt"))), fotos); t = time.time() - t
    f = lambda x: tensor(m.get_text_features(**p(text=[c.lower() for c in x], padding="max_length", max_length=64, truncation=True, return_tensors="pt")))
    print(f"FOTO {nombre}: imagen {millones(m.vision_model):.0f} M, texto {millones(m.text_model):.0f} M · es {acierto(por_partes(f, es), i)} · en {acierto(por_partes(f, en), i)} · {t:.0f} ms por foto", flush=True)

from sentence_transformers import SentenceTransformer
m, p = AutoModel.from_pretrained("openai/clip-vit-base-patch32").eval(), AutoProcessor.from_pretrained("openai/clip-vit-base-patch32")
t = time.time(); i = por_partes(lambda x: tensor(m.get_image_features(**p(images=x, return_tensors="pt"))), fotos); t = time.time() - t
st = SentenceTransformer("sentence-transformers/clip-ViT-B-32-multilingual-v1")
print(f"FOTO CLIP B/32 + texto multilingüe: imagen {millones(m.vision_model):.0f} M, texto {millones(st):.0f} M · es {acierto(torch.tensor(st.encode(es)), i)} · en {acierto(torch.tensor(st.encode(en)), i)} · {t:.0f} ms por foto")
