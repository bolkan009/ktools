"""Crea fotos y videos inventados para probar la galería. No hay nada personal aquí."""
import colorsys, datetime, os, random, shutil, subprocess, sys
import piexif
import segno
from PIL import Image, ImageDraw, ImageFont

base = sys.argv[1]
random.seed(7)
hoy = datetime.datetime.now()
camara, viaje = f"{base}/DCIM/Camera", f"{base}/Pictures/Viaje"
os.makedirs(camara); os.makedirs(viaje)


def paisaje(ancho, alto, tono):
    im = Image.new("RGB", (ancho, alto)); d = ImageDraw.Draw(im)
    def rgb(h, s, v): return tuple(int(c * 255) for c in colorsys.hsv_to_rgb(h % 1, s, v))
    for y in range(alto):
        d.line([(0, y), (ancho, y)], fill=rgb(tono + y / alto * 0.12, 0.35 + 0.3 * y / alto, 0.95 - 0.25 * y / alto))
    r = min(ancho, alto) // 9; x, y = random.randint(r, ancho - r), int(alto * 0.25)
    d.ellipse([x - r, y - r, x + r, y + r], fill=(255, 244, 214))
    for capa in range(3):
        nivel = alto * (0.5 + 0.15 * capa); puntos = [(0, alto)]
        for i in range(9): puntos.append((ancho * i / 8, nivel + random.uniform(-0.09, 0.09) * alto))
        d.polygon(puntos + [(ancho, alto)], fill=rgb(tono + 0.5, 0.45, 0.55 - 0.15 * capa))
    return im


def exif(fecha, orientacion=1):
    f = fecha.strftime("%Y:%m:%d %H:%M:%S").encode()
    return piexif.dump({
        "0th": {piexif.ImageIFD.Make: b"CAMARA-SECRETA", piexif.ImageIFD.Orientation: orientacion},
        "Exif": {piexif.ExifIFD.DateTimeOriginal: f},
        "GPS": {piexif.GPSIFD.GPSLatitudeRef: b"N", piexif.GPSIFD.GPSLatitude: ((19, 1), (25, 1), (0, 1)),
                piexif.GPSIFD.GPSLongitudeRef: b"W", piexif.GPSIFD.GPSLongitude: ((99, 1), (8, 1), (0, 1))},
    })


for i in range(24):
    fecha = hoy - datetime.timedelta(days=[0, 1, 1, 4, 9, 40][i % 6], minutes=i)
    destino = viaje if i % 4 == 3 else camara
    medida = (1200, 1600) if i % 3 == 0 else (2000, 1500)
    paisaje(*medida, i / 24).save(f"{destino}/IMG_{i:03}.jpg", quality=88, exif=exif(fecha))
    os.utime(f"{destino}/IMG_{i:03}.jpg", (fecha.timestamp(),) * 2)
# Android solo cree la fecha EXIF sin zona horaria si coincide con la del archivo.
# Girada: los píxeles van acostados y el EXIF dice cómo enderezarla. El lado rojo debe verse ARRIBA.
g = Image.new("RGB", (1600, 1200), (40, 60, 90)); ImageDraw.Draw(g).rectangle([0, 0, 260, 1200], fill=(215, 25, 33))
g.save(f"{camara}/GIRADA.jpg", exif=exif(hoy, 6))
cuadros = [Image.new("RGB", (600, 450), c) for c in ("#D71921", "#2F5FD0", "#2E7D4F", "#F2C14E")]
cuadros[0].save(f"{viaje}/MOVIDO.gif", save_all=True, append_images=cuadros[1:], duration=300, loop=0, comment=b"GIF-SECRETO")
os.utime(f"{viaje}/MOVIDO.gif", (hoy.timestamp() - 4 * 86400,) * 2)  # que no esté entre las primeras, que se borran
# Copiadas de otro teléfono: el archivo es de hoy, pero la foto no.
paisaje(1200, 900, 0.45).save(f"{camara}/TRASLADADA.jpg", exif=exif(datetime.datetime(2021, 7, 15, 18, 30)))
paisaje(1200, 900, 0.15).save(f"{camara}/IMG-20220310-WA0007.jpg")
paisaje(9000, 1200, 0.6).save(f"{viaje}/PANORAMA.jpg", quality=85, exif=exif(hoy - datetime.timedelta(days=9)))
paisaje(900, 900, 0.3).save(f"{viaje}/captura.png")
os.utime(f"{viaje}/captura.png", (hoy.timestamp() - 5 * 86400,) * 2)  # tampoco entre las primeras: luego se mueve de álbum
paisaje(1200, 900, 0.8).save(f"{viaje}/foto.webp")
open(f"{viaje}/DANADA.jpg", "wb").write(open(f"{camara}/IMG_000.jpg", "rb").read()[:900])
subprocess.run(["ffmpeg", "-loglevel", "error", "-f", "lavfi", "-i", "testsrc2=s=1280x720:r=30:d=40", "-f", "lavfi",
                "-i", "sine=440:d=40", "-pix_fmt", "yuv420p", "-c:v", "libx264", "-profile:v", "baseline",
                "-c:a", "aac", "-metadata", "location=+19.4167-099.1333/", "-metadata", f"creation_time={datetime.datetime.utcnow():%Y-%m-%dT%H:%M:%SZ}",
                f"{camara}/VID_001.mp4"], check=True)

shutil.copy(f"{camara}/IMG_004.jpg", f"{viaje}/COPIA_IDENTICA.jpg")  # misma foto, archivo más nuevo
# Foto en movimiento, como las de Google: el video va pegado detrás de la imagen.
subprocess.run(["ffmpeg", "-loglevel", "error", "-f", "lavfi", "-i", "testsrc2=s=640x480:r=30:d=6", "-pix_fmt", "yuv420p",
                "-c:v", "libx264", "-profile:v", "baseline", f"{base}/corto.mp4"], check=True)
corto = open(f"{base}/corto.mp4", "rb").read(); os.remove(f"{base}/corto.mp4")
paisaje(1200, 900, 0.35).save(f"{viaje}/ANIMADA.jpg")
quieta = open(f"{viaje}/ANIMADA.jpg", "rb").read()
# XMP completo, con sus espacios de nombres: Android 10 no registra una foto si el XML está mal formado.
xmp = (b'http://ns.adobe.com/xap/1.0/\0<x:xmpmeta xmlns:x="adobe:ns:meta/"><rdf:RDF xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#">'
       b'<rdf:Description xmlns:GCamera="http://ns.google.com/photos/1.0/camera/" xmlns:Container="http://ns.google.com/photos/1.0/container/" '
       b'xmlns:Item="http://ns.google.com/photos/1.0/container/item/" GCamera:MotionPhoto="1" GCamera:MotionPhotoVersion="1"><Container:Directory><rdf:Seq>'
       b'<rdf:li rdf:parseType="Resource"><Container:Item Item:Mime="image/jpeg" Item:Semantic="Primary" Item:Length="0" Item:Padding="0"/></rdf:li>'
       b'<rdf:li rdf:parseType="Resource"><Container:Item Item:Mime="video/mp4" Item:Semantic="MotionPhoto" Item:Length="%d" Item:Padding="0"/></rdf:li>'
       b'</rdf:Seq></Container:Directory></rdf:Description></rdf:RDF></x:xmpmeta>' % len(corto))
open(f"{viaje}/ANIMADA.jpg", "wb").write(quieta[:2] + b"\xff\xe1" + (len(xmp) + 2).to_bytes(2, "big") + xmp + quieta[2:] + corto)
os.utime(f"{viaje}/ANIMADA.jpg", (hoy.timestamp() - 9 * 86400,) * 2)

codigo = segno.make("https://ejemplo.mx/ktools", error="m").to_pil(scale=12).convert("RGB")
lienzo = paisaje(1200, 1600, 0.55); lienzo.paste(codigo, (350, 600)); lienzo.save(f"{viaje}/CODIGO.png")
os.utime(f"{viaje}/CODIGO.png", (hoy.timestamp() - 9 * 86400,) * 2)  # la limpieza rápida borra la más nueva


def nota(archivo, renglones):
    im = Image.new("RGB", (1080, 1400), "#F4F1E8"); d = ImageDraw.Draw(im); letra = ImageFont.load_default(56)
    for i, r in enumerate(renglones): d.text((90, 160 + i * 130), r, fill="#222222", font=letra)
    im.save(archivo); os.utime(archivo, (hoy.timestamp() - 9 * 86400,) * 2)


nota(f"{viaje}/NOTA_7.png", ["FARMACIA SAN PABLO", "Folio azucena 20481", "Total a pagar 482.50"])
nota(f"{base}/NOTA_8.png", ["Clave del wifi", "heliotropo 7788"])  # llega después, para probar la lectura en segundo plano
