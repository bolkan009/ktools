package dev.ktools.red

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.MessageDigest

enum class Fallo { SIN_CONEXION, CLAVE, DESCONOCIDO, CAMBIADO, PERMISO, NO_EXISTE, YA_EXISTE, OTRO }

/** [huella] identifica al servidor cuando es la primera vez que se ve, o cuando ya no es la de antes. */
class ErrorRed(val fallo: Fallo, detalle: String? = null, val huella: String? = null, causa: Throwable? = null) : IOException(detalle ?: fallo.name, causa)

class Ficha(val nombre: String, val esCarpeta: Boolean, val tamano: Long, val fecha: Long)

/** Un archivo abierto, que se puede leer desde cualquier punto. Lo usa un solo hilo a la vez. */
interface Lector : Closeable {
    val tamano: Long

    /** Devuelve cuántos bytes leyó, o −1 al final. */
    fun leer(pos: Long, b: ByteArray, desde: Int, n: Int): Int
}

/** Un ordenador o disco de red. Las rutas empiezan por "/", que es la carpeta configurada en la conexión. Se puede usar desde varios hilos. */
interface Servidor : Closeable {
    fun listar(ruta: String): List<Ficha>

    /** null si no existe. */
    fun ficha(ruta: String): Ficha?
    fun abrir(ruta: String): Lector

    /** Crea o reemplaza. */
    fun guardar(ruta: String, datos: InputStream)
    fun crearCarpeta(ruta: String)

    /** Una carpeta, con todo lo que tenga. */
    fun borrar(ruta: String)

    /** Nunca reemplaza. */
    fun mover(ruta: String, otra: String)
}

/**
 * Pone [nuevo] en el sitio de [ruta]. El anterior se aparta y solo se borra cuando el nuevo ya está: si la conexión se corta en medio, siempre
 * queda uno de los dos en el servidor. Se puede repetir desde el principio.
 */
fun Servidor.reemplazar(nuevo: String, ruta: String) {
    val apartado = unir(padreDe(ruta), "." + nombreDe(ruta) + ".alkanterior")
    val f = ficha(ruta)
    val aparta = f != null && !f.esCarpeta && f.tamano > 0
    if (f?.esCarpeta == true) throw ErrorRed(Fallo.YA_EXISTE)
    if (f != null && !aparta) borrar(ruta) // vacío: es el que se crea justo antes de enviar
    if (aparta) {
        if (ficha(apartado) != null) borrar(apartado)
        mover(ruta, apartado)
    }
    try {
        mover(nuevo, ruta)
    } catch (e: Exception) {
        if (aparta) runCatching { mover(apartado, ruta) }
        throw e
    }
    runCatching { if (aparta || f == null && ficha(apartado) != null) borrar(apartado) }
}

class Datos(val tipo: Tipo, val host: String, val puerto: Int, val carpeta: String, val usuario: String, val clave: String, val huella: String?) {
    enum class Tipo(val puerto: Int) { SMB(445), SFTP(22), DAV(80), DAVS(443) }

    val partes get() = carpeta.split('/', '\\').filter { it.isNotBlank() && it != "." && it != ".." }
}

fun conectar(d: Datos, temporales: java.io.File): Servidor = when (d.tipo) {
    Datos.Tipo.SMB -> ServidorSmb(d)
    Datos.Tipo.SFTP -> ServidorSftp(d)
    Datos.Tipo.DAV, Datos.Tipo.DAVS -> ServidorDav(d, temporales)
}

fun nombreDe(ruta: String) = ruta.trimEnd('/').substringAfterLast('/')
fun padreDe(ruta: String) = ruta.trimEnd('/').substringBeforeLast('/').ifEmpty { "/" }
fun unir(padre: String, nombre: String) = padre.trimEnd('/') + "/" + nombre

fun huella(b: ByteArray): String = "SHA256:" + java.util.Base64.getEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(b))

/** Los fallos de conexión, que se parecen en las tres bibliotecas. */
fun deRed(e: Throwable): ErrorRed {
    val causas = generateSequence(e) { it.cause }.take(12).toList()
    causas.firstNotNullOfOrNull { it as? ErrorRed }?.let { return it }
    val sinConexion = causas.any { it is UnknownHostException || it is ConnectException || it is NoRouteToHostException || it is SocketTimeoutException || it is java.util.concurrent.TimeoutException }
    return ErrorRed(if (sinConexion) Fallo.SIN_CONEXION else Fallo.OTRO, e.toString(), causa = e)
}

/** Para los servidores que entregan los archivos como un chorro: seguido va deprisa, y solo se vuelve a pedir si se salta a otra parte. */
class LectorSeguido(override val tamano: Long, private val abrirDesde: (Long) -> InputStream) : Lector {
    private var flujo: InputStream? = null
    private var donde = 0L

    override fun leer(pos: Long, b: ByteArray, desde: Int, n: Int): Int {
        if (pos >= tamano) return -1
        if (flujo == null || pos < donde || pos - donde > SALTO) {
            close()
            flujo = abrirDesde(pos)
            donde = pos
        }
        val f = flujo!!
        while (donde < pos) {
            val k = f.skip(pos - donde)
            if (k > 0) donde += k else if (f.read() >= 0) donde++ else return -1
        }
        val leidos = f.read(b, desde, n)
        if (leidos > 0) donde += leidos
        return leidos
    }

    override fun close() {
        flujo?.let { runCatching { it.close() } }
        flujo = null
    }

    private companion object { const val SALTO = 512 * 1024 }
}
