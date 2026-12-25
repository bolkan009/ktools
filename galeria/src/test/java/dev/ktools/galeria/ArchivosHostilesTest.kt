package dev.ktools.galeria

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

/** Archivos hechos a propósito para agotar la memoria o el procesador. Pueden llegar por un chat y se leen sin que nadie los abra. */
class ArchivosHostilesTest {
    private fun datos(escribir: DataOutputStream.() -> Unit) = ByteArrayOutputStream().also { DataOutputStream(it).escribir() }.toByteArray()
    private fun caja(tipo: String, d: ByteArray) = datos { writeInt(8 + d.size); writeBytes(tipo); write(d) }

    /** HEIC con [piezas] entradas en su índice. [medidas]: anchos de posición, largo, base e índice, 4 bits cada uno. */
    private fun heic(piezas: Int, medidas: Int, clase: String, contenido: ByteArray, lugar: DataOutputStream.(inicio: Int) -> Unit): ByteArray {
        val ftyp = caja("ftyp", "heic\u0000\u0000\u0000\u0000mif1".toByteArray())
        val iinf = caja("iinf", datos {
            writeInt(0); writeShort(piezas)
            repeat(piezas) { i ->
                write(caja("infe", datos {
                    writeInt(2 shl 24); writeShort(i + 1); writeShort(0); writeBytes(clase); writeByte(0)
                    if (clase == "mime") writeBytes("application/rdf+xml\u0000")
                }))
            }
        })
        fun iloc(inicio: Int) = caja("iloc", datos {
            writeInt(0); writeShort(medidas); writeShort(piezas)
            repeat(piezas) { i -> writeShort(i + 1); writeShort(0); lugar(inicio) }
        })
        fun meta(inicio: Int) = caja("meta", datos { writeInt(0) } + iinf + iloc(inicio))
        return ftyp + meta(ftyp.size + meta(0).size) + contenido
    }

    private fun exif() = LectorExifTest.fotoConGps().let { byteArrayOf(0, 0, 0, 6) + it.copyOfRange(6, it.size - 2) }

    @Test fun unHeicNormalSeLeeYSeLimpia() {
        val e = exif()
        val foto = heic(1, 0x4400, "Exif", e) { inicio -> writeShort(1); writeInt(inicio); writeInt(e.size) }
        assertEquals("ACME!", LectorExif.leerHeif { foto.inputStream() }!!.marca)
        val limpia = foto.copyOf().also { n -> BorradorUbicacion.heif { foto.inputStream() }!!.forEach { it.bytes.copyInto(n, it.pos.toInt()) } }
        val leida = LectorExif.leerHeif { limpia.inputStream() }!!
        assertNull(leida.lugar)
        assertFalse(leida.lugarIlegible)
        assertEquals("ACME!", leida.marca)
    }

    /** 2 MB que pedirían 40 GB. */
    @Test(timeout = 20_000) fun muchasPiezasSobreLosMismosBytes() {
        val uno = ByteArray(2 * 1024 * 1024)
        val foto = heic(20_000, 0x4400, "Exif", uno) { inicio -> writeShort(1); writeInt(inicio); writeInt(uno.size) }
        assertNull(LectorExif.leerHeif { foto.inputStream() })
    }

    /** Medio mega que pediría miles de millones de vueltas. */
    @Test(timeout = 20_000) fun indiceSinTamanos() {
        val foto = heic(60_000, 0, "Exif", ByteArray(0)) { writeShort(65_535) }
        assertNull(LectorExif.leerHeif { foto.inputStream() })
    }

    @Test(timeout = 20_000) fun xmpQueNuncaSeCierra() {
        for (trozo in listOf("<a:GPS", "<a:GPSx>", "a:GPS=\"", "a:GPS ", "aaaaaaaa")) {
            val xmp = trozo.repeat(3_000_000 / trozo.length).toByteArray()
            val foto = heic(1, 0x4400, "mime", xmp) { inicio -> writeShort(1); writeInt(inicio); writeInt(xmp.size) }
            BorradorUbicacion.heif { foto.inputStream() }
        }
    }

    @Test fun cajasDeVideoUnaDentroDeOtra() {
        val niveles = 200_000
        val moov = datos { for (i in niveles downTo 1) { writeInt(i * 8); writeBytes("trak") } }
        assertNull(BorradorUbicacion.mp4((caja("ftyp", "isom".toByteArray()) + caja("moov", moov)).inputStream()))
    }

    @Test fun contrasenasQueCaenEnHoras() {
        listOf("corta1", "19851224", "4815162342", "aaaaaaaaaaaa", "abababab12", "abcdefgh1", "87654321a", "password123", "Contraseña2026!", "qwertyuiop")
            .forEach { assertTrue(it, Cifrado.esDebil(it)) }
        listOf("Clave-de-prueba-7", "caballo lampara trueno", "x9#Lq2vT", "40918273650917").forEach { assertFalse(it, Cifrado.esDebil(it)) }
    }
}
